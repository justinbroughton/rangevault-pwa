package com.rangevault.platform

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

actual object PlatformBridge {
    private const val FIRESTORE_CACHE_BYTES = 100L * 1024L * 1024L
    private val json = Json { ignoreUnknownKeys = true }
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var firestoreConfigured = false
    private var authStateListener: FirebaseAuth.AuthStateListener? = null
    private var syncMetaCallback: ((FirestoreSyncMeta) -> Unit)? = null
    private var lastSyncMeta = FirestoreSyncMeta()

    actual fun todayIsoDate(): String = LocalDate.now().toString()
    actual fun nowIsoTimestamp(): String = Instant.now().toString()
    actual fun generateUuid(): String = UUID.randomUUID().toString()

    actual fun decodeDataUrlToImageBitmap(dataUrl: String): ImageBitmap? {
        return runCatching {
            val b64 = dataUrl.substringAfter("base64,", "")
            if (b64.isEmpty()) return null
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    actual fun isFirebaseConfigured(): Boolean {
        val ctx = AndroidHostBridge.contextOrNull() ?: return false
        return runCatching {
            if (FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx) != null
            } else {
                true
            }
        }.getOrDefault(false)
    }

    actual fun isOnline(): Boolean = AndroidHostBridge.isOnline()

    actual fun requestPersistentStorage(onResult: (Boolean) -> Unit) {
        // Native Android app storage is persistent by default
        onResult(true)
    }

    actual fun observeOnlineStatus(onChange: (Boolean) -> Unit) {
        AndroidHostBridge.observeOnlineStatus(onChange)
    }

    actual fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit) {
        // Not applicable to native Android app
    }

    actual fun applyServiceWorkerUpdate() {
        // Not applicable to native Android app
    }

    actual fun triggerTextDownload(filename: String, mimeType: String, content: String) {
        AndroidHostBridge.launchSaveTextFile(filename, content)
    }

    actual fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit) {
        AndroidHostBridge.launchCsvPicker(onLoaded, onError)
    }

    actual fun captureAndQueuePhoto(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        AndroidHostBridge.launchPhotoPicker(onCaptured, onError)
    }

    actual fun pickTargetPhotoFromGooglePhotos(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        // Android's native Photo Picker (PickVisualMedia) includes Google Photos cloud library directly
        // with zero web OAuth warnings or popups.
        AndroidHostBridge.launchPhotoPicker(onCaptured, onError)
    }

    actual fun cancelGooglePhotosPicker() {
        // Handled natively by Android Photo Picker activity result
    }

    actual fun pasteTargetPhotoFromClipboard(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        AndroidHostBridge.pasteImageFromClipboard(onCaptured, onError)
    }

    actual fun flushPendingPhotos(
        userId: String,
        onUploaded: (PhotoUploadedEvent) -> Unit,
        onPendingCountChanged: (Int) -> Unit
    ) {
        // Spark/Firestore-only thumbnail sync: no Cloud Storage queue pending
        onPendingCountChanged(0)
    }

    actual fun getPendingPhotoCount(onCount: (Int) -> Unit) {
        onCount(0)
    }

    actual fun deletePendingPhoto(photoId: String) {
        // No local Cloud Storage queue on Spark mode
    }

    // --- Firebase Auth & Firestore ---

    private fun getDb(): FirebaseFirestore? {
        if (!isFirebaseConfigured()) return null
        val db = FirebaseFirestore.getInstance()
        if (!firestoreConfigured) {
            firestoreConfigured = true
            runCatching {
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(FIRESTORE_CACHE_BYTES)
                            .build()
                    )
                    .build()
                db.firestoreSettings = settings
            }
        }
        return db
    }

    private fun emitSyncMeta(fromCache: Boolean, hasPendingWrites: Boolean) {
        val next = FirestoreSyncMeta(fromCache = fromCache, hasPendingWrites = hasPendingWrites)
        if (next != lastSyncMeta) {
            lastSyncMeta = next
            syncMetaCallback?.let { cb -> AndroidHostBridge.runOnMain { cb(next) } }
        }
    }

    actual fun initFirebase(
        onAuthChanged: (FirebaseAuthPayload?) -> Unit,
        onSyncMetaChanged: (FirestoreSyncMeta) -> Unit
    ) {
        syncMetaCallback = onSyncMetaChanged
        if (!isFirebaseConfigured()) {
            AndroidHostBridge.runOnMain { onAuthChanged(null) }
            return
        }
        getDb()?.addSnapshotsInSyncListener {
            emitSyncMeta(fromCache = lastSyncMeta.fromCache, hasPendingWrites = false)
        }
        val auth = FirebaseAuth.getInstance()
        authStateListener?.let { auth.removeAuthStateListener(it) }
        val listener = FirebaseAuth.AuthStateListener { fa ->
            val user = fa.currentUser
            val payload = user?.let {
                FirebaseAuthPayload(
                    uid = it.uid,
                    displayName = it.displayName,
                    email = it.email
                )
            }
            AndroidHostBridge.runOnMain { onAuthChanged(payload) }
        }
        authStateListener = listener
        auth.addAuthStateListener(listener)
    }

    actual fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (!isFirebaseConfigured()) {
            onError("Firebase is not configured. Add androidApp/google-services.json first.")
            return
        }
        val activity = AndroidHostBridge.currentActivity()
        if (activity == null) {
            onError("Activity unavailable for Google Sign-In.")
            return
        }
        val webClientIdRes = activity.resources.getIdentifier(
            "default_web_client_id",
            "string",
            activity.packageName
        )
        if (webClientIdRes == 0) {
            onError("Missing default_web_client_id. Verify google-services.json includes Google Sign-In OAuth client.")
            return
        }
        val webClientId = activity.getString(webClientIdRes)

        authScope.launch {
            try {
                val credentialManager = CredentialManager.create(activity)
                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                val response = credentialManager.getCredential(activity, request)
                val cred = response.credential
                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                    val fbCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                    FirebaseAuth.getInstance()
                        .signInWithCredential(fbCred)
                        .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                        .addOnFailureListener { err ->
                            AndroidHostBridge.runOnMain {
                                onError(err.localizedMessage ?: "Firebase Google Sign-In failed.")
                            }
                        }
                } else {
                    onError("Unexpected Google Sign-In credential type.")
                }
            } catch (_: GetCredentialCancellationException) {
                onError("Google Sign-In was cancelled.")
            } catch (_: NoCredentialException) {
                onError("No Google account available on this device, or SHA-1 fingerprint needs to be added in Firebase Console.")
            } catch (err: Exception) {
                onError(err.localizedMessage ?: "Google Sign-In could not be completed.")
            }
        }
    }

    actual fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (!isFirebaseConfigured()) { onError("Firebase is not configured."); return }
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Invalid email or password.") } }
    }

    actual fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (!isFirebaseConfigured()) { onError("Firebase is not configured."); return }
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Could not create account.") } }
    }

    actual fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        onError("Use Google Sign-In on Android.")
    }

    actual fun signOut(onComplete: () -> Unit) {
        AndroidHostBridge.contextOrNull()?.let { RangeGeofenceManager.clearAllGeofences(it) }
        if (isFirebaseConfigured()) {
            FirebaseAuth.getInstance().signOut()
        }
        val ctx = AndroidHostBridge.contextOrNull()
        if (ctx != null) {
            authScope.launch {
                runCatching {
                    CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest())
                }
                onComplete()
            }
        } else {
            onComplete()
        }
    }

    // --- Real-time Firestore Listeners ---

    actual fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        val reg = db.collection("users").document(userId).collection("firearms")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null || snap == null) {
                    AndroidHostBridge.runOnMain { onError("Failed to sync firearms.") }
                    return@addSnapshotListener
                }
                emitSyncMeta(snap.metadata.isFromCache, snap.metadata.hasPendingWrites())
                val arr = JsonArray(snap.documents.map { docToJsonObject(it) })
                AndroidHostBridge.runOnMain { onUpdate(arr.toString()) }
            }
        return { reg.remove() }
    }

    actual fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        val reg = db.collection("users").document(userId).collection("ranges")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null || snap == null) {
                    AndroidHostBridge.runOnMain { onError("Failed to sync ranges.") }
                    return@addSnapshotListener
                }
                emitSyncMeta(snap.metadata.isFromCache, snap.metadata.hasPendingWrites())
                val arr = JsonArray(snap.documents.map { docToJsonObject(it) })
                AndroidHostBridge.runOnMain { onUpdate(arr.toString()) }
            }
        return { reg.remove() }
    }

    actual fun saveRange(
        userId: String,
        rangeJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val map = parseJsonObjectToMutableMap(rangeJson)
            val id = map["id"] as? String ?: throw IllegalArgumentException("Missing range id")
            val isHome = (map["isHome"] as? Boolean) == true || id == "home"
            val payload = mutableMapOf<String, Any?>(
                "id" to id,
                "name" to map["name"],
                "address" to map["address"],
                "latitude" to map["latitude"],
                "longitude" to map["longitude"],
                "radiusFeet" to ((map["radiusFeet"] as? Number)?.toLong()?.coerceIn(100L, 5000L) ?: 500L),
                "mapsUrl" to map["mapsUrl"],
                "isHome" to isHome,
                "autoTrackEnabled" to if (isHome) false else ((map["autoTrackEnabled"] as? Boolean) ?: true),
                "notes" to map["notes"],
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }
            val ref = db.collection("users").document(userId).collection("ranges").document(id)
            val batch = db.batch()
            if (isNew) {
                batch.set(ref, payload)
            } else {
                batch.set(ref, payload, SetOptions.merge())
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to save range.") } }
        }.onFailure {
            onError("Invalid range payload.")
        }
    }

    actual fun deleteRange(
        userId: String,
        rangeId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        if (rangeId.isBlank() || rangeId == "home") {
            onError("The Home location cannot be deleted.")
            return
        }
        val batch = db.batch()
        batch.delete(db.collection("users").document(userId).collection("ranges").document(rangeId))
        batch.commit()
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to delete range.") } }
    }

    actual fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val ids = json.parseToJsonElement(sessionIdsJson).jsonArray
                .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { s -> s.isNotBlank() } }
            if (ids.isEmpty()) {
                AndroidHostBridge.runOnMain { onSuccess() }
                return
            }
            val sessionsCol = db.collection("users").document(userId).collection("sessions")
            val chunks = ids.chunked(400)
            fun commitNext(index: Int) {
                if (index >= chunks.size) {
                    AndroidHostBridge.runOnMain { onSuccess() }
                    return
                }
                val batch = db.batch()
                for (sid in chunks[index]) {
                    batch.update(
                        sessionsCol.document(sid),
                        mapOf(
                            "rangeId" to rangeId,
                            "location" to newRangeName,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit()
                    .addOnSuccessListener { commitNext(index + 1) }
                    .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to update linked sessions.") } }
            }
            commitNext(0)
        }.onFailure {
            onError("Invalid session rename payload.")
        }
    }

    actual fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) = AndroidHostBridge.searchAddress(query, onResults, onError)

    actual fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) = AndroidHostBridge.findNearbyRanges(latitude, longitude, radiusMiles, onResults, onError)

    actual fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean =
        AndroidHostBridge.getLocalBoolPref(key, defaultValue)

    actual fun setLocalBoolPref(key: String, value: Boolean) =
        AndroidHostBridge.setLocalBoolPref(key, value)

    actual fun getLocalStringPref(key: String, defaultValue: String): String =
        AndroidHostBridge.getLocalStringPref(key, defaultValue)

    actual fun setLocalStringPref(key: String, value: String) =
        AndroidHostBridge.setLocalStringPref(key, value)

    actual fun getDeviceLanguageCode(): String =
        java.util.Locale.getDefault().language.lowercase()

    actual fun openExternalUrl(url: String) = AndroidHostBridge.openExternalUrl(url)

    actual fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) = AndroidHostBridge.getCurrentLocation(onLocation, onError)

    actual fun getGeofenceStatus(): GeofenceStatus {
        val ctx = AndroidHostBridge.contextOrNull() ?: return GeofenceStatus(supported = true)
        return RangeGeofenceManager.getStatus(ctx)
    }

    actual fun requestGeofencePermissions(onUpdated: (GeofenceStatus) -> Unit) =
        AndroidHostBridge.requestGeofencePermissions(onUpdated)

    actual fun syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSynced: (GeofenceStatus) -> Unit
    ) {
        val ctx = AndroidHostBridge.contextOrNull()
        if (ctx == null) {
            onSynced(GeofenceStatus(supported = true))
            return
        }
        RangeGeofenceManager.syncGeofences(
            context = ctx,
            userId = userId,
            rangesJson = rangesJson,
            defaultFirearmId = defaultFirearmId,
            defaultFirearmName = defaultFirearmName,
            onSynced = { status -> AndroidHostBridge.runOnMain { onSynced(status) } }
        )
    }

    actual fun consumePendingOpenSessionId(): String? = AndroidHostBridge.consumePendingOpenSessionId()

    actual fun observePendingOpenSession(onSessionId: (String) -> Unit) =
        AndroidHostBridge.observePendingOpenSession(onSessionId)

    actual fun syncUnfilledVisitNotifications(unfilledJson: String) {
        val ctx = AndroidHostBridge.contextOrNull() ?: return
        runCatching {
            val summaries = json.decodeFromString<List<RangeGeofenceManager.UnfilledVisitSummary>>(unfilledJson)
            RangeGeofenceManager.syncUnfilledNotificationFromState(ctx, summaries)
        }
    }

    actual fun subscribeSessions(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        val reg = db.collection("users").document(userId).collection("sessions")
            .orderBy("sessionDate", Query.Direction.DESCENDING)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null || snap == null) {
                    AndroidHostBridge.runOnMain { onError("Failed to sync sessions.") }
                    return@addSnapshotListener
                }
                emitSyncMeta(snap.metadata.isFromCache, snap.metadata.hasPendingWrites())
                val arr = JsonArray(snap.documents.map { docToJsonObject(it) })
                AndroidHostBridge.runOnMain { onUpdate(arr.toString()) }
            }
        return { reg.remove() }
    }

    actual fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        val reg = db.collection("users").document(userId).collection("maintenance_logs")
            .orderBy("serviceDate", Query.Direction.DESCENDING)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null || snap == null) {
                    AndroidHostBridge.runOnMain { onError("Failed to sync maintenance logs.") }
                    return@addSnapshotListener
                }
                emitSyncMeta(snap.metadata.isFromCache, snap.metadata.hasPendingWrites())
                val arr = JsonArray(snap.documents.map { docToJsonObject(it) })
                AndroidHostBridge.runOnMain { onUpdate(arr.toString()) }
            }
        return { reg.remove() }
    }

    // --- Atomic Firestore WriteBatch Operations ---

    actual fun saveFirearm(
        userId: String,
        firearmJson: String,
        baselineDelta: Int,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val map = parseJsonObjectToMutableMap(firearmJson)
            val id = map["id"] as? String ?: throw IllegalArgumentException("Missing firearm id")
            val isActive = map["isActive"] as? Boolean ?: true
            val isDefault = (map["isDefault"] as? Boolean ?: false) && isActive
            val isBorrowedOrRented = map["isBorrowedOrRented"] as? Boolean ?: false
            val ref = db.collection("users").document(userId).collection("firearms").document(id)
            val batch = db.batch()

            if (isNew) {
                map["isDefault"] = isDefault
                map["isBorrowedOrRented"] = isBorrowedOrRented
                map["createdAt"] = FieldValue.serverTimestamp()
                map["updatedAt"] = FieldValue.serverTimestamp()
                batch.set(ref, map)
            } else {
                val updatePayload = mutableMapOf<String, Any?>(
                    "name" to map["name"],
                    "manufacturer" to map["manufacturer"],
                    "model" to map["model"],
                    "caliber" to map["caliber"],
                    "baselineRounds" to map["baselineRounds"],
                    "cleaningIntervalRounds" to map["cleaningIntervalRounds"],
                    "attachmentsConfig" to (map["attachmentsConfig"] ?: emptyMap<String, Any?>()),
                    "isActive" to isActive,
                    "isDefault" to isDefault,
                    "isBorrowedOrRented" to isBorrowedOrRented,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (baselineDelta != 0) {
                    updatePayload["lifetimeRounds"] = FieldValue.increment(baselineDelta.toLong())
                }
                batch.update(ref, updatePayload)
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to save firearm.") } }
        }.onFailure {
            onError("Invalid firearm payload.")
        }
    }

    actual fun setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val prevIds = json.parseToJsonElement(previousDefaultIdsJson).jsonArray
                .mapNotNull { (it as? JsonPrimitive)?.content }
            val firearmsCol = db.collection("users").document(userId).collection("firearms")
            val batch = db.batch()
            for (prevId in prevIds) {
                if (prevId.isNotBlank() && prevId != firearmId) {
                    batch.update(
                        firearmsCol.document(prevId),
                        mapOf("isDefault" to false, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            if (firearmId.isNotBlank()) {
                batch.update(
                    firearmsCol.document(firearmId),
                    mapOf("isDefault" to true, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to update default firearm.") } }
        }.onFailure {
            onError("Invalid default firearm request.")
        }
    }

    actual fun saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val sessionMap = parseJsonObjectToMutableMap(sessionJson)
            val id = sessionMap["id"] as? String ?: throw IllegalArgumentException("Missing session id")
            val deltas = parseIntDeltas(roundDeltasJson)

            // Strip transient localPreviewUrl from photos before saving to Firestore
            val rawPhotos = sessionMap["photos"] as? List<*>
            if (rawPhotos != null) {
                sessionMap["photos"] = rawPhotos.mapNotNull { item ->
                    (item as? Map<*, *>)?.entries
                        ?.filter { it.key != "localPreviewUrl" }
                        ?.associate { it.key.toString() to it.value }
                }
            }
            sessionMap["updatedAt"] = FieldValue.serverTimestamp()
            if (isNew) {
                sessionMap["createdAt"] = FieldValue.serverTimestamp()
            }

            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            val sessionRef = userDoc.collection("sessions").document(id)
            if (isNew) {
                batch.set(sessionRef, sessionMap)
            } else {
                batch.set(sessionRef, sessionMap, SetOptions.merge())
            }

            for ((firearmId, delta) in deltas) {
                if (delta != 0L) {
                    val fRef = userDoc.collection("firearms").document(firearmId)
                    batch.update(
                        fRef,
                        mapOf(
                            "lifetimeRounds" to FieldValue.increment(delta),
                            "roundsSinceCleaning" to FieldValue.increment(delta),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.commit()
                .addOnSuccessListener {
                    AndroidHostBridge.contextOrNull()?.let { ctx ->
                        if ((sessionMap["needsReview"] as? Boolean) == false) {
                            RangeGeofenceManager.markVisitReviewedLocally(ctx, id)
                        }
                        if ((sessionMap["isActiveVisit"] as? Boolean) == false) {
                            RangeGeofenceManager.markVisitFinishedLocally(ctx, id, manuallyStopped = true)
                        }
                    }
                    AndroidHostBridge.runOnMain { onSuccess() }
                }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to save session.") } }
        }.onFailure {
            onError("Invalid session payload.")
        }
    }

    actual fun deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val deltas = parseIntDeltas(roundDeltasJson)
            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            batch.delete(userDoc.collection("sessions").document(sessionId))
            for ((firearmId, delta) in deltas) {
                if (delta != 0L) {
                    val fRef = userDoc.collection("firearms").document(firearmId)
                    batch.update(
                        fRef,
                        mapOf(
                            "lifetimeRounds" to FieldValue.increment(delta),
                            "roundsSinceCleaning" to FieldValue.increment(delta),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit()
                .addOnSuccessListener {
                    AndroidHostBridge.contextOrNull()?.let {
                        RangeGeofenceManager.markVisitFinishedLocally(it, sessionId)
                    }
                    AndroidHostBridge.runOnMain { onSuccess() }
                }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to delete session.") } }
        }.onFailure {
            onError("Invalid delete request.")
        }
    }

    actual fun logMaintenanceBatch(
        userId: String,
        logJson: String,
        resetCleaningCounter: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val logMap = parseJsonObjectToMutableMap(logJson)
            val id = logMap["id"] as? String ?: throw IllegalArgumentException("Missing maintenance id")
            val firearmId = logMap["firearmId"] as? String
            logMap["createdAt"] = FieldValue.serverTimestamp()

            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            batch.set(userDoc.collection("maintenance_logs").document(id), logMap)
            if (resetCleaningCounter && !firearmId.isNullOrBlank()) {
                batch.update(
                    userDoc.collection("firearms").document(firearmId),
                    mapOf("roundsSinceCleaning" to 0L, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to log maintenance.") } }
        }.onFailure {
            onError("Invalid maintenance payload.")
        }
    }

    actual fun commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val firearms = json.parseToJsonElement(firearmsJson).jsonArray
                .map { jsonElementToFirestoreValue(it) as MutableMap<String, Any?> }
            val sessions = json.parseToJsonElement(sessionsJson).jsonArray
                .map { jsonElementToFirestoreValue(it) as MutableMap<String, Any?> }
            val increments = parseIntDeltas(roundIncrementsJson).toMutableMap()

            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()

            for (f in firearms) {
                val id = f["id"] as? String ?: continue
                val initialDelta = increments.remove(id) ?: 0L
                val baseline = (f["baselineRounds"] as? Number)?.toLong() ?: 0L
                f["lifetimeRounds"] = baseline + initialDelta
                f["roundsSinceCleaning"] = initialDelta
                f["createdAt"] = FieldValue.serverTimestamp()
                f["updatedAt"] = FieldValue.serverTimestamp()
                batch.set(userDoc.collection("firearms").document(id), f)
            }

            for (s in sessions) {
                val id = s["id"] as? String ?: continue
                s["createdAt"] = FieldValue.serverTimestamp()
                s["updatedAt"] = FieldValue.serverTimestamp()
                batch.set(userDoc.collection("sessions").document(id), s)
            }

            for ((firearmId, delta) in increments) {
                if (delta != 0L) {
                    batch.update(
                        userDoc.collection("firearms").document(firearmId),
                        mapOf(
                            "lifetimeRounds" to FieldValue.increment(delta),
                            "roundsSinceCleaning" to FieldValue.increment(delta),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to commit CSV import batch.") } }
        }.onFailure {
            onError("Invalid import batch payload.")
        }
    }

    actual fun updateSessionPhotoUploaded(
        userId: String,
        sessionId: String,
        photoId: String,
        downloadUrl: String,
        onComplete: () -> Unit
    ) {
        onComplete()
    }

    // --- JSON <-> Firestore Conversion Helpers ---

    @Suppress("UNCHECKED_CAST")
    private fun parseJsonObjectToMutableMap(rawJson: String): MutableMap<String, Any?> {
        val obj = json.parseToJsonElement(rawJson).jsonObject
        return jsonElementToFirestoreValue(obj) as MutableMap<String, Any?>
    }

    private fun parseIntDeltas(rawJson: String): Map<String, Long> {
        val obj = json.parseToJsonElement(rawJson.ifBlank { "{}" }).jsonObject
        return obj.entries.mapNotNull { (k, v) ->
            val num = (v as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            k to num
        }.toMap()
    }

    private fun jsonElementToFirestoreValue(el: JsonElement): Any? = when (el) {
        is JsonNull -> null
        is JsonPrimitive -> when {
            el.isString -> el.content
            el.booleanOrNull != null -> el.booleanOrNull
            el.longOrNull != null -> el.longOrNull
            el.doubleOrNull != null -> el.doubleOrNull
            else -> el.content
        }
        is JsonArray -> el.map { jsonElementToFirestoreValue(it) }
        is JsonObject -> el.entries.associateTo(mutableMapOf()) { (k, v) -> k to jsonElementToFirestoreValue(v) }
    }

    private fun docToJsonObject(doc: DocumentSnapshot): JsonObject {
        val data = doc.data ?: emptyMap()
        val entries = LinkedHashMap<String, JsonElement>(data.size + 1)
        for ((k, v) in data) {
            entries[k] = firestoreValueToJsonElement(v)
        }
        entries["id"] = JsonPrimitive(doc.id)
        return JsonObject(entries)
    }

    private fun firestoreValueToJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Timestamp -> JsonPrimitive(Instant.ofEpochSecond(value.seconds, value.nanoseconds.toLong()).toString())
        is List<*> -> JsonArray(value.map { firestoreValueToJsonElement(it) })
        is Map<*, *> -> JsonObject(
            value.entries.associate { (k, v) -> k.toString() to firestoreValueToJsonElement(v) }
        )
        else -> JsonPrimitive(value.toString())
    }
}
