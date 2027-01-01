@file:OptIn(ExperimentalWasmJsInterop::class)

package com.rangevault.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.EntitlementSnapshot
import com.rangevault.domain.PaywallPackage
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Image
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsModule

@JsModule("rangevault-bridge")
private external object NativeRangeBridge {
    fun todayIsoDate(): String
    fun nowIsoTimestamp(): String
    fun generateUuid(): String
    fun isFirebaseConfigured(): Boolean
    fun isOnline(): Boolean
    fun requestPersistentStorage(onResult: (Boolean) -> Unit)
    fun observeOnlineStatus(onChange: (Boolean) -> Unit)
    fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit)
    fun applyServiceWorkerUpdate()
    fun triggerTextDownload(filename: String, mimeType: String, content: String)
    fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit)
    fun captureAndQueuePhoto(userId: String, sessionId: String, onCaptured: (String) -> Unit, onError: (String) -> Unit)
    fun pickTargetPhotoFromGooglePhotos(userId: String, sessionId: String, onCaptured: (String) -> Unit, onError: (String) -> Unit)
    fun cancelGooglePhotosPicker()
    fun pasteTargetPhotoFromClipboard(userId: String, sessionId: String, onCaptured: (String) -> Unit, onError: (String) -> Unit)
    fun copyTextToClipboard(text: String)
    fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit)
    fun flushPendingPhotos(userId: String, onUploaded: (String) -> Unit, onPendingCountChanged: (Int) -> Unit)
    fun getPendingPhotoCount(onCount: (Int) -> Unit)
    fun deletePendingPhoto(photoId: String)
    fun initFirebase(onAuthChanged: (String) -> Unit, onSyncMetaChanged: (String) -> Unit)
    fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signOut(onComplete: () -> Unit)
    fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun prepareTimerAudio(micEnabled: Boolean)
    fun stopTimerAudio()
    fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit)
    fun startDryFireMicListener(sensitivity: Double, onLevel: (Double) -> Unit, onSpikeJson: (String) -> Unit, onError: (String) -> Unit)
    fun stopDryFireMicListener()
    fun setKeepScreenOn(enabled: Boolean)
    fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun saveAmmoBucket(userId: String, bucketJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteAmmoBucket(userId: String, bucketId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun savePhotoBlob(userId: String, photoId: String, sessionId: String, dataUrl: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun loadPhotoBlob(userId: String, photoId: String, onLoaded: (String) -> Unit, onError: (String) -> Unit)
    fun deletePhotoBlob(userId: String, photoId: String)
    fun saveRange(userId: String, rangeJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteRange(userId: String, rangeId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun renameRangeSessionsBatch(userId: String, rangeId: String, newRangeName: String, sessionIdsJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun searchAddress(query: String, onResults: (String) -> Unit, onError: (String) -> Unit)
    fun findNearbyRanges(latitude: Double, longitude: Double, radiusMiles: Int, onResults: (String) -> Unit, onError: (String) -> Unit)
    fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean
    fun setLocalBoolPref(key: String, value: Boolean)
    fun getLocalStringPref(key: String, defaultValue: String): String
    fun setLocalStringPref(key: String, value: String)
    fun getDeviceLanguageCode(): String
    fun getDeviceRegionCode(): String
    fun getDeviceMeasurementSystem(): String
    fun openExternalUrl(url: String)
    fun getCurrentLocation(onLocation: (Double, Double) -> Unit, onError: (String) -> Unit)
    fun saveFirearm(userId: String, firearmJson: String, baselineDelta: Int, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun setDefaultFirearmBatch(userId: String, firearmId: String, previousDefaultIdsJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun saveSessionBatch(userId: String, sessionJson: String, roundDeltasJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteSessionBatch(userId: String, sessionId: String, roundDeltasJson: String, photoStoragePathsJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun saveMaintenanceBatch(userId: String, logJson: String, isNew: Boolean, updatedRoundsSinceCleaning: Int, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteMaintenanceBatch(userId: String, logId: String, firearmId: String, updatedRoundsSinceCleaning: Int, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun commitImportChunk(userId: String, firearmsJson: String, sessionsJson: String, roundIncrementsJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun updateSessionPhotoUploaded(userId: String, sessionId: String, photoId: String, downloadUrl: String, onComplete: () -> Unit)
    fun getDeviceInfoSummary(): String
    fun submitDryFireReport(reportId: String, reportJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit)
    fun subscribeUserPreferences(userId: String, onUpdate: (String) -> Unit): () -> Unit
    fun saveShooterHandednessPref(userId: String, handednessKey: String, updatedAt: String)
    fun saveMeasurementSystemPref(userId: String, systemKey: String, updatedAt: String)
    fun subscribePartnerPreference(userId: String, onUpdate: (String) -> Unit): () -> Unit
    fun savePartnerPreference(userId: String, partnerJson: String, trialCode: String, trialEndsAt: String, updatedAt: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun fetchPartnerShop(code: String, onResult: (String) -> Unit)
    fun recordPartnerRedemption(shopCode: String, redeemedDate: String, platform: String)
    fun callParseAmmoAi(requestJson: String, onSuccess: (String) -> Unit, onError: (Int, String) -> Unit)
    fun callReportAmmoParse(requestJson: String, onSuccess: () -> Unit, onError: (String) -> Unit)
}

actual object PlatformBridge {
    private val json = Json { ignoreUnknownKeys = true }

    actual fun todayIsoDate(): String = NativeRangeBridge.todayIsoDate()
    actual fun nowIsoTimestamp(): String = NativeRangeBridge.nowIsoTimestamp()
    actual fun generateUuid(): String = NativeRangeBridge.generateUuid()

    @OptIn(ExperimentalEncodingApi::class)
    actual fun decodeDataUrlToImageBitmap(dataUrl: String): ImageBitmap? {
        return runCatching {
            val base64 = dataUrl.substringAfter("base64,", "")
            if (base64.isEmpty()) return null
            val bytes = Base64.decode(base64)
            Image.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull()
    }
    actual fun isFirebaseConfigured(): Boolean = NativeRangeBridge.isFirebaseConfigured()
    actual fun isOnline(): Boolean = NativeRangeBridge.isOnline()
    actual fun requestPersistentStorage(onResult: (Boolean) -> Unit) = NativeRangeBridge.requestPersistentStorage(onResult)
    actual fun observeOnlineStatus(onChange: (Boolean) -> Unit) = NativeRangeBridge.observeOnlineStatus(onChange)
    actual fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit) = NativeRangeBridge.observeServiceWorkerUpdate(onUpdateAvailable)
    actual fun applyServiceWorkerUpdate() = NativeRangeBridge.applyServiceWorkerUpdate()
    actual fun triggerTextDownload(filename: String, mimeType: String, content: String) =
        NativeRangeBridge.triggerTextDownload(filename, mimeType, content)
    actual fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.pickCsvFile(onLoaded, onError)

    actual fun captureAndQueuePhoto(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        NativeRangeBridge.captureAndQueuePhoto(
            userId,
            sessionId,
            { raw ->
                runCatching { json.decodeFromString<CapturedPhotoResult>(raw) }
                    .onSuccess(onCaptured)
                    .onFailure { onError("Failed to parse captured photo metadata.") }
            },
            onError
        )
    }

    actual fun pickTargetPhotoFromGooglePhotos(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        NativeRangeBridge.pickTargetPhotoFromGooglePhotos(
            userId,
            sessionId,
            { raw ->
                runCatching { json.decodeFromString<CapturedPhotoResult>(raw) }
                    .onSuccess(onCaptured)
                    .onFailure { onError("Failed to parse Google Photos metadata.") }
            },
            onError
        )
    }

    actual fun cancelGooglePhotosPicker() = NativeRangeBridge.cancelGooglePhotosPicker()

    actual fun pasteTargetPhotoFromClipboard(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        NativeRangeBridge.pasteTargetPhotoFromClipboard(
            userId,
            sessionId,
            { raw ->
                runCatching { json.decodeFromString<CapturedPhotoResult>(raw) }
                    .onSuccess(onCaptured)
                    .onFailure { onError("Failed to parse clipboard photo metadata.") }
            },
            onError
        )
    }

    actual fun copyTextToClipboard(text: String) = NativeRangeBridge.copyTextToClipboard(text)

    actual fun isAmmoBoxScanSupported(): Boolean = false

    actual fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit) {
        onError("Box label scanning is available on Android and iOS. Use Paste Order on web.")
    }

    actual fun isAmmoPdfImportSupported(): Boolean = true

    actual fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.importAmmoPdf(onText, onError)

    actual fun flushPendingPhotos(
        userId: String,
        onUploaded: (PhotoUploadedEvent) -> Unit,
        onPendingCountChanged: (Int) -> Unit
    ) {
        NativeRangeBridge.flushPendingPhotos(
            userId,
            { raw ->
                runCatching { json.decodeFromString<PhotoUploadedEvent>(raw) }.onSuccess(onUploaded)
            },
            onPendingCountChanged
        )
    }

    actual fun getPendingPhotoCount(onCount: (Int) -> Unit) = NativeRangeBridge.getPendingPhotoCount(onCount)
    actual fun deletePendingPhoto(photoId: String) = NativeRangeBridge.deletePendingPhoto(photoId)

    actual fun initFirebase(
        onAuthChanged: (FirebaseAuthPayload?) -> Unit,
        onSyncMetaChanged: (FirestoreSyncMeta) -> Unit
    ) {
        NativeRangeBridge.initFirebase(
            { raw ->
                if (raw.isBlank()) onAuthChanged(null)
                else runCatching { json.decodeFromString<FirebaseAuthPayload>(raw) }
                    .onSuccess(onAuthChanged)
                    .onFailure { onAuthChanged(null) }
            },
            { raw ->
                runCatching { json.decodeFromString<FirestoreSyncMeta>(raw) }.onSuccess(onSyncMetaChanged)
            }
        )
    }

    actual fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.signInWithGoogle(onSuccess, onError)
    actual fun isAppleSignInSupported(): Boolean = false
    actual fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit) =
        onError("Sign in with Apple is only available on iOS.")
    actual fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.signInWithEmail(email, password, onSuccess, onError)
    actual fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.signUpWithEmail(email, password, onSuccess, onError)
    actual fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.sendEmailMagicLink(email, onSuccess, onError)
    actual fun signOut(onComplete: () -> Unit) = NativeRangeBridge.signOut(onComplete)
    actual fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.deleteUserAccount(userId, onSuccess, onError)
    actual fun prepareTimerAudio(micEnabled: Boolean) =
        NativeRangeBridge.prepareTimerAudio(micEnabled)
    actual fun stopTimerAudio() =
        NativeRangeBridge.stopTimerAudio()
    actual fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit) =
        NativeRangeBridge.playTimerTone(frequencyHz, durationMs, onStarted)
    actual fun startDryFireMicListener(
        sensitivity: Float,
        onLevel: (Float) -> Unit,
        onAcousticSpike: (AcousticSpikeEvent) -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.startDryFireMicListener(
        sensitivity.toDouble(),
        { lvl -> onLevel(lvl.toFloat()) },
        { rawJson ->
            runCatching { json.decodeFromString<AcousticSpikeEvent>(rawJson) }
                .onSuccess(onAcousticSpike)
        },
        onError
    )
    actual fun stopDryFireMicListener() = NativeRangeBridge.stopDryFireMicListener()
    actual fun setKeepScreenOn(enabled: Boolean) = NativeRangeBridge.setKeepScreenOn(enabled)

    actual fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit =
        NativeRangeBridge.subscribeFirearms(userId, onUpdate, onError)
    actual fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit =
        NativeRangeBridge.subscribeRanges(userId, onUpdate, onError)
    actual fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit =
        NativeRangeBridge.subscribeSessions(userId, limit, onUpdate, onError)
    actual fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit =
        NativeRangeBridge.subscribeMaintenanceLogs(userId, onUpdate, onError)

    actual fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit =
        NativeRangeBridge.subscribeAmmoBuckets(userId, onUpdate, onError)

    actual fun saveAmmoBucket(userId: String, bucketJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.saveAmmoBucket(userId, bucketJson, isNew, onSuccess, onError)

    actual fun deleteAmmoBucket(userId: String, bucketId: String, onSuccess: () -> Unit, onError: (String) -> Unit) =
        NativeRangeBridge.deleteAmmoBucket(userId, bucketId, onSuccess, onError)
    actual fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.savePhotoBlob(userId, photoId, sessionId, dataUrl, onSuccess, onError)
    actual fun loadPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String?) -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.loadPhotoBlob(userId, photoId, { raw -> onLoaded(raw.ifBlank { null }) }, onError)
    actual fun deletePhotoBlob(userId: String, photoId: String) =
        NativeRangeBridge.deletePhotoBlob(userId, photoId)

    actual fun saveRange(
        userId: String,
        rangeJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.saveRange(userId, rangeJson, isNew, onSuccess, onError)

    actual fun deleteRange(
        userId: String,
        rangeId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.deleteRange(userId, rangeId, onSuccess, onError)

    actual fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.renameRangeSessionsBatch(userId, rangeId, newRangeName, sessionIdsJson, onSuccess, onError)

    actual fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        NativeRangeBridge.searchAddress(
            query,
            { raw ->
                runCatching { json.decodeFromString<List<RangeSearchResult>>(raw) }
                    .onSuccess(onResults)
                    .onFailure { onError("Failed to parse address search results.") }
            },
            onError
        )
    }

    actual fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        NativeRangeBridge.findNearbyRanges(
            latitude,
            longitude,
            radiusMiles,
            { raw ->
                runCatching { json.decodeFromString<List<RangeSearchResult>>(raw) }
                    .onSuccess(onResults)
                    .onFailure { onError("Failed to parse nearby shooting ranges.") }
            },
            onError
        )
    }

    actual fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean =
        NativeRangeBridge.getLocalBoolPref(key, defaultValue)

    actual fun setLocalBoolPref(key: String, value: Boolean) =
        NativeRangeBridge.setLocalBoolPref(key, value)

    actual fun getLocalStringPref(key: String, defaultValue: String): String =
        NativeRangeBridge.getLocalStringPref(key, defaultValue)

    actual fun setLocalStringPref(key: String, value: String) =
        NativeRangeBridge.setLocalStringPref(key, value)

    actual fun getDeviceLanguageCode(): String =
        NativeRangeBridge.getDeviceLanguageCode()

    actual fun getDeviceRegionCode(): String =
        NativeRangeBridge.getDeviceRegionCode()

    actual fun getDeviceMeasurementSystem(): String =
        NativeRangeBridge.getDeviceMeasurementSystem()

    actual fun openExternalUrl(url: String) = NativeRangeBridge.openExternalUrl(url)

    actual fun isBillingConfigured(): Boolean = false

    actual fun syncBillingUser(userId: String?, onEntitlementChanged: (EntitlementSnapshot) -> Unit) =
        onEntitlementChanged(EntitlementSnapshot())

    actual fun fetchPaywallPackages(
        onLoaded: (List<PaywallPackage>) -> Unit,
        onError: (String) -> Unit
    ) = onLoaded(emptyList())

    actual fun purchasePackage(
        packageId: String,
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) = onError("Subscribe via the RangeVault iOS or Android app to unlock Pro across all devices.")

    actual fun restorePurchases(
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) = onSuccess(EntitlementSnapshot())

    actual fun openManageSubscriptions() {}

    actual fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.getCurrentLocation(onLocation, onError)

    actual fun getGeofenceStatus(): GeofenceStatus = GeofenceStatus(supported = false)

    actual fun requestGeofencePermissions(onUpdated: (GeofenceStatus) -> Unit) =
        onUpdated(GeofenceStatus(supported = false))

    actual fun syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSynced: (GeofenceStatus) -> Unit
    ) = onSynced(GeofenceStatus(supported = false))

    actual fun consumePendingOpenSessionId(): String? = null
    actual fun observePendingOpenSession(onSessionId: (String) -> Unit) {}
    actual fun syncUnfilledVisitNotifications(unfilledJson: String) {}

    actual fun saveFirearm(
        userId: String,
        firearmJson: String,
        baselineDelta: Int,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.saveFirearm(userId, firearmJson, baselineDelta, isNew, onSuccess, onError)

    actual fun setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.setDefaultFirearmBatch(userId, firearmId, previousDefaultIdsJson, onSuccess, onError)

    actual fun saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.saveSessionBatch(userId, sessionJson, roundDeltasJson, isNew, onSuccess, onError)

    actual fun deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.deleteSessionBatch(userId, sessionId, roundDeltasJson, photoStoragePathsJson, onSuccess, onError)

    actual fun saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Boolean,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.saveMaintenanceBatch(userId, logJson, isNew, updatedRoundsSinceCleaning, onSuccess, onError)

    actual fun deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.deleteMaintenanceBatch(userId, logId, firearmId, updatedRoundsSinceCleaning, onSuccess, onError)

    actual fun commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.commitImportChunk(userId, firearmsJson, sessionsJson, roundIncrementsJson, onSuccess, onError)

    actual fun updateSessionPhotoUploaded(
        userId: String,
        sessionId: String,
        photoId: String,
        downloadUrl: String,
        onComplete: () -> Unit
    ) = NativeRangeBridge.updateSessionPhotoUploaded(userId, sessionId, photoId, downloadUrl, onComplete)

    actual fun getPlatformName(): String = "web"
    actual fun getDeviceInfoSummary(): String = NativeRangeBridge.getDeviceInfoSummary()
    actual fun getAppVersionName(): String = ""
    actual fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.submitDryFireReport(reportId, reportJson, onSuccess, onError)
    actual fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit) =
        NativeRangeBridge.fetchDryFireModelBetaFlag(userId, onResult)

    actual fun subscribeUserPreferences(
        userId: String,
        onUpdate: (shooterHandednessKey: String, measurementSystemKey: String) -> Unit
    ): () -> Unit = NativeRangeBridge.subscribeUserPreferences(userId) { packed ->
        val parts = packed.split('|', limit = 2)
        onUpdate(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" })
    }

    actual fun saveShooterHandednessPref(
        userId: String,
        handednessKey: String,
        updatedAt: String
    ) = NativeRangeBridge.saveShooterHandednessPref(userId, handednessKey, updatedAt)

    actual fun saveMeasurementSystemPref(
        userId: String,
        systemKey: String,
        updatedAt: String
    ) = NativeRangeBridge.saveMeasurementSystemPref(userId, systemKey, updatedAt)

    actual fun subscribePartnerPreference(
        userId: String,
        onUpdate: (partnerJson: String) -> Unit
    ): () -> Unit = NativeRangeBridge.subscribePartnerPreference(userId, onUpdate)

    actual fun savePartnerPreference(
        userId: String,
        partnerJson: String,
        trialCode: String?,
        trialEndsAt: String?,
        updatedAt: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = NativeRangeBridge.savePartnerPreference(
        userId,
        partnerJson,
        trialCode.orEmpty(),
        trialEndsAt.orEmpty(),
        updatedAt,
        onSuccess,
        onError
    )

    actual fun fetchPartnerShop(
        code: String,
        onResult: (shopJson: String?) -> Unit
    ) = NativeRangeBridge.fetchPartnerShop(code) { raw ->
        onResult(raw.takeIf { it.isNotBlank() })
    }

    actual fun recordPartnerRedemption(
        shopCode: String,
        redeemedDate: String,
        platform: String
    ) = NativeRangeBridge.recordPartnerRedemption(shopCode, redeemedDate, platform)

    actual fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (responseJson: String) -> Unit,
        onError: (statusCode: Int, message: String) -> Unit
    ) = NativeRangeBridge.callParseAmmoAi(requestJson, onSuccess, onError)

    actual fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit
    ) = NativeRangeBridge.callReportAmmoParse(requestJson, onSuccess, onError)
}
