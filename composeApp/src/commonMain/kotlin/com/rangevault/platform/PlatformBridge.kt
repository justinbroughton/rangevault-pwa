package com.rangevault.platform

import androidx.compose.ui.graphics.ImageBitmap
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.EntitlementSnapshot
import com.rangevault.domain.PaywallPackage
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetCalibration
import kotlinx.serialization.Serializable

@Serializable
data class CapturedPhotoResult(
    val photoId: String,
    val previewDataUrl: String,
    val thumbnailDataUrl: String? = null,
    val byteSize: Int,
    val mimeType: String,
    val calibration: TargetCalibration = TargetCalibration(),
    val candidateShots: List<ShotMarker> = emptyList(),
    val autoCalibrated: Boolean = false,
    val hasRaggedCluster: Boolean = false
)

@Serializable
data class PhotoUploadedEvent(
    val sessionId: String,
    val photoId: String,
    val storagePath: String,
    val downloadUrl: String
)

@Serializable
data class FirebaseAuthPayload(
    val uid: String,
    val displayName: String? = null,
    val email: String? = null
)

@Serializable
data class FirestoreSyncMeta(
    val fromCache: Boolean = false,
    val hasPendingWrites: Boolean = false
)

@Serializable
data class RangeSearchResult(
    val displayName: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val distanceMiles: Double? = null
)

@Serializable
data class GeofenceStatus(
    val supported: Boolean = false,
    val hasForegroundPermission: Boolean = false,
    val hasBackgroundPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val activeGeofenceCount: Int = 0
) {
    val isFullyReady: Boolean
        get() = supported && hasForegroundPermission && hasBackgroundPermission
}

/**
 * Platform bridge abstraction implemented in webMain (wasmJs + js) and stubbed in desktopTest.
 */
