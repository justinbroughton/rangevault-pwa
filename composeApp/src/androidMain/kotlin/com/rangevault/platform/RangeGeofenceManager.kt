package com.rangevault.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.model.RangeLocation
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages hardware-assisted Play Services circular geofences (default 500 ft = 152.4 m) with:
 * - 3-minute dwell delay (backdated to exact arrival) to avoid drive-by false triggers
 * - Live ticking OS chronometer notification in the Android notification drawer while at the range
 * - Offline-safe local persistence & notification updates (works inside indoor bays with no signal)
 * - 15-minute brief-departure merge so stepping outside 500 ft briefly resumes the same visit
 * - Single summary notification when multiple past range trips are unfilled
 * - Quiet auto-dismiss summary notification on departure if the visit was already filled in at the range
 */
object RangeGeofenceManager {
    const val EXTRA_OPEN_SESSION_ID = "rangevault_open_session_id"
    const val OPEN_UNFILLED_QUEUE_TOKEN = "__UNFILLED_QUEUE__"

    private const val PREFS_NAME = "rangevault_geofence_prefs"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_RANGES_JSON = "ranges_json"
    private const val KEY_DEFAULT_FIREARM_ID = "default_firearm_id"
    private const val KEY_DEFAULT_FIREARM_NAME = "default_firearm_name"
    private const val KEY_ACTIVE_COUNT = "active_geofence_count"
    private const val KEY_ACTIVE_VISITS = "active_visits_json"
    private const val KEY_RECENTLY_ENDED = "recently_ended_json"
    private const val KEY_UNFILLED_VISITS = "unfilled_visits_json"
    private const val KEY_REVIEWED_SESSIONS = "reviewed_session_ids_json"

    private const val CHANNEL_ACTIVE_ID = "rangevault_visits"
    private const val CHANNEL_QUIET_ID = "rangevault_visits_quiet"
    private const val UNFILLED_SUMMARY_NOTIFICATION_ID = 4110
    private const val QUIET_SAVED_NOTIFICATION_ID = 4111

    private const val DWELL_MILLIS = 3 * 60 * 1000 // 3 minutes inside 500 ft
    private const val DWELL_BACKDATE_SECONDS = 180L
    private const val REENTRY_MERGE_WINDOW_SECONDS = 15L * 60L // 15 min brief departure merge
    private const val MANUAL_STOP_COOLDOWN_SECONDS = 30L * 60L // 30 min cooldown after manual Stop Clock
    private const val FIRESTORE_RECEIVER_TIMEOUT_MS = 2500L // Never stall BroadcastReceiver when offline

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mainHandler = Handler(Looper.getMainLooper())

    @Serializable
    private data class ActiveVisitRecord(
        val sessionId: String,
        val rangeId: String,
        val rangeName: String,
        val startedAt: String
    )

    @Serializable
    private data class RecentlyEndedRecord(
        val sessionId: String,
        val rangeId: String,
        val rangeName: String,
        val startedAt: String,
        val endedAt: String,
        val manuallyStopped: Boolean = false
    )

    @Serializable
    data class UnfilledVisitSummary(
        val sessionId: String,
        val rangeName: String,
        val durationMinutes: Int
    )

