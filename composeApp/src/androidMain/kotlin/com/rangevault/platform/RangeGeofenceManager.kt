package com.rangevault.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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

/**
 * Manages hardware-assisted Play Services circular geofences (default 500 ft = 152.4 m) with a
 * 3-minute dwell delay to avoid drive-by false triggers, automatically starting and stopping
 * Firestore range visit sessions and updating live notifications.
 */
object RangeGeofenceManager {
    const val EXTRA_OPEN_SESSION_ID = "rangevault_open_session_id"
    private const val PREFS_NAME = "rangevault_geofence_prefs"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_RANGES_JSON = "ranges_json"
    private const val KEY_DEFAULT_FIREARM_ID = "default_firearm_id"
    private const val KEY_DEFAULT_FIREARM_NAME = "default_firearm_name"
    private const val KEY_ACTIVE_COUNT = "active_geofence_count"
    private const val KEY_ACTIVE_VISITS = "active_visits_json"

    private const val CHANNEL_ID = "rangevault_visits"
    private const val DWELL_MILLIS = 3 * 60 * 1000 // 3 minutes inside 500 ft before starting clock
    private const val DWELL_BACKDATE_SECONDS = 180L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class ActiveVisitRecord(
        val sessionId: String,
        val rangeId: String,
        val rangeName: String,
        val startedAt: String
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
            .take(90) // Play Services allows up to 100 geofences per app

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
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
            ?: prefs.getString(KEY_USER_ID, null)
        if (uid.isNullOrBlank()) {
            onComplete()
            return
        }

        val ranges = runCatching {
            json.decodeFromString<List<RangeLocation>>(prefs.getString(KEY_RANGES_JSON, "[]") ?: "[]")
        }.getOrDefault(emptyList()).associateBy { it.id }

        val targetIds = triggeringIds.distinct().filter { it in ranges }
        if (targetIds.isEmpty()) {
            onComplete()
            return
        }

        val db = runCatching { FirebaseFirestore.getInstance() }.getOrNull()
        if (db == null) {
            onComplete()
            return
        }

        var remaining = targetIds.size
        val markDone = {
            remaining--
            if (remaining <= 0) onComplete()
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
            else -> onComplete()
        }
    }

    private fun handleArrival(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        range: RangeLocation,
        prefs: android.content.SharedPreferences,
        onDone: () -> Unit
    ) {
        val activeMap = loadActiveVisits(prefs)
        if (activeMap.containsKey(range.id)) {
            onDone()
            return
        }

        val arrivalInstant = Instant.now().minusSeconds(DWELL_BACKDATE_SECONDS)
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

        db.collection("users").document(uid)
            .collection("sessions").document(sessionId)
            .set(sessionPayload)
            .addOnSuccessListener {
                activeMap[range.id] = ActiveVisitRecord(
                    sessionId = sessionId,
                    rangeId = range.id,
                    rangeName = range.name,
                    startedAt = startedAtIso
                )
                saveActiveVisits(prefs, activeMap)
                showVisitNotification(
                    context = context,
                    notificationId = range.id.hashCode(),
                    title = "At ${range.name} — Clock Started",
                    body = "Auto-timing your visit. Tap to add rounds, ammo, or target photos.",
                    sessionId = sessionId,
                    ongoing = true
                )
                onDone()
            }
            .addOnFailureListener {
                onDone()
            }
    }

    private fun handleDeparture(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        range: RangeLocation,
        prefs: android.content.SharedPreferences,
        onDone: () -> Unit
    ) {
        val activeMap = loadActiveVisits(prefs)
        val cached = activeMap.remove(range.id)
        saveActiveVisits(prefs, activeMap)

        val nowIso = Instant.now().toString()
        val sessionsCol = db.collection("users").document(uid).collection("sessions")

        if (cached != null) {
            val elapsed = RangeLocationUtils.computeElapsedMinutes(cached.startedAt, nowIso)
            sessionsCol.document(cached.sessionId)
                .update(
                    mapOf(
                        "endedAt" to nowIso,
                        "durationMinutes" to elapsed.toLong(),
                        "isActiveVisit" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .addOnCompleteListener {
                    showVisitNotification(
                        context = context,
                        notificationId = range.id.hashCode(),
                        title = "Visit Recorded: ${range.name} ($elapsed min)",
                        body = "Clock stopped when you left the range. Tap to add or review details.",
                        sessionId = cached.sessionId,
                        ongoing = false
                    )
                    onDone()
                }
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
                var lastSessionId = docs.first().id
                var lastElapsed = 1
                for (doc in docs) {
                    val started = doc.getString("startedAt")
                    val elapsed = RangeLocationUtils.computeElapsedMinutes(started, nowIso)
                    lastSessionId = doc.id
                    lastElapsed = elapsed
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
                batch.commit().addOnCompleteListener {
                    showVisitNotification(
                        context = context,
                        notificationId = range.id.hashCode(),
                        title = "Visit Recorded: ${range.name} ($lastElapsed min)",
                        body = "Clock stopped when you left the range. Tap to review details.",
                        sessionId = lastSessionId,
                        ongoing = false
                    )
                    onDone()
                }
            }
            .addOnFailureListener {
                onDone()
            }
    }

    fun markVisitFinishedLocally(context: Context, sessionId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeMap = loadActiveVisits(prefs)
        val removedKeys = activeMap.entries.filter { it.value.sessionId == sessionId }.map { it.key }
        if (removedKeys.isNotEmpty()) {
            removedKeys.forEach { activeMap.remove(it) }
            saveActiveVisits(prefs, activeMap)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            removedKeys.forEach { nm?.cancel(it.hashCode()) }
        }
    }

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RangeGeofenceReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 4109, intent, flags)
    }

    private fun loadActiveVisits(prefs: android.content.SharedPreferences): MutableMap<String, ActiveVisitRecord> {
        val raw = prefs.getString(KEY_ACTIVE_VISITS, "{}") ?: "{}"
        return runCatching {
            json.decodeFromString<Map<String, ActiveVisitRecord>>(raw).toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun saveActiveVisits(
        prefs: android.content.SharedPreferences,
        map: Map<String, ActiveVisitRecord>
    ) {
        prefs.edit().putString(KEY_ACTIVE_VISITS, json.encodeToString(map)).apply()
    }

    private fun showVisitNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        sessionId: String,
        ongoing: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Range Visit Auto-Timer",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when you arrive at or leave a saved shooting range."
        }
        nm.createNotificationChannel(channel)

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
        }
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                notificationId,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        nm.notify(notificationId, notif)
    }
}