expect object PlatformBridge {
    fun todayIsoDate(): String
    fun nowIsoTimestamp(): String
    fun generateUuid(): String
    fun decodeDataUrlToImageBitmap(dataUrl: String): ImageBitmap?

    // Browser PWA & Storage APIs
    fun isFirebaseConfigured(): Boolean
    fun isOnline(): Boolean
    fun requestPersistentStorage(onResult: (Boolean) -> Unit)
    fun observeOnlineStatus(onChange: (Boolean) -> Unit)
    fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit)
    fun applyServiceWorkerUpdate()
    fun triggerTextDownload(filename: String, mimeType: String, content: String)
    fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit)

    // Native camera/gallery capture + client-side HTML5 Canvas WebP compression + IndexedDB queue
    fun captureAndQueuePhoto(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    )
    fun pickTargetPhotoFromGooglePhotos(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    )
    fun cancelGooglePhotosPicker()
    fun pasteTargetPhotoFromClipboard(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    )
    fun copyTextToClipboard(text: String)
    fun isAmmoBoxScanSupported(): Boolean
    fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit)
    fun isAmmoPdfImportSupported(): Boolean
    fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit)
    fun flushPendingPhotos(
        userId: String,
        onUploaded: (PhotoUploadedEvent) -> Unit,
        onPendingCountChanged: (Int) -> Unit
    )
    fun getPendingPhotoCount(onCount: (Int) -> Unit)
    fun deletePendingPhoto(photoId: String)

    // Firebase Auth
    fun initFirebase(
        onAuthChanged: (FirebaseAuthPayload?) -> Unit,
        onSyncMetaChanged: (FirestoreSyncMeta) -> Unit
    )
    fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit)
    fun isAppleSignInSupported(): Boolean
    fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signOut(onComplete: () -> Unit)
    fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit)

    // Dry-Fire Par Timer audio tone & local-only microphone trigger-click detection
    fun prepareTimerAudio(micEnabled: Boolean)
    fun stopTimerAudio()
    fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit = {})
    fun startDryFireMicListener(
        sensitivity: Float,
        onLevel: (Float) -> Unit,
        onAcousticSpike: (AcousticSpikeEvent) -> Unit,
        onError: (String) -> Unit
    )
    fun stopDryFireMicListener()
    fun setKeepScreenOn(enabled: Boolean)

    // Firebase Firestore real-time listeners & WriteBatch operations
    fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun saveAmmoBucket(userId: String, bucketJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteAmmoBucket(userId: String, bucketId: String, onSuccess: () -> Unit, onError: (String) -> Unit)

    // Lazy-loaded target photo blob subcollection (`users/{uid}/session_photos/{photoId}`)
    fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
    fun loadPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String?) -> Unit,
        onError: (String) -> Unit
    )
    fun deletePhotoBlob(userId: String, photoId: String)

    fun saveRange(
        userId: String,
        rangeJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun deleteRange(
        userId: String,
        rangeId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    // Address lookup, external Maps launcher, GPS & Android Geofencing
    fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    )

    fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    )

    fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean
    fun setLocalBoolPref(key: String, value: Boolean)
    fun getLocalStringPref(key: String, defaultValue: String): String
    fun setLocalStringPref(key: String, value: String)
    fun getDeviceLanguageCode(): String
    fun getDeviceRegionCode(): String
    fun getDeviceMeasurementSystem(): String

    fun openExternalUrl(url: String)

    // RevenueCat Subscriptions & RangeVault Pro Entitlements
    fun isBillingConfigured(): Boolean
    fun syncBillingUser(userId: String?, onEntitlementChanged: (EntitlementSnapshot) -> Unit)
    fun fetchPaywallPackages(onLoaded: (List<PaywallPackage>) -> Unit, onError: (String) -> Unit)
    fun purchasePackage(packageId: String, onSuccess: (EntitlementSnapshot) -> Unit, onError: (String) -> Unit)
    fun restorePurchases(onSuccess: (EntitlementSnapshot) -> Unit, onError: (String) -> Unit)
    fun openManageSubscriptions()

    fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    )

    fun getGeofenceStatus(): GeofenceStatus

    fun requestGeofencePermissions(onUpdated: (GeofenceStatus) -> Unit)

    fun syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSynced: (GeofenceStatus) -> Unit
    )

    fun consumePendingOpenSessionId(): String?
    fun observePendingOpenSession(onSessionId: (String) -> Unit)
    fun syncUnfilledVisitNotifications(unfilledJson: String)

    fun saveFirearm(
        userId: String,
        firearmJson: String,
        baselineDelta: Int,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Boolean,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun updateSessionPhotoUploaded(
        userId: String,
        sessionId: String,
        photoId: String,
        downloadUrl: String,
        onComplete: () -> Unit
    )

    // Dry-fire numeric click reports & owner-only beta detector flag
    fun getPlatformName(): String
    fun getDeviceInfoSummary(): String
    fun getAppVersionName(): String
    fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
    fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit)

    fun subscribeUserPreferences(
        userId: String,
        onUpdate: (shooterHandednessKey: String, measurementSystemKey: String) -> Unit
    ): () -> Unit

    fun saveShooterHandednessPref(
        userId: String,
        handednessKey: String,
        updatedAt: String
    )

    fun saveMeasurementSystemPref(
        userId: String,
        systemKey: String,
        updatedAt: String
    )

    fun subscribePartnerPreference(
        userId: String,
        onUpdate: (partnerJson: String) -> Unit
    ): () -> Unit

    fun savePartnerPreference(
        userId: String,
        partnerJson: String,
        trialCode: String?,
        trialEndsAt: String?,
        updatedAt: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun fetchPartnerShop(
        code: String,
        onResult: (shopJson: String?) -> Unit
    )

    fun recordPartnerRedemption(
        shopCode: String,
        redeemedDate: String,
        platform: String
    )

    fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (responseJson: String) -> Unit,
        onError: (statusCode: Int, message: String) -> Unit
    )

    fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit
    )
}