    fun getStatus(context: Context): GeofenceStatus {
        val fg = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val bg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            fg
        }
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val count = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACTIVE_COUNT, 0)
        return GeofenceStatus(
            supported = true,
            hasForegroundPermission = fg,
            hasBackgroundPermission = bg,
            hasNotificationPermission = notif,
            activeGeofenceCount = if (fg && bg) count else 0
        )
    }

    @SuppressLint("MissingPermission")
    fun syncGeofences(
        context: Context,
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSynced: (GeofenceStatus) -> Unit
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_RANGES_JSON, rangesJson)
            .putString(KEY_DEFAULT_FIREARM_ID, defaultFirearmId)
            .putString(KEY_DEFAULT_FIREARM_NAME, defaultFirearmName)
            .apply()

        reregisterFromPrefs(context, onSynced)
    }

    fun clearAllGeofences(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeMap = loadActiveVisits(prefs)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        activeMap.keys.forEach { nm?.cancel(activeNotificationId(it)) }
        nm?.cancel(UNFILLED_SUMMARY_NOTIFICATION_ID)
        nm?.cancel(QUIET_SAVED_NOTIFICATION_ID)

        prefs.edit().clear().apply()
        val client = LocationServices.getGeofencingClient(context)
        client.removeGeofences(geofencePendingIntent(context))
    }

    @SuppressLint("MissingPermission")
    fun reregisterFromPrefs(
        context: Context,
        onSynced: (GeofenceStatus) -> Unit = {}
    ) {
        val status = getStatus(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawRanges = prefs.getString(KEY_RANGES_JSON, "[]") ?: "[]"
        val client = LocationServices.getGeofencingClient(context)
        val pendingIntent = geofencePendingIntent(context)

        if (!status.hasForegroundPermission || !status.hasBackgroundPermission) {
            prefs.edit().putInt(KEY_ACTIVE_COUNT, 0).apply()
            client.removeGeofences(pendingIntent)
            onSynced(getStatus(context))
            return
        }

        val trackable = runCatching { json.decodeFromString<List<RangeLocation>>(rawRanges) }
            .getOrDefault(emptyList())
            .filter { !it.isHome && it.autoTrackEnabled && it.hasCoordinates }
            .take(90)

        client.removeGeofences(pendingIntent).addOnCompleteListener {
            if (trackable.isEmpty()) {
                prefs.edit().putInt(KEY_ACTIVE_COUNT, 0).apply()
                onSynced(getStatus(context))
                return@addOnCompleteListener
            }

            val geofences = trackable.mapNotNull { range ->
                val lat = range.latitude ?: return@mapNotNull null
                val lng = range.longitude ?: return@mapNotNull null
                val radiusMeters = RangeLocationUtils.feetToMeters(range.radiusFeet)
                Geofence.Builder()
                    .setRequestId(range.id)
                    .setCircularRegion(lat, lng, radiusMeters)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL or Geofence.GEOFENCE_TRANSITION_EXIT)
                    .setLoiteringDelay(DWELL_MILLIS)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .build()
            }

            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_DWELL)
                .addGeofences(geofences)
                .build()

            client.addGeofences(request, pendingIntent)
                .addOnSuccessListener {
                    prefs.edit().putInt(KEY_ACTIVE_COUNT, geofences.size).apply()
                    onSynced(getStatus(context))
                }
                .addOnFailureListener {
                    prefs.edit().putInt(KEY_ACTIVE_COUNT, 0).apply()
                    onSynced(getStatus(context))
                }
        }
    }

    fun handleGeofenceTransition(
        context: Context,
        transitionType: Int,
        triggeringIds: List<String>,
        onComplete: () -> Unit
    ) {
        val finished = AtomicBoolean(false)
        val finishOnce = {
            if (finished.compareAndSet(false, true)) {
                onComplete()
            }
        }
        // Safety deadline so offline indoor bays never stall goAsync()
        mainHandler.postDelayed({ finishOnce() }, FIRESTORE_RECEIVER_TIMEOUT_MS)

        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
            ?: prefs.getString(KEY_USER_ID, null)
        if (uid.isNullOrBlank()) {
            finishOnce()
            return
        }

        val ranges = runCatching {
            json.decodeFromString<List<RangeLocation>>(prefs.getString(KEY_RANGES_JSON, "[]") ?: "[]")
        }.getOrDefault(emptyList()).associateBy { it.id }

        val targetIds = triggeringIds.distinct().filter { it in ranges }
        if (targetIds.isEmpty()) {
            finishOnce()
            return
        }

        val db = runCatching { FirebaseFirestore.getInstance() }.getOrNull()
        if (db == null) {
            finishOnce()
            return
        }

        var remaining = targetIds.size
        val markDone = {
            remaining--
            if (remaining <= 0) finishOnce()
        }

        when (transitionType) {
            Geofence.GEOFENCE_TRANSITION_DWELL,
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                for (rangeId in targetIds) {
                    val range = ranges[rangeId] ?: run { markDone(); continue }
                    handleArrival(context, db, uid, range, prefs, markDone)
                }
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                for (rangeId in targetIds) {
                    val range = ranges[rangeId] ?: run { markDone(); continue }
                    handleDeparture(context, db, uid, range, prefs, markDone)
                }
            }
            else -> finishOnce()
        }
    }

    private fun handleArrival(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        range: RangeLocation,
        prefs: SharedPreferences,
        onDone: () -> Unit
    ) {
        val activeMap = loadActiveVisits(prefs)
        if (activeMap.containsKey(range.id)) {
            // Already recording at this range — ensure chronometer notification is visible
            val current = activeMap[range.id]!!
            showLiveRecordingNotification(context, range, current.sessionId, current.startedAt)
            onDone()
            return
        }

        val now = Instant.now()
        val recentMap = loadRecentlyEnded(prefs)
        val recent = recentMap[range.id]
        if (recent != null) {
            val endedInstant = runCatching { Instant.parse(recent.endedAt) }.getOrNull()
            val secondsSinceEnd = if (endedInstant != null) now.epochSecond - endedInstant.epochSecond else Long.MAX_VALUE

            // If user manually clicked Stop Clock while packing up, suppress re-trigger for 30 min
            if (recent.manuallyStopped && secondsSinceEnd in 0..MANUAL_STOP_COOLDOWN_SECONDS) {
                onDone()
                return
            }

            // Brief departure (< 15 min) at the same range: resume the existing visit instead of splitting into 2 logs!
            if (!recent.manuallyStopped && secondsSinceEnd in 0..REENTRY_MERGE_WINDOW_SECONDS) {
                recentMap.remove(range.id)
                saveRecentlyEnded(prefs, recentMap)

                // Remove from unfilled summary list while resumed as live
                val unfilled = loadUnfilledVisits(prefs).filterNot { it.sessionId == recent.sessionId }
                saveUnfilledVisits(prefs, unfilled)
                updateUnfilledSummaryNotification(context, unfilled)

                activeMap[range.id] = ActiveVisitRecord(
                    sessionId = recent.sessionId,
                    rangeId = range.id,
                    rangeName = range.name,
                    startedAt = recent.startedAt
                )
                saveActiveVisits(prefs, activeMap)
                showLiveRecordingNotification(context, range, recent.sessionId, recent.startedAt)

                // Re-open in Firestore (queued locally immediately even if offline)
                db.collection("users").document(uid)
                    .collection("sessions").document(recent.sessionId)
                    .update(
                        mapOf(
                            "endedAt" to null,
                            "durationMinutes" to null,
                            "isActiveVisit" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .addOnCompleteListener { onDone() }
                return
            }
        }

        // Start a brand-new auto-timed range visit (backdated 3 min to exact arrival)
        val arrivalInstant = now.minusSeconds(DWELL_BACKDATE_SECONDS)
        val startedAtIso = arrivalInstant.toString()
        val sessionId = "sess-${UUID.randomUUID().toString().take(12)}"
        val today = LocalDate.now().toString()

        val defaultGunId = prefs.getString(KEY_DEFAULT_FIREARM_ID, null)?.takeIf { it.isNotBlank() }
        val defaultGunName = prefs.getString(KEY_DEFAULT_FIREARM_NAME, null)?.takeIf { it.isNotBlank() }

        val firearmIds = if (defaultGunId != null) listOf(defaultGunId) else emptyList()
        val firearmEntries = if (defaultGunId != null && defaultGunName != null) {
            listOf(
                mapOf(
                    "firearmId" to defaultGunId,
                    "firearmNameSnapshot" to defaultGunName,
                    "roundsFired" to 0L,
                    "ammoBrand" to null,
                    "ammoGrain" to 124L,
                    "ammoType" to "FMJ",
                    "drills" to emptyList<Any>()
                )
            )
        } else {
            emptyList()
        }

        val sessionPayload = mapOf(
            "id" to sessionId,
            "sessionDate" to today,
            "sessionType" to "LIVE_FIRE",
            "rangeId" to range.id,
            "location" to range.name,
            "instructorOrOrg" to null,
            "durationMinutes" to null,
            "totalRounds" to 0L,
            "firearmIds" to firearmIds,
            "firearmEntries" to firearmEntries,
            "photos" to emptyList<Any>(),
            "notes" to null,
            "importHash" to null,
            "startedAt" to startedAtIso,
            "endedAt" to null,
            "isActiveVisit" to true,
            "autoLogged" to true,
            "needsReview" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        // Commit local tracking state & live chronometer notification IMMEDIATELY so indoor bays
        // with no cell signal still start recording and display the timer reliably!
        activeMap[range.id] = ActiveVisitRecord(
            sessionId = sessionId,
            rangeId = range.id,
            rangeName = range.name,
            startedAt = startedAtIso
        )
        saveActiveVisits(prefs, activeMap)
        showLiveRecordingNotification(context, range, sessionId, startedAtIso)

        // Persist to Firestore (written immediately to local offline cache and synced when online)
        db.collection("users").document(uid)
            .collection("sessions").document(sessionId)
            .set(sessionPayload)
            .addOnCompleteListener { onDone() }
    }

    private fun handleDeparture(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        range: RangeLocation,
        prefs: SharedPreferences,
        onDone: () -> Unit
    ) {
        val activeMap = loadActiveVisits(prefs)
        val cached = activeMap.remove(range.id)
        saveActiveVisits(prefs, activeMap)

        // Cancel the live ticking chronometer notification immediately
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(activeNotificationId(range.id))

        val nowIso = Instant.now().toString()
        val sessionsCol = db.collection("users").document(uid).collection("sessions")

        if (cached != null) {
            val elapsed = RangeLocationUtils.computeElapsedMinutes(cached.startedAt, nowIso)

            // Remember for 15-min brief-departure merge
            val recentMap = loadRecentlyEnded(prefs)
            recentMap[range.id] = RecentlyEndedRecord(
                sessionId = cached.sessionId,
                rangeId = range.id,
                rangeName = range.name,
                startedAt = cached.startedAt,
                endedAt = nowIso,
                manuallyStopped = false
            )
            saveRecentlyEnded(prefs, recentMap)

            val alreadyReviewed = loadReviewedSessionIds(prefs).contains(cached.sessionId)
            if (alreadyReviewed) {
                showQuietSavedNotification(context, range.name, elapsed, cached.sessionId)
            } else {
                val unfilled = loadUnfilledVisits(prefs).filterNot { it.sessionId == cached.sessionId } +
                    UnfilledVisitSummary(cached.sessionId, range.name, elapsed)
                saveUnfilledVisits(prefs, unfilled)
                updateUnfilledSummaryNotification(context, unfilled)
            }

            sessionsCol.document(cached.sessionId)
                .update(
                    mapOf(
                        "endedAt" to nowIso,
                        "durationMinutes" to elapsed.toLong(),
                        "isActiveVisit" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .addOnCompleteListener { onDone() }
            return
        }

        // Fallback: query Firestore for any active visit matching this rangeId
        sessionsCol
            .whereEqualTo("rangeId", range.id)
            .whereEqualTo("isActiveVisit", true)
            .get()
            .addOnSuccessListener { snap ->
                val docs = snap.documents
                if (docs.isEmpty()) {
                    onDone()
                    return@addOnSuccessListener
                }
                val batch = db.batch()
                val reviewedIds = loadReviewedSessionIds(prefs)
                val unfilled = loadUnfilledVisits(prefs).toMutableList()
                var lastReviewedSession: Pair<String, Int>? = null

                for (doc in docs) {
                    val started = doc.getString("startedAt")
                    val elapsed = RangeLocationUtils.computeElapsedMinutes(started, nowIso)
                    val docNeedsReview = (doc.getBoolean("needsReview") ?: true) && !reviewedIds.contains(doc.id)
                    if (docNeedsReview) {
                        unfilled.removeAll { it.sessionId == doc.id }
                        unfilled.add(UnfilledVisitSummary(doc.id, range.name, elapsed))
                    } else {
                        lastReviewedSession = doc.id to elapsed
                    }
                    batch.update(
                        doc.reference,
                        mapOf(
                            "endedAt" to nowIso,
                            "durationMinutes" to elapsed.toLong(),
                            "isActiveVisit" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                saveUnfilledVisits(prefs, unfilled)
                if (unfilled.isNotEmpty()) {
                    updateUnfilledSummaryNotification(context, unfilled)
                } else if (lastReviewedSession != null) {
                    showQuietSavedNotification(context, range.name, lastReviewedSession.second, lastReviewedSession.first)
                }
                batch.commit().addOnCompleteListener { onDone() }
            }
            .addOnFailureListener { onDone() }
    }

    fun markVisitReviewedLocally(context: Context, sessionId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val reviewed = loadReviewedSessionIds(prefs).toMutableSet()
        reviewed.add(sessionId)
        saveReviewedSessionIds(prefs, reviewed)

        val unfilled = loadUnfilledVisits(prefs).filterNot { it.sessionId == sessionId }
        saveUnfilledVisits(prefs, unfilled)
        updateUnfilledSummaryNotification(context, unfilled)
    }

    fun markVisitFinishedLocally(context: Context, sessionId: String, manuallyStopped: Boolean = true) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeMap = loadActiveVisits(prefs)
        val removed = activeMap.entries.filter { it.value.sessionId == sessionId }
        if (removed.isNotEmpty()) {
            val nowIso = Instant.now().toString()
            val recentMap = loadRecentlyEnded(prefs)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            removed.forEach { (rangeId, rec) ->
                activeMap.remove(rangeId)
                nm?.cancel(activeNotificationId(rangeId))
                recentMap[rangeId] = RecentlyEndedRecord(
                    sessionId = rec.sessionId,
                    rangeId = rangeId,
                    rangeName = rec.rangeName,
                    startedAt = rec.startedAt,
                    endedAt = nowIso,
                    manuallyStopped = manuallyStopped
                )
            }
            saveActiveVisits(prefs, activeMap)
            saveRecentlyEnded(prefs, recentMap)
        }

        val unfilled = loadUnfilledVisits(prefs).filterNot { it.sessionId == sessionId }
        saveUnfilledVisits(prefs, unfilled)
        updateUnfilledSummaryNotification(context, unfilled)
    }

    /**
     * Keeps the Android notification drawer synchronized with live Firestore state
     * (e.g., if the user filled in or discarded past visits from the PC Web app or inside the Android app).
     */
    fun syncUnfilledNotificationFromState(context: Context, unfilledSummaries: List<UnfilledVisitSummary>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        saveUnfilledVisits(prefs, unfilledSummaries)
        updateUnfilledSummaryNotification(context, unfilledSummaries)
    }

    // --- Notification Builders ---

    private val SUPPORTED_LOCALES = setOf("en", "es", "pt", "fr", "de", "it", "pl", "cs", "nl", "sv", "nb", "fi")

    private fun resolveLocaleCode(context: Context): String {
        val pref = context.getSharedPreferences("rangevault_ui_prefs", Context.MODE_PRIVATE)
            .getString("app_language", "auto")
            ?.trim()
            ?.lowercase()
        val raw = if (!pref.isNullOrBlank() && pref != "auto") pref else java.util.Locale.getDefault().language.lowercase()
        val prefix = raw.substringBefore('-').substringBefore('_')
        val normalized = if (prefix == "no" || prefix == "nn") "nb" else prefix
        return if (normalized in SUPPORTED_LOCALES) normalized else "en"
    }

    private fun localizedResources(context: Context): android.content.res.Resources {
        val code = resolveLocaleCode(context)
        val cfg = android.content.res.Configuration(context.resources.configuration)
        cfg.setLocale(java.util.Locale.forLanguageTag(code))
        return context.createConfigurationContext(cfg).resources
    }

    private fun notifStr(
        context: Context,
        name: String,
        fallback: String,
        vararg args: Any
    ): String {
        val res = localizedResources(context)
        val id = res.getIdentifier(name, "string", context.packageName)
        if (id == 0) return fallback
        return runCatching {
            if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
        }.getOrDefault(fallback)
    }

    private fun showLiveRecordingNotification(
        context: Context,
        range: RangeLocation,
        sessionId: String,
        startedAtIso: String
    ) {
        if (!canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureNotificationChannels(nm)

        val arrivalMillis = runCatching { Instant.parse(startedAtIso).toEpochMilli() }
            .getOrDefault(System.currentTimeMillis())

        val contentIntent = buildOpenSessionPendingIntent(context, activeNotificationId(range.id), sessionId)
        val title = notifStr(context, "notif_recording_title", "Recording: ${range.name}", range.name)
        val body = notifStr(
            context,
            "notif_recording_body",
            "Timer running at the range. Tap to fill in rounds, ammo & target photos."
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ACTIVE_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setWhen(arrivalMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        nm.notify(activeNotificationId(range.id), notif)
    }

    private fun updateUnfilledSummaryNotification(
        context: Context,
        unfilled: List<UnfilledVisitSummary>
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (unfilled.isEmpty()) {
            nm.cancel(UNFILLED_SUMMARY_NOTIFICATION_ID)
            return
        }
        if (!canPostNotifications(context)) return
        ensureNotificationChannels(nm)

        val (title, body, targetSessionId) = if (unfilled.size == 1) {
            val single = unfilled.first()
            Triple(
                notifStr(context, "notif_finished_title", "Finished: ${single.rangeName} (${single.durationMinutes} min)", single.rangeName, single.durationMinutes),
                notifStr(context, "notif_finished_body", "Clock stopped when you left the range. Tap to fill in your log entry."),
                single.sessionId
            )
        } else {
            val names = unfilled.takeLast(3).joinToString(", ") { "${it.rangeName} (${it.durationMinutes}m)" }
            Triple(
                notifStr(context, "notif_unfilled_title", "${unfilled.size} unfilled range visits", unfilled.size),
                notifStr(context, "notif_unfilled_body", "Tap to fill in your past trips: $names", unfilled.size, names),
                OPEN_UNFILLED_QUEUE_TOKEN
            )
        }

        val contentIntent = buildOpenSessionPendingIntent(context, UNFILLED_SUMMARY_NOTIFICATION_ID, targetSessionId)
        val notif = NotificationCompat.Builder(context, CHANNEL_ACTIVE_ID)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(false)
            .setOngoing(false)
            .setAutoCancel(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        nm.notify(UNFILLED_SUMMARY_NOTIFICATION_ID, notif)
    }

    private fun showQuietSavedNotification(
        context: Context,
        rangeName: String,
        elapsedMinutes: Int,
        sessionId: String
    ) {
        if (!canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureNotificationChannels(nm)

        val contentIntent = buildOpenSessionPendingIntent(context, QUIET_SAVED_NOTIFICATION_ID, sessionId)
        val notif = NotificationCompat.Builder(context, CHANNEL_QUIET_ID)
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setContentTitle(
                notifStr(context, "notif_saved_title", "Visit Saved: $rangeName ($elapsedMinutes min)", rangeName, elapsedMinutes)
            )
            .setContentText(
                notifStr(context, "notif_saved_body", "Clock stopped on departure. Tap to view your completed session.")
            )
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setSilent(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        nm.notify(QUIET_SAVED_NOTIFICATION_ID, notif)
    }

    private fun ensureNotificationChannels(nm: NotificationManager) {
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ACTIVE_ID,
                "Range Visit Auto-Timer",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Live range timer and finished range visit reminders."
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_QUIET_ID,
                "Range Visit Summaries",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Quiet confirmations when an already-filled range visit finishes."
            }
        )
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun buildOpenSessionPendingIntent(
        context: Context,
        requestCode: Int,
        sessionId: String
    ): PendingIntent? {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
        } ?: return null
        return PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun activeNotificationId(rangeId: String): Int = 5000 + (rangeId.hashCode() and 0x7FFF)

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RangeGeofenceReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 4109, intent, flags)
    }

    // --- SharedPreferences State Helpers ---

    private fun loadActiveVisits(prefs: SharedPreferences): MutableMap<String, ActiveVisitRecord> {
        val raw = prefs.getString(KEY_ACTIVE_VISITS, "{}") ?: "{}"
        return runCatching {
            json.decodeFromString<Map<String, ActiveVisitRecord>>(raw).toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun saveActiveVisits(prefs: SharedPreferences, map: Map<String, ActiveVisitRecord>) {
        prefs.edit().putString(KEY_ACTIVE_VISITS, json.encodeToString(map)).apply()
    }

    private fun loadRecentlyEnded(prefs: SharedPreferences): MutableMap<String, RecentlyEndedRecord> {
        val raw = prefs.getString(KEY_RECENTLY_ENDED, "{}") ?: "{}"
        return runCatching {
            json.decodeFromString<Map<String, RecentlyEndedRecord>>(raw).toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun saveRecentlyEnded(prefs: SharedPreferences, map: Map<String, RecentlyEndedRecord>) {
        prefs.edit().putString(KEY_RECENTLY_ENDED, json.encodeToString(map)).apply()
    }

    private fun loadUnfilledVisits(prefs: SharedPreferences): List<UnfilledVisitSummary> {
        val raw = prefs.getString(KEY_UNFILLED_VISITS, "[]") ?: "[]"
        return runCatching {
            json.decodeFromString<List<UnfilledVisitSummary>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun saveUnfilledVisits(prefs: SharedPreferences, list: List<UnfilledVisitSummary>) {
        prefs.edit().putString(KEY_UNFILLED_VISITS, json.encodeToString(list)).apply()
    }

    private fun loadReviewedSessionIds(prefs: SharedPreferences): Set<String> {
        val raw = prefs.getString(KEY_REVIEWED_SESSIONS, "[]") ?: "[]"
        return runCatching {
            json.decodeFromString<List<String>>(raw).toSet()
        }.getOrDefault(emptySet())
    }

    private fun saveReviewedSessionIds(prefs: SharedPreferences, ids: Set<String>) {
        // Keep last 50 reviewed IDs so SharedPreferences stays tiny
        val bounded = ids.toList().takeLast(50)
        prefs.edit().putString(KEY_REVIEWED_SESSIONS, json.encodeToString(bounded)).apply()
    }
}
