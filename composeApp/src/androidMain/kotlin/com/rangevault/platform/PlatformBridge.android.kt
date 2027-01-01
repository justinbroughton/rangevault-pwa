package com.rangevault.platform

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import android.util.Base64
import android.view.WindowManager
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
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.DryFireAcousticEngine
import com.rangevault.domain.DryFireAudioChunkProcessor
import com.rangevault.domain.DryFireDiagnosticsBuffer
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.EntitlementSnapshot
import com.rangevault.domain.PaywallPackage
import com.rangevault.domain.PRODUCT_ID_ANNUAL
import com.rangevault.domain.PRODUCT_ID_LIFETIME
import com.rangevault.domain.PRODUCT_ID_MONTHLY
import com.rangevault.domain.ProPlanType
import com.rangevault.domain.REVENUECAT_PRO_ENTITLEMENT_ID
import com.revenuecat.purchases.CustomerInfo
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.revenuecat.purchases.PurchaseParams
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesConfiguration
import com.revenuecat.purchases.getCustomerInfoWith
import com.revenuecat.purchases.getOfferingsWith
import com.revenuecat.purchases.interfaces.UpdatedCustomerInfoListener
import com.revenuecat.purchases.logInWith
import com.revenuecat.purchases.logOutWith
import com.revenuecat.purchases.purchaseWith
import com.revenuecat.purchases.restorePurchasesWith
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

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

    actual fun copyTextToClipboard(text: String) {
        val ctx = AndroidHostBridge.contextOrNull() ?: return
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("RangeVault", text))
    }

    actual fun isAmmoBoxScanSupported(): Boolean = true

    actual fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit) {
        AndroidHostBridge.launchAmmoBoxScanner(onText, onError)
    }

    actual fun isAmmoPdfImportSupported(): Boolean = true

    actual fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit) {
        AndroidHostBridge.launchAmmoPdfPicker(onText, onError)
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

    actual fun isAppleSignInSupported(): Boolean = false

    actual fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit) {
        onError("Sign in with Apple is only available on iOS.")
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

    actual fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val db = getDb()
        val auth = if (isFirebaseConfigured()) FirebaseAuth.getInstance() else null
        val user = auth?.currentUser
        if (db == null || user == null) {
            onError("No active signed-in account found.")
            return
        }

        val collections = listOf("firearms", "ranges", "sessions", "session_photos", "maintenance_logs", "ammo_buckets", "preferences")
        val allRefs = mutableListOf<DocumentReference>()

        fun commitDeleteChunksAndAuth() {
            val chunks = allRefs.chunked(400)
            fun deleteNextChunk(idx: Int) {
                if (idx >= chunks.size) {
                    AndroidHostBridge.contextOrNull()?.let { RangeGeofenceManager.clearAllGeofences(it) }
                    user.delete()
                        .addOnSuccessListener {
                            val ctx = AndroidHostBridge.contextOrNull()
                            if (ctx != null) {
                                authScope.launch {
                                    runCatching {
                                        CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest())
                                    }
                                    AndroidHostBridge.runOnMain { onSuccess() }
                                }
                            } else {
                                AndroidHostBridge.runOnMain { onSuccess() }
                            }
                        }
                        .addOnFailureListener { err ->
                            AndroidHostBridge.runOnMain {
                                val msg = if (err is FirebaseAuthRecentLoginRequiredException ||
                                    (err.message?.contains("recent", ignoreCase = true) == true)
                                ) {
                                    "For security, please sign out and sign back in, then tap Delete Account again."
                                } else {
                                    err.localizedMessage ?: "Could not delete Firebase Auth account."
                                }
                                onError(msg)
                            }
                        }
                    return
                }
                val batch = db.batch()
                chunks[idx].forEach { ref -> batch.delete(ref) }
                batch.commit()
                    .addOnSuccessListener { deleteNextChunk(idx + 1) }
                    .addOnFailureListener { err ->
                        AndroidHostBridge.runOnMain {
                            onError(err.localizedMessage ?: "Failed to delete cloud records.")
                        }
                    }
            }
            deleteNextChunk(0)
        }

        fun fetchCollection(idx: Int) {
            if (idx >= collections.size) {
                commitDeleteChunksAndAuth()
                return
            }
            db.collection("users").document(userId).collection(collections[idx])
                .get()
                .addOnSuccessListener { snap ->
                    snap.documents.forEach { allRefs.add(it.reference) }
                    fetchCollection(idx + 1)
                }
                .addOnFailureListener { err ->
                    AndroidHostBridge.runOnMain {
                        onError(err.localizedMessage ?: "Failed to read account records for deletion.")
                    }
                }
        }
        fetchCollection(0)
    }

    // --- Dry-Fire Par Timer Audio Tone & Local-Only Mic Click Detection ---

    private class TonePlaybackRequest(
        val pcm: ShortArray,
        val durationMs: Int,
        val shouldBlankMic: Boolean,
        val onStarted: () -> Unit
    )

    private val toneEngineLock = Any()
    private var activeToneFlag: AtomicBoolean? = null
    private val pendingToneRequest = AtomicReference<TonePlaybackRequest?>(null)
    @Volatile
    private var toneSampleRate: Int = 48000
    private val tonePcmCache = HashMap<Long, ShortArray>()

    private val micRunning = AtomicBoolean(false)
    @Volatile
    private var activeMicSensitivity: Float = 0.65f
    @Volatile
    private var activeMicOnLevel: ((Float) -> Unit)? = null
    @Volatile
    private var activeMicOnSpike: ((AcousticSpikeEvent) -> Unit)? = null
    @Volatile
    private var activeMicOnError: ((String) -> Unit)? = null
    @Volatile
    private var toneBlankingUntilMs: Long = 0L
    @Volatile
    private var activeMicProcessor: DryFireAudioChunkProcessor? = null
    private val micProcessorLock = Any()
    @Volatile
    private var debugReplayMode: Boolean = false
    @Volatile
    private var debugCaptureCallback: ((spike: AcousticSpikeEvent, passedCrestGate: Boolean, sinceGoMs: Long, sinceParMs: Long, rawPcm: ShortArray?) -> Unit)? = null
    @Volatile
    private var debugLastGoBeepMs: Long = 0L
    @Volatile
    private var debugLastParBeepMs: Long = 0L
    @Volatile
    private var debugOnParBeepCallback: (() -> Unit)? = null
    private var micThread: Thread? = null

    internal fun setDebugCaptureCallback(
        callback: ((spike: AcousticSpikeEvent, passedCrestGate: Boolean, sinceGoMs: Long, sinceParMs: Long, rawPcm: ShortArray?) -> Unit)?
    ) {
        debugCaptureCallback = callback
    }

    private fun handleDebugSpike(
        spike: AcousticSpikeEvent,
        passedCrestGate: Boolean,
        rawRing: ShortArray?,
        rawRingPos: Long
    ) {
        if (!passedCrestGate && DryFireDiagnosticsBuffer.isEnabled) {
            AndroidHostBridge.runOnMain { DryFireDiagnosticsBuffer.recordDroppedCrest(spike) }
        }
        val cb = debugCaptureCallback ?: return
        val now = System.currentTimeMillis()
        val sinceGo = if (debugLastGoBeepMs > 0L) now - debugLastGoBeepMs else -1L
        val sincePar = if (debugLastParBeepMs > 0L) now - debugLastParBeepMs else -1L
        val rawSnapshot = if (rawRing != null) {
            val avail = minOf(rawRing.size.toLong(), rawRingPos).toInt()
            val copy = ShortArray(avail)
            val start = (rawRingPos - avail).coerceAtLeast(0L)
            for (i in 0 until avail) {
                copy[i] = rawRing[((start + i) % rawRing.size).toInt()]
            }
            copy
        } else {
            null
        }
        cb(spike, passedCrestGate, sinceGo, sincePar, rawSnapshot)
    }

    internal fun setDebugReplayMode(enabled: Boolean) {
        debugReplayMode = enabled
    }

    internal fun setDebugOnParBeep(callback: (() -> Unit)?) {
        debugOnParBeepCallback = callback
    }

    internal fun injectDryFirePcmForDebug(pcm: ShortArray, sampleRate: Int, startOffsetMs: Int = 0) {
        val sr = if (sampleRate > 0) sampleRate else 44100
        val startSample = ((startOffsetMs.toLong() * sr) / 1000L).toInt().coerceIn(0, pcm.size)
        val chunkSize = 512
        val chunkMs = ((chunkSize * 1000L) / sr).coerceAtLeast(1L)
        val chunk = ShortArray(chunkSize)
        var offset = startSample
        val fallbackProcessor by lazy {
            DryFireAudioChunkProcessor(
                sampleRate = sr,
                startedAtMs = System.currentTimeMillis() - 1000L,
                onLevel = { lvl -> AndroidHostBridge.runOnMain { activeMicOnLevel?.invoke(lvl) } },
                onSpike = { spike ->
                    if (micRunning.get()) {
                        AndroidHostBridge.runOnMain { activeMicOnSpike?.invoke(spike) }
                    }
                }
            )
        }
        while (offset < pcm.size) {
            val count = minOf(chunkSize, pcm.size - offset)
            System.arraycopy(pcm, offset, chunk, 0, count)
            val now = System.currentTimeMillis()
            val blankUntil = toneBlankingUntilMs
            synchronized(micProcessorLock) {
                val proc = activeMicProcessor ?: fallbackProcessor
                proc.processChunk(chunk, count, now, blankUntil)
            }
            offset += count
            try {
                Thread.sleep(chunkMs)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun getOrBuildTonePcm(frequencyHz: Int, durationMs: Int, sampleRate: Int): ShortArray {
        val key = (frequencyHz.toLong() shl 32) or (durationMs.toLong() shl 16) or (sampleRate.toLong() and 0xFFFFL)
        synchronized(toneEngineLock) {
            tonePcmCache[key]?.let { return it }
        }
        val sampleCount = ((sampleRate.toLong() * durationMs) / 1000L).toInt().coerceAtLeast(1)
        val pcm = ShortArray(sampleCount)
        val isParTone = frequencyHz < 2000
        // Softer amplitude and longer Hann envelope on Par tones prevent phone-speaker harmonic distortion
        val fadeSec = if (isParTone) 0.018 else 0.006
        val amplitude = if (isParTone) 13100.0 else 28000.0
        val fadeSamples = (sampleRate * fadeSec).toInt().coerceAtLeast(1)
        val omega = 2.0 * PI * frequencyHz / sampleRate
        for (i in 0 until sampleCount) {
            val env = when {
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i.toDouble() / fadeSamples))
                i > sampleCount - fadeSamples -> 0.5 * (1.0 - cos(PI * (sampleCount - i).toDouble() / fadeSamples))
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            pcm[i] = (sin(omega * i) * env * amplitude).toInt().toShort()
        }
        synchronized(toneEngineLock) {
            if (tonePcmCache.size > 16) tonePcmCache.clear()
            tonePcmCache[key] = pcm
        }
        return pcm
    }

    private fun buildLowLatencyToneTrack(sampleRate: Int, bufferSizeBytes: Int): AudioTrack? {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val lowLatency = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        }.getOrNull()
        if (lowLatency != null && lowLatency.state == AudioTrack.STATE_INITIALIZED) {
            return lowLatency
        }
        runCatching { lowLatency?.release() }
        return runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    }

    actual fun prepareTimerAudio(micEnabled: Boolean) {
        val runFlag: AtomicBoolean
        val nativeRate: Int
        synchronized(toneEngineLock) {
            if (activeToneFlag?.get() == true) return
            nativeRate = runCatching {
                AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
            }.getOrDefault(48000).let { if (it in 8000..96000) it else 48000 }
            toneSampleRate = nativeRate
            runFlag = AtomicBoolean(true)
            activeToneFlag = runFlag
        }

        // Pre-render the standard GO and Par tones during STANDBY so zero synthesis runs on the beep
        getOrBuildTonePcm(DryFireTimerEngine.DRY_FIRE_GO_BEEP_HZ, DryFireTimerEngine.DRY_FIRE_GO_BEEP_MS, nativeRate)
        getOrBuildTonePcm(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ, DryFireTimerEngine.DRY_FIRE_PAR_BEEP_MS, nativeRate)

        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val minBuf = AudioTrack.getMinBufferSize(
                nativeRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)
            val track = buildLowLatencyToneTrack(nativeRate, minBuf)
            if (track == null) {
                runFlag.set(false)
                synchronized(toneEngineLock) {
                    if (activeToneFlag === runFlag) activeToneFlag = null
                }
                pendingToneRequest.getAndSet(null)?.let { req ->
                    AndroidHostBridge.runOnMain { req.onStarted() }
                }
                return@Thread
            }

            // Write 5ms chunks of digital silence while armed so AudioFlinger & speaker DAC stay awake
            val silenceFrames = (nativeRate / 200).coerceIn(128, 512)
            val silence = ShortArray(silenceFrames)
            var hasPrimedSilence = false

            try {
                track.play()
                val bufferLatencyMs = ((track.bufferSizeInFrames.toLong() * 1000L) / nativeRate).coerceIn(10L, 140L)
                while (runFlag.get()) {
                    val req = pendingToneRequest.getAndSet(null)
                    if (req != null) {
                        val outDelayMs = if (hasPrimedSilence) {
                            (bufferLatencyMs + 15L).coerceIn(15L, 160L)
                        } else {
                            20L
                        }
                        if (req.shouldBlankMic) {
                            toneBlankingUntilMs = max(
                                toneBlankingUntilMs,
                                System.currentTimeMillis() + outDelayMs + req.durationMs.toLong() + 100L
                            )
                        }
                        val pcm = req.pcm
                        var offset = 0
                        var notified = false
                        while (offset < pcm.size && runFlag.get()) {
                            if (pendingToneRequest.get() != null) break
                            val toWrite = minOf(silenceFrames * 2, pcm.size - offset)
                            val written = track.write(pcm, offset, toWrite)
                            if (!notified) {
                                notified = true
                                val cb = req.onStarted
                                AndroidHostBridge.runOnMainDelayed(outDelayMs) { cb() }
                            }
                            if (written <= 0) break
                            offset += written
                        }
                        if (!notified) {
                            val cb = req.onStarted
                            AndroidHostBridge.runOnMain { cb() }
                        }
                        hasPrimedSilence = true
                    } else {
                        val written = track.write(silence, 0, silence.size)
                        if (written < 0) break
                        hasPrimedSilence = true
                    }
                }
            } catch (_: Exception) {
                pendingToneRequest.getAndSet(null)?.let { req ->
                    AndroidHostBridge.runOnMain { req.onStarted() }
                }
            } finally {
                runFlag.set(false)
                synchronized(toneEngineLock) {
                    if (activeToneFlag === runFlag) activeToneFlag = null
                }
                runCatching { track.pause() }
                runCatching { track.flush() }
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }, "DryFireToneAudio").start()
    }

    actual fun stopTimerAudio() {
        synchronized(toneEngineLock) {
            activeToneFlag?.set(false)
            activeToneFlag = null
        }
        pendingToneRequest.getAndSet(null)?.let { req ->
            AndroidHostBridge.runOnMain { req.onStarted() }
        }
    }

    actual fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit) {
        val safeFreq = frequencyHz.coerceIn(300, 6000)
        val safeDurMs = durationMs.coerceIn(40, 1200)
        val shouldBlankMic = DryFireTimerEngine.shouldBlankMicForTimerTone(safeFreq)
        // Only blank briefly on high-frequency GO beeps (>=2000 Hz); the 750 Hz Par beep stays well below the 6.5 kHz HPF
        if (shouldBlankMic) {
            toneBlankingUntilMs = max(toneBlankingUntilMs, System.currentTimeMillis() + safeDurMs.toLong() + 100L)
        }

        // Ensure warm stream is running (idempotent fast-path if already prepared during STANDBY)
        val needsStart = synchronized(toneEngineLock) { activeToneFlag?.get() != true }
        val sampleRate = if (needsStart) {
            prepareTimerAudio(micRunning.get())
            toneSampleRate
        } else {
            toneSampleRate
        }
        val pcm = getOrBuildTonePcm(safeFreq, safeDurMs, sampleRate)
        val previous = pendingToneRequest.getAndSet(TonePlaybackRequest(pcm, safeDurMs, shouldBlankMic, onStarted))
        if (previous != null) {
            AndroidHostBridge.runOnMain { previous.onStarted() }
        }
        if (debugCaptureCallback != null) {
            val nowTone = System.currentTimeMillis()
            if (safeFreq >= 2000) {
                debugLastGoBeepMs = nowTone
                debugLastParBeepMs = 0L
            } else {
                debugLastParBeepMs = nowTone
            }
        }
        if (safeFreq < 2000) {
            val cb = debugOnParBeepCallback
            if (cb != null) {
                debugOnParBeepCallback = null
                cb()
            }
        }
    }

    @SuppressLint("MissingPermission")
    actual fun startDryFireMicListener(
        sensitivity: Float,
        onLevel: (Float) -> Unit,
        onAcousticSpike: (AcousticSpikeEvent) -> Unit,
        onError: (String) -> Unit
    ) {
        activeMicSensitivity = sensitivity.coerceIn(0f, 1f)
        activeMicOnLevel = onLevel
        activeMicOnSpike = onAcousticSpike
        activeMicOnError = onError
        if (micRunning.get()) {
            // Update sensitivity & callbacks live without restarting AudioRecord
            return
        }
        if (debugReplayMode) {
            if (!micRunning.getAndSet(true)) {
                synchronized(micProcessorLock) {
                    activeMicProcessor = DryFireAudioChunkProcessor(
                        sampleRate = 44100,
                        startedAtMs = System.currentTimeMillis() - 1000L,
                        onLevel = { lvl -> AndroidHostBridge.runOnMain { activeMicOnLevel?.invoke(lvl) } },
                        onSpike = { spike ->
                            if (micRunning.get()) {
                                AndroidHostBridge.runOnMain { activeMicOnSpike?.invoke(spike) }
                            }
                        }
                    )
                }
            }
            return
        }
        AndroidHostBridge.ensureMicrophonePermission(
            onGranted = {
                stopDryFireMicListener()
                activeMicOnLevel = onLevel
                activeMicOnSpike = onAcousticSpike
                activeMicOnError = onError
                micRunning.set(true)
                val t = Thread {
                    val sampleRate = 44100
                    val minBuf = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(1024)
                    // Prefer UNPROCESSED to bypass OS Automatic Gain Control so quiet safety/holster clicks
                    // are not boosted up to full trigger-break loudness.
                    val sources = listOf(
                        MediaRecorder.AudioSource.UNPROCESSED,
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        MediaRecorder.AudioSource.MIC
                    )
                    var record: AudioRecord? = null
                    for (src in sources) {
                        val candidate = runCatching {
                            AudioRecord(
                                src,
                                sampleRate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                minBuf * 2
                            )
                        }.getOrNull()
                        if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                            record = candidate
                            break
                        } else {
                            runCatching { candidate?.release() }
                        }
                    }

                    if (record == null) {
                        micRunning.set(false)
                        AndroidHostBridge.runOnMain {
                            activeMicOnError?.invoke("Could not initialize device microphone.")
                        }
                        return@Thread
                    }

                    val chunkSize = 512 // ~11.6 ms chunks at 44.1 kHz
                    val chunk = ShortArray(chunkSize)
                    val rawRing = if (debugCaptureCallback != null) ShortArray(22050) else null
                    var rawRingPos = 0L
                    val processor = DryFireAudioChunkProcessor(
                        sampleRate = sampleRate,
                        startedAtMs = System.currentTimeMillis(),
                        onLevel = { lvl ->
                            AndroidHostBridge.runOnMain {
                                activeMicOnLevel?.invoke(lvl)
                            }
                        },
                        onSpike = { spike ->
                            if (micRunning.get()) {
                                AndroidHostBridge.runOnMain {
                                    activeMicOnSpike?.invoke(spike)
                                }
                            }
                        },
                        onDebugSpike = { spike, passed ->
                            handleDebugSpike(spike, passed, rawRing, rawRingPos)
                        }
                    )
                    synchronized(micProcessorLock) {
                        activeMicProcessor = processor
                    }

                    try {
                        record.startRecording()
                        while (micRunning.get()) {
                            val read = record.read(chunk, 0, chunk.size)
                            if (read <= 0) continue
                            if (rawRing != null) {
                                for (i in 0 until read) {
                                    rawRing[((rawRingPos + i) % rawRing.size).toInt()] = chunk[i]
                                }
                                rawRingPos += read
                            }
                            val now = System.currentTimeMillis()
                            val blankUntil = toneBlankingUntilMs
                            synchronized(micProcessorLock) {
                                processor.processChunk(chunk, read, now, blankUntil)
                            }
                        }
                    } catch (err: Exception) {
                        if (micRunning.get()) {
                            AndroidHostBridge.runOnMain {
                                activeMicOnError?.invoke(err.localizedMessage ?: "Microphone listener error.")
                            }
                        }
                    } finally {
                        micRunning.set(false)
                        synchronized(micProcessorLock) {
                            if (activeMicProcessor === processor) activeMicProcessor = null
                        }
                        runCatching { record.stop() }
                        runCatching { record.release() }
                    }
                }
                micThread = t
                t.start()
            },
            onDenied = { msg ->
                AndroidHostBridge.runOnMain { activeMicOnError?.invoke(msg) }
            }
        )
    }

    actual fun stopDryFireMicListener() {
        micRunning.set(false)
        micThread = null
        synchronized(micProcessorLock) {
            activeMicProcessor = null
        }
    }

    actual fun setKeepScreenOn(enabled: Boolean) {
        AndroidHostBridge.runOnMain {
            val window = AndroidHostBridge.currentActivity()?.window ?: return@runOnMain
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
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
                "visitFee" to if (isHome) null else (map["visitFee"] as? Number)?.toDouble()?.takeIf { it in 0.0..10000.0 },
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

    actual fun getDeviceRegionCode(): String =
        java.util.Locale.getDefault().country.uppercase()

    actual fun getDeviceMeasurementSystem(): String {
        val locale = java.util.Locale.getDefault()
        // Explicit Android 13+/14+ Regional Preferences ("ms" Unicode extension: metric / ussystem / uksystem)
        val msExt = locale.getUnicodeLocaleType("ms")?.lowercase()
        when (msExt) {
            "metric" -> return "metric"
            "ussystem", "uksystem" -> return "imperial"
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val uLocale = android.icu.util.ULocale.forLocale(locale)
            return when (android.icu.util.LocaleData.getMeasurementSystem(uLocale)) {
                android.icu.util.LocaleData.MeasurementSystem.SI -> "metric"
                android.icu.util.LocaleData.MeasurementSystem.US,
                android.icu.util.LocaleData.MeasurementSystem.UK -> "imperial"
                else -> ""
            }
        }
        return ""
    }

    actual fun openExternalUrl(url: String) = AndroidHostBridge.openExternalUrl(url)

    // --- RevenueCat Subscriptions & RangeVault Pro Entitlements ---

    private var rcConfigured = false
    private var rcLastUserId: String? = null
    private var rcEntitlementCallback: ((EntitlementSnapshot) -> Unit)? = null
    private var rcCachedPackages: Map<String, Package> = emptyMap()

    private fun readRevenueCatApiKey(): String {
        val ctx = AndroidHostBridge.contextOrNull() ?: return ""
        val resId = ctx.resources.getIdentifier("revenuecat_api_key", "string", ctx.packageName)
        if (resId == 0) return ""
        return runCatching { ctx.getString(resId).trim() }.getOrDefault("")
    }

    private fun ensureRevenueCatConfigured(): Boolean {
        if (rcConfigured) return true
        val ctx = AndroidHostBridge.contextOrNull() ?: return false
        val apiKey = readRevenueCatApiKey()
        if (apiKey.isBlank()) return false
        return runCatching {
            if (!Purchases.isConfigured) {
                Purchases.configure(
                    PurchasesConfiguration.Builder(ctx.applicationContext, apiKey).build()
                )
            }
            Purchases.sharedInstance.updatedCustomerInfoListener = UpdatedCustomerInfoListener { info ->
                val snap = mapCustomerInfoToSnapshot(info)
                AndroidHostBridge.runOnMain { rcEntitlementCallback?.invoke(snap) }
            }
            rcConfigured = true
            true
        }.getOrDefault(false)
    }

    private fun mapCustomerInfoToSnapshot(info: CustomerInfo): EntitlementSnapshot {
        val ent = info.entitlements[REVENUECAT_PRO_ENTITLEMENT_ID]
        val active = ent?.isActive == true
        val productId = ent?.productIdentifier.orEmpty()
        val planLabel = when {
            !active -> null
            productId.contains("lifetime", ignoreCase = true) -> "Lifetime Pro"
            productId.contains("annual", ignoreCase = true) || productId.contains("year", ignoreCase = true) -> "Annual Pro"
            productId.contains("month", ignoreCase = true) -> "Monthly Pro"
            else -> "RangeVault Pro"
        }
        val expIso = ent?.expirationDate?.toInstant()?.toString()
        val mgmt = info.managementURL?.toString()
        return EntitlementSnapshot(
            isActive = active,
            activePlanLabel = planLabel,
            expirationIso = expIso,
            managementUrl = mgmt
        )
    }

    actual fun isBillingConfigured(): Boolean = readRevenueCatApiKey().isNotBlank()

    actual fun syncBillingUser(userId: String?, onEntitlementChanged: (EntitlementSnapshot) -> Unit) {
        rcEntitlementCallback = onEntitlementChanged
        val cleanUid = userId?.trim()?.takeIf { it.isNotEmpty() }
        // Always defer onto a subsequent main-looper tick so startup composition/splash never blocks
        // on RevenueCat configure() or IdentityManager/PurchasesOrchestrator locks.
        AndroidHostBridge.postToMain {
            val wasConfigured = rcConfigured
            if (!ensureRevenueCatConfigured()) {
                AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) }
                return@postToMain
            }
            if (cleanUid == null) {
                rcLastUserId = null
                if (!Purchases.sharedInstance.isAnonymous) {
                    val delayMs = if (wasConfigured) 0L else 500L
                    AndroidHostBridge.runOnMainDelayed(delayMs) {
                        if (rcLastUserId != null) return@runOnMainDelayed
                        if (!Purchases.sharedInstance.isAnonymous) {
                            Purchases.sharedInstance.logOutWith(
                                onError = { AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) } },
                                onSuccess = { info ->
                                    AndroidHostBridge.runOnMain { onEntitlementChanged(mapCustomerInfoToSnapshot(info)) }
                                }
                            )
                        } else {
                            AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) }
                        }
                    }
                } else {
                    AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) }
                }
                return@postToMain
            }
            if (rcLastUserId == cleanUid) return@postToMain
            rcLastUserId = cleanUid
            if (Purchases.sharedInstance.appUserID == cleanUid) {
                Purchases.sharedInstance.getCustomerInfoWith(
                    onError = { AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) } },
                    onSuccess = { info ->
                        AndroidHostBridge.runOnMain { onEntitlementChanged(mapCustomerInfoToSnapshot(info)) }
                    }
                )
            } else {
                Purchases.sharedInstance.logInWith(
                    appUserID = cleanUid,
                    onError = { AndroidHostBridge.runOnMain { onEntitlementChanged(EntitlementSnapshot()) } },
                    onSuccess = { info, _ ->
                        AndroidHostBridge.runOnMain { onEntitlementChanged(mapCustomerInfoToSnapshot(info)) }
                    }
                )
            }
        }
    }

    actual fun fetchPaywallPackages(
        onLoaded: (List<PaywallPackage>) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!ensureRevenueCatConfigured()) {
            AndroidHostBridge.runOnMain { onLoaded(emptyList()) }
            return
        }
        Purchases.sharedInstance.getOfferingsWith(
            onError = { err -> AndroidHostBridge.runOnMain { onError(err.message) } },
            onSuccess = { offerings ->
                val available = offerings.current?.availablePackages.orEmpty()
                val byId = linkedMapOf<String, Package>()
                val mapped = available.mapNotNull { pkg ->
                    val planType = when (pkg.packageType) {
                        PackageType.ANNUAL -> ProPlanType.ANNUAL
                        PackageType.MONTHLY -> ProPlanType.MONTHLY
                        PackageType.LIFETIME -> ProPlanType.LIFETIME
                        else -> when {
                            pkg.identifier.contains("annual", ignoreCase = true) -> ProPlanType.ANNUAL
                            pkg.identifier.contains("monthly", ignoreCase = true) -> ProPlanType.MONTHLY
                            pkg.identifier.contains("lifetime", ignoreCase = true) -> ProPlanType.LIFETIME
                            else -> null
                        }
                    } ?: return@mapNotNull null

                    val canonicalId = when (planType) {
                        ProPlanType.ANNUAL -> PRODUCT_ID_ANNUAL
                        ProPlanType.MONTHLY -> PRODUCT_ID_MONTHLY
                        ProPlanType.LIFETIME -> PRODUCT_ID_LIFETIME
                    }
                    byId[canonicalId] = pkg
                    byId[pkg.identifier] = pkg
                    val hasTrial = planType == ProPlanType.ANNUAL &&
                        (pkg.product.defaultOption?.freePhase != null)
                    PaywallPackage(
                        id = canonicalId,
                        planType = planType,
                        priceString = pkg.product.price.formatted,
                        billingPeriodLabel = when (planType) {
                            ProPlanType.ANNUAL -> "/ year"
                            ProPlanType.MONTHLY -> "/ month"
                            ProPlanType.LIFETIME -> "one-time"
                        },
                        hasFreeTrial = hasTrial,
                        trialLabel = if (hasTrial) "Free trial" else null,
                        badgeText = when (planType) {
                            ProPlanType.ANNUAL -> "BEST VALUE"
                            ProPlanType.LIFETIME -> "NO SUBSCRIPTION"
                            ProPlanType.MONTHLY -> null
                        }
                    )
                }.sortedBy {
                    when (it.planType) {
                        ProPlanType.ANNUAL -> 0
                        ProPlanType.MONTHLY -> 1
                        ProPlanType.LIFETIME -> 2
                    }
                }
                rcCachedPackages = byId
                AndroidHostBridge.runOnMain { onLoaded(mapped) }
            }
        )
    }

    actual fun purchasePackage(
        packageId: String,
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!ensureRevenueCatConfigured()) {
            AndroidHostBridge.runOnMain {
                onError("Google Play billing is not configured in this build yet.")
            }
            return
        }
        val activity = AndroidHostBridge.currentActivity() ?: run {
            AndroidHostBridge.runOnMain { onError("No active window for purchase.") }
            return
        }
        val pkg = rcCachedPackages[packageId] ?: run {
            AndroidHostBridge.runOnMain { onError("Selected plan is still loading. Please try again.") }
            return
        }
        val params = PurchaseParams.Builder(activity, pkg).build()
        Purchases.sharedInstance.purchaseWith(
            purchaseParams = params,
            onError = { err, userCancelled ->
                AndroidHostBridge.runOnMain {
                    if (userCancelled) onError("Purchase cancelled.")
                    else onError(err.message)
                }
            },
            onSuccess = { _, customerInfo ->
                AndroidHostBridge.runOnMain { onSuccess(mapCustomerInfoToSnapshot(customerInfo)) }
            }
        )
    }

    actual fun restorePurchases(
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!ensureRevenueCatConfigured()) {
            AndroidHostBridge.runOnMain { onSuccess(EntitlementSnapshot()) }
            return
        }
        Purchases.sharedInstance.restorePurchasesWith(
            onError = { err -> AndroidHostBridge.runOnMain { onError(err.message) } },
            onSuccess = { info -> AndroidHostBridge.runOnMain { onSuccess(mapCustomerInfoToSnapshot(info)) } }
        )
    }

    actual fun openManageSubscriptions() {
        AndroidHostBridge.openExternalUrl("https://play.google.com/store/account/subscriptions")
    }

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

    actual fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        var q: Query = db.collection("users").document(userId).collection("sessions")
            .orderBy("sessionDate", Query.Direction.DESCENDING)
        if (limit > 0) {
            q = q.limit(limit.toLong())
        }
        val reg = q.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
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

    actual fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        if (photoId.isBlank() || dataUrl.isBlank()) {
            onSuccess()
            return
        }
        val payload = hashMapOf<String, Any>(
            "sessionId" to sessionId,
            "dataUrl" to dataUrl,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val task = db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
            .set(payload)
        // Resolve optimistically when offline (Firestore persistent cache queues the write immediately)
        if (!isOnline()) {
            AndroidHostBridge.runOnMain { onSuccess() }
            return
        }
        task.addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { err -> AndroidHostBridge.runOnMain { onError(err.message ?: "Failed to save target photo.") } }
    }

    actual fun getPlatformName(): String = "android"

    actual fun getDeviceInfoSummary(): String {
        val manufacturer = android.os.Build.MANUFACTURER.orEmpty().trim()
        val model = android.os.Build.MODEL.orEmpty().trim()
        val name = if (model.startsWith(manufacturer, ignoreCase = true) || manufacturer.isBlank()) {
            model
        } else {
            "$manufacturer $model"
        }
        return "$name • Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})".take(160)
    }

    actual fun getAppVersionName(): String = runCatching {
        val ctx = AndroidHostBridge.contextOrNull() ?: return@runCatching ""
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    actual fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        val payload = runCatching { parseJsonObjectToMutableMap(reportJson) }
            .getOrElse { err ->
                onError(err.message ?: "Invalid report payload")
                return
            }
        payload["serverCreatedAt"] = FieldValue.serverTimestamp()
        val docId = reportId.ifBlank { generateUuid() }
        db.collection("dry_fire_reports").document(docId)
            .set(payload)
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { err ->
                AndroidHostBridge.runOnMain {
                    onError(err.message ?: "Failed to send click report.")
                }
            }
    }

    actual fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit) {
        val db = getDb() ?: run { onResult(false); return }
        if (userId.isBlank()) {
            onResult(false)
            return
        }
        db.collection("users").document(userId)
            .get()
            .addOnSuccessListener { snap ->
                val enabled = snap.getBoolean("dryFireModelBeta") == true
                AndroidHostBridge.runOnMain { onResult(enabled) }
            }
            .addOnFailureListener {
                AndroidHostBridge.runOnMain { onResult(false) }
            }
    }

    actual fun subscribeUserPreferences(
        userId: String,
        onUpdate: (shooterHandednessKey: String, measurementSystemKey: String) -> Unit
    ): () -> Unit {
        val db = getDb() ?: return {}
        if (userId.isBlank()) return {}
        val reg = db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .addSnapshotListener { snap, err ->
                if (err != null) return@addSnapshotListener
                val rawHand = snap?.getString("shooterHandedness")?.trim().orEmpty()
                val rawUnits = snap?.getString("measurementSystem")?.trim().orEmpty()
                AndroidHostBridge.runOnMain { onUpdate(rawHand, rawUnits) }
            }
        return { reg.remove() }
    }

    actual fun saveShooterHandednessPref(
        userId: String,
        handednessKey: String,
        updatedAt: String
    ) {
        val db = getDb() ?: return
        if (userId.isBlank()) return
        db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .set(
                mapOf(
                    "shooterHandedness" to handednessKey,
                    "updatedAt" to updatedAt
                ),
                SetOptions.merge()
            )
    }

    actual fun saveMeasurementSystemPref(
        userId: String,
        systemKey: String,
        updatedAt: String
    ) {
        val db = getDb() ?: return
        if (userId.isBlank()) return
        db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .set(
                mapOf(
                    "measurementSystem" to systemKey,
                    "updatedAt" to updatedAt
                ),
                SetOptions.merge()
            )
    }

    actual fun subscribePartnerPreference(
        userId: String,
        onUpdate: (partnerJson: String) -> Unit
    ): () -> Unit {
        val db = getDb() ?: return {}
        if (userId.isBlank()) return {}
        val reg = db.collection("users").document(userId)
            .collection("preferences").document("partner")
            .addSnapshotListener { snap, err ->
                if (err != null) return@addSnapshotListener
                val raw = snap?.getString("partnerJson")?.trim().orEmpty()
                AndroidHostBridge.runOnMain { onUpdate(raw) }
            }
        return { reg.remove() }
    }

    actual fun savePartnerPreference(
        userId: String,
        partnerJson: String,
        trialCode: String?,
        trialEndsAt: String?,
        updatedAt: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onSuccess(); return }
        if (userId.isBlank()) {
            onSuccess()
            return
        }
        val payload = mutableMapOf<String, Any?>(
            "partnerJson" to partnerJson,
            "updatedAt" to updatedAt
        )
        if (!trialCode.isNullOrBlank()) payload["partnerTrialCode"] = trialCode
        if (!trialEndsAt.isNullOrBlank()) payload["partnerTrialEndsAt"] = trialEndsAt
        db.collection("users").document(userId)
            .collection("preferences").document("partner")
            .set(payload, SetOptions.merge())
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { err ->
                AndroidHostBridge.runOnMain { onError(err.message ?: "Could not save partner preference.") }
            }
    }

    actual fun fetchPartnerShop(
        code: String,
        onResult: (shopJson: String?) -> Unit
    ) {
        val db = getDb() ?: run { onResult(null); return }
        if (code.isBlank()) {
            onResult(null)
            return
        }
        db.collection("partner_shops").document(code)
            .get()
            .addOnSuccessListener { snap ->
                val data = snap.data
                if (!snap.exists() || data == null || data["active"] == false) {
                    AndroidHostBridge.runOnMain { onResult(null) }
                    return@addOnSuccessListener
                }
                val encoded = runCatching {
                    val obj = org.json.JSONObject()
                    obj.put("code", (data["code"] as? String)?.ifBlank { code } ?: code)
                    obj.put("name", (data["name"] as? String).orEmpty())
                    obj.put("city", (data["city"] as? String).orEmpty())
                    obj.put("tagline", (data["tagline"] as? String).orEmpty())
                    (data["phone"] as? String)?.let { obj.put("phone", it) }
                    (data["address"] as? String)?.let { obj.put("address", it) }
                    (data["website"] as? String)?.let { obj.put("website", it) }
                    (data["mapsUrl"] as? String)?.let { obj.put("mapsUrl", it) }
                    obj.put("trialDays", (data["trialDays"] as? Number)?.toInt() ?: 90)
                    obj.put("active", (data["active"] as? Boolean) ?: true)
                    obj.toString()
                }.getOrNull()
                AndroidHostBridge.runOnMain { onResult(encoded) }
            }
            .addOnFailureListener {
                AndroidHostBridge.runOnMain { onResult(null) }
            }
    }

    actual fun recordPartnerRedemption(
        shopCode: String,
        redeemedDate: String,
        platform: String
    ) {
        val db = getDb() ?: return
        if (shopCode.isBlank() || redeemedDate.isBlank()) return
        val safePlatform = when (platform.lowercase()) {
            "ios" -> "ios"
            "web" -> "web"
            else -> "android"
        }
        db.collection("partner_redemptions")
            .add(
                mapOf(
                    "shopCode" to shopCode,
                    "redeemedDate" to redeemedDate,
                    "platform" to safePlatform
                )
            )
    }

    actual fun loadPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String?) -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onLoaded(null); return }
        if (photoId.isBlank()) {
            onLoaded(null)
            return
        }
        db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
            .get()
            .addOnSuccessListener { snap ->
                val dataUrl = snap.getString("dataUrl")?.takeIf { it.isNotBlank() }
                AndroidHostBridge.runOnMain { onLoaded(dataUrl) }
            }
            .addOnFailureListener { err ->
                AndroidHostBridge.runOnMain { onError(err.message ?: "Failed to load target photo.") }
            }
    }

    actual fun deletePhotoBlob(userId: String, photoId: String) {
        val db = getDb() ?: return
        if (photoId.isBlank()) return
        db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
            .delete()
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

    actual fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        val db = getDb() ?: return {}
        val reg = db.collection("users").document(userId).collection("ammo_buckets")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null || snap == null) {
                    AndroidHostBridge.runOnMain { onError("Failed to sync ammo inventory.") }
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
            val firearmType = (map["firearmType"] as? String)?.takeIf { it.isNotBlank() } ?: "PISTOL"
            val ref = db.collection("users").document(userId).collection("firearms").document(id)
            val batch = db.batch()

            if (isNew) {
                map["isDefault"] = isDefault
                map["isBorrowedOrRented"] = isBorrowedOrRented
                map["firearmType"] = firearmType
                map["createdAt"] = FieldValue.serverTimestamp()
                map["updatedAt"] = FieldValue.serverTimestamp()
                batch.set(ref, map)
            } else {
                val updatePayload = mutableMapOf<String, Any?>(
                    "name" to map["name"],
                    "manufacturer" to map["manufacturer"],
                    "model" to map["model"],
                    "caliber" to map["caliber"],
                    "firearmType" to firearmType,
                    "baselineRounds" to map["baselineRounds"],
                    "cleaningIntervalRounds" to map["cleaningIntervalRounds"],
                    "attachmentsConfig" to (map["attachmentsConfig"] ?: emptyMap<String, Any?>()),
                    "dryFireClickProfile" to map["dryFireClickProfile"],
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

            val deltas = parseRoundDeltas(roundDeltasJson)
            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            val sessionRef = userDoc.collection("sessions").document(id)
            if (isNew) {
                batch.set(sessionRef, sessionMap)
            } else {
                batch.set(sessionRef, sessionMap, SetOptions.merge())
            }

            for ((firearmId, deltaPair) in deltas) {
                val (lifetimeDelta, cleaningDelta) = deltaPair
                if (lifetimeDelta != 0L || cleaningDelta != 0L) {
                    val fRef = userDoc.collection("firearms").document(firearmId)
                    val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
                    if (lifetimeDelta != 0L) updates["lifetimeRounds"] = FieldValue.increment(lifetimeDelta)
                    if (cleaningDelta != 0L) updates["roundsSinceCleaning"] = FieldValue.increment(cleaningDelta)
                    batch.update(fRef, updates)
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
            val deltas = parseRoundDeltas(roundDeltasJson)
            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            batch.delete(userDoc.collection("sessions").document(sessionId))
            for ((firearmId, deltaPair) in deltas) {
                val (lifetimeDelta, cleaningDelta) = deltaPair
                if (lifetimeDelta != 0L || cleaningDelta != 0L) {
                    val fRef = userDoc.collection("firearms").document(firearmId)
                    val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
                    if (lifetimeDelta != 0L) updates["lifetimeRounds"] = FieldValue.increment(lifetimeDelta)
                    if (cleaningDelta != 0L) updates["roundsSinceCleaning"] = FieldValue.increment(cleaningDelta)
                    batch.update(fRef, updates)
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

    actual fun saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Boolean,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val logMap = parseJsonObjectToMutableMap(logJson)
            val id = logMap["id"] as? String ?: throw IllegalArgumentException("Missing maintenance id")
            val firearmId = logMap["firearmId"] as? String
            if (isNew || logMap["createdAt"] == null) {
                logMap["createdAt"] = FieldValue.serverTimestamp()
            }
            logMap["updatedAt"] = FieldValue.serverTimestamp()

            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            batch.set(userDoc.collection("maintenance_logs").document(id), logMap)
            if (updatedRoundsSinceCleaning >= 0 && !firearmId.isNullOrBlank()) {
                batch.update(
                    userDoc.collection("firearms").document(firearmId),
                    mapOf(
                        "roundsSinceCleaning" to updatedRoundsSinceCleaning.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to save maintenance.") } }
        }.onFailure {
            onError("Invalid maintenance payload.")
        }
    }

    actual fun deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val userDoc = db.collection("users").document(userId)
            val batch = db.batch()
            batch.delete(userDoc.collection("maintenance_logs").document(logId))
            if (updatedRoundsSinceCleaning >= 0 && firearmId.isNotBlank()) {
                batch.update(
                    userDoc.collection("firearms").document(firearmId),
                    mapOf(
                        "roundsSinceCleaning" to updatedRoundsSinceCleaning.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit()
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to delete maintenance.") } }
        }.onFailure {
            onError("Failed to delete maintenance.")
        }
    }

    actual fun saveAmmoBucket(
        userId: String,
        bucketJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        runCatching {
            val map = parseJsonObjectToMutableMap(bucketJson)
            val id = map["id"] as? String ?: throw IllegalArgumentException("Missing bucket id")
            if (isNew || map["createdAt"] == null) map["createdAt"] = FieldValue.serverTimestamp()
            map["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("users").document(userId).collection("ammo_buckets").document(id)
                .set(map)
                .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
                .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to save ammo bucket.") } }
        }.onFailure {
            onError("Invalid ammo bucket payload.")
        }
    }

    actual fun deleteAmmoBucket(
        userId: String,
        bucketId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val db = getDb() ?: run { onError("Firestore unavailable"); return }
        db.collection("users").document(userId).collection("ammo_buckets").document(bucketId)
            .delete()
            .addOnSuccessListener { AndroidHostBridge.runOnMain { onSuccess() } }
            .addOnFailureListener { AndroidHostBridge.runOnMain { onError("Failed to delete ammo bucket.") } }
    }

    @Suppress("UNCHECKED_CAST")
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

    private fun parseRoundDeltas(rawJson: String): Map<String, Pair<Long, Long>> {
        val obj = json.parseToJsonElement(rawJson.ifBlank { "{}" }).jsonObject
        return obj.entries.mapNotNull { (k, v) ->
            when (v) {
                is JsonPrimitive -> {
                    val num = v.longOrNull ?: return@mapNotNull null
                    k to (num to num)
                }
                is JsonObject -> {
                    val lifetime = (v["lifetime"] as? JsonPrimitive)?.longOrNull ?: 0L
                    val cleaning = (v["cleaning"] as? JsonPrimitive)?.longOrNull ?: 0L
                    k to (lifetime to cleaning)
                }
                else -> null
            }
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

    private const val PARSE_AMMO_AI_URL = "https://us-central1-range-vault.cloudfunctions.net/parseAmmoText"
    private const val REPORT_AMMO_AI_URL = "https://us-central1-range-vault.cloudfunctions.net/reportAmmoParse"

    actual fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (responseJson: String) -> Unit,
        onError: (statusCode: Int, message: String) -> Unit
    ) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            onError(401, "Sign in required for Smart AI parsing.")
            return
        }
        user.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token.orEmpty()
                if (idToken.isBlank()) {
                    onError(401, "Sign in required for Smart AI parsing.")
                    return@addOnSuccessListener
                }
                Thread {
                    var conn: java.net.HttpURLConnection? = null
                    try {
                        conn = (java.net.URL(PARSE_AMMO_AI_URL).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 10_000
                            readTimeout = 25_000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            setRequestProperty("Authorization", "Bearer $idToken")
                        }
                        conn.outputStream.use { os ->
                            os.write(requestJson.toByteArray(Charsets.UTF_8))
                        }
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        if (code in 200..299) {
                            onSuccess(body)
                        } else {
                            onError(code, body.ifBlank { "HTTP $code" })
                        }
                    } catch (err: Exception) {
                        onError(0, err.message ?: "Network error.")
                    } finally {
                        conn?.disconnect()
                    }
                }.start()
            }
            .addOnFailureListener { err ->
                onError(401, err.message ?: "Sign in required for Smart AI parsing.")
            }
    }

    actual fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit
    ) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            onError("Sign in required.")
            return
        }
        user.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token.orEmpty()
                Thread {
                    var conn: java.net.HttpURLConnection? = null
                    try {
                        conn = (java.net.URL(REPORT_AMMO_AI_URL).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 10_000
                            readTimeout = 15_000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            setRequestProperty("Authorization", "Bearer $idToken")
                        }
                        conn.outputStream.use { os ->
                            os.write(requestJson.toByteArray(Charsets.UTF_8))
                        }
                        val code = conn.responseCode
                        if (code in 200..299) onSuccess() else onError("HTTP $code")
                    } catch (err: Exception) {
                        onError(err.message ?: "Network error.")
                    } finally {
                        conn?.disconnect()
                    }
                }.start()
            }
            .addOnFailureListener { err ->
                onError(err.message ?: "Sign in required.")
            }
    }
}
