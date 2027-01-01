package com.rangevault.platform

import androidx.compose.ui.graphics.ImageBitmap
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.EntitlementSnapshot
import com.rangevault.domain.PaywallPackage
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

actual object PlatformBridge {
    actual fun todayIsoDate(): String = LocalDate.now().toString()
    actual fun nowIsoTimestamp(): String = Instant.now().toString()
    actual fun generateUuid(): String = UUID.randomUUID().toString()
    actual fun decodeDataUrlToImageBitmap(dataUrl: String): ImageBitmap? = null

    actual fun isFirebaseConfigured(): Boolean = false
    actual fun isOnline(): Boolean = true
    actual fun requestPersistentStorage(onResult: (Boolean) -> Unit) = onResult(false)
    actual fun observeOnlineStatus(onChange: (Boolean) -> Unit) {}
    actual fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit) {}
    actual fun applyServiceWorkerUpdate() {}
    actual fun triggerTextDownload(filename: String, mimeType: String, content: String) {}
    actual fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit) {}

    actual fun captureAndQueuePhoto(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {}
    actual fun pickTargetPhotoFromGooglePhotos(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {}
    actual fun cancelGooglePhotosPicker() {}
    actual fun pasteTargetPhotoFromClipboard(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {}
    actual fun copyTextToClipboard(text: String) {}
    actual fun isAmmoBoxScanSupported(): Boolean = false
    actual fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit) {}
    actual fun isAmmoPdfImportSupported(): Boolean = false
    actual fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit) {}
    actual fun flushPendingPhotos(
        userId: String,
        onUploaded: (PhotoUploadedEvent) -> Unit,
        onPendingCountChanged: (Int) -> Unit
    ) {}
    actual fun getPendingPhotoCount(onCount: (Int) -> Unit) = onCount(0)
    actual fun deletePendingPhoto(photoId: String) {}

    actual fun initFirebase(
        onAuthChanged: (FirebaseAuthPayload?) -> Unit,
        onSyncMetaChanged: (FirestoreSyncMeta) -> Unit
    ) {}
    actual fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit) {}
    actual fun isAppleSignInSupported(): Boolean = false
    actual fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit) {}
    actual fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {}
    actual fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {}
    actual fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) {}
    actual fun signOut(onComplete: () -> Unit) = onComplete()
    actual fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit) = onSuccess()
    actual fun prepareTimerAudio(micEnabled: Boolean) {}
    actual fun stopTimerAudio() {}
    actual fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit) { onStarted() }
    actual fun startDryFireMicListener(
        sensitivity: Float,
        onLevel: (Float) -> Unit,
        onAcousticSpike: (AcousticSpikeEvent) -> Unit,
        onError: (String) -> Unit
    ) {}
    actual fun stopDryFireMicListener() {}
    actual fun setKeepScreenOn(enabled: Boolean) {}

    actual fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit = {}
    actual fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit = {}
    actual fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit = {}
    actual fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit = {}
    actual fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit = {}
    actual fun saveAmmoBucket(userId: String, bucketJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit) = onSuccess()
    actual fun deleteAmmoBucket(userId: String, bucketId: String, onSuccess: () -> Unit, onError: (String) -> Unit) = onSuccess()
    actual fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()
    actual fun loadPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String?) -> Unit,
        onError: (String) -> Unit
    ) = onLoaded(null)
    actual fun deletePhotoBlob(userId: String, photoId: String) {}

    actual fun saveRange(
        userId: String,
        rangeJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun deleteRange(
        userId: String,
        rangeId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    private val localBoolPrefs = mutableMapOf<String, Boolean>()
    private val localStringPrefs = mutableMapOf<String, String>()
    private val cloudShooterHandednessByUid = mutableMapOf<String, String>()
    private val cloudMeasurementSystemByUid = mutableMapOf<String, String>()
    private val prefListenersByUid = mutableMapOf<String, MutableList<(String, String) -> Unit>>()
    var testDeviceLanguageCode: String = "en"
    var testDeviceRegionCode: String = "US"
    var testDeviceMeasurementSystem: String = ""

    actual fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) = onResults(emptyList())

    actual fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) = onResults(emptyList())

    actual fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean =
        localBoolPrefs[key] ?: defaultValue

    actual fun setLocalBoolPref(key: String, value: Boolean) {
        localBoolPrefs[key] = value
    }

    actual fun getLocalStringPref(key: String, defaultValue: String): String =
        localStringPrefs[key] ?: defaultValue

    actual fun setLocalStringPref(key: String, value: String) {
        localStringPrefs[key] = value
    }

    actual fun getDeviceLanguageCode(): String = testDeviceLanguageCode
    actual fun getDeviceRegionCode(): String = testDeviceRegionCode
    actual fun getDeviceMeasurementSystem(): String = testDeviceMeasurementSystem

    actual fun openExternalUrl(url: String) {}

    actual fun isBillingConfigured(): Boolean = false
    actual fun syncBillingUser(userId: String?, onEntitlementChanged: (EntitlementSnapshot) -> Unit) =
        onEntitlementChanged(EntitlementSnapshot())
    actual fun fetchPaywallPackages(onLoaded: (List<PaywallPackage>) -> Unit, onError: (String) -> Unit) =
        onLoaded(emptyList())
    actual fun purchasePackage(packageId: String, onSuccess: (EntitlementSnapshot) -> Unit, onError: (String) -> Unit) =
        onError("Billing unavailable in test environment.")
    actual fun restorePurchases(onSuccess: (EntitlementSnapshot) -> Unit, onError: (String) -> Unit) =
        onSuccess(EntitlementSnapshot())
    actual fun openManageSubscriptions() {}

    actual fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) = onError("GPS unavailable in test JVM.")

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
    ) = onSuccess()

    actual fun setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Boolean,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()

    actual fun updateSessionPhotoUploaded(
        userId: String,
        sessionId: String,
        photoId: String,
        downloadUrl: String,
        onComplete: () -> Unit
    ) = onComplete()

    actual fun getPlatformName(): String = "desktopTest"
    actual fun getDeviceInfoSummary(): String = "DesktopTest JVM"
    actual fun getAppVersionName(): String = "test"
    actual fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = onSuccess()
    actual fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit) = onResult(false)

    actual fun subscribeUserPreferences(
        userId: String,
        onUpdate: (shooterHandednessKey: String, measurementSystemKey: String) -> Unit
    ): () -> Unit {
        val list = prefListenersByUid.getOrPut(userId) { mutableListOf() }
        list.add(onUpdate)
        onUpdate(
            cloudShooterHandednessByUid[userId].orEmpty(),
            cloudMeasurementSystemByUid[userId].orEmpty()
        )
        return { list.remove(onUpdate) }
    }

    actual fun saveShooterHandednessPref(
        userId: String,
        handednessKey: String,
        updatedAt: String
    ) {
        cloudShooterHandednessByUid[userId] = handednessKey
        val units = cloudMeasurementSystemByUid[userId].orEmpty()
        prefListenersByUid[userId]?.toList()?.forEach { it(handednessKey, units) }
    }

    actual fun saveMeasurementSystemPref(
        userId: String,
        systemKey: String,
        updatedAt: String
    ) {
        cloudMeasurementSystemByUid[userId] = systemKey
        val hand = cloudShooterHandednessByUid[userId].orEmpty()
        prefListenersByUid[userId]?.toList()?.forEach { it(hand, systemKey) }
    }

    private val partnerPrefJsonByUid = mutableMapOf<String, String>()
    private val partnerPrefListenersByUid = mutableMapOf<String, MutableList<(String) -> Unit>>()

    actual fun subscribePartnerPreference(
        userId: String,
        onUpdate: (partnerJson: String) -> Unit
    ): () -> Unit {
        val list = partnerPrefListenersByUid.getOrPut(userId) { mutableListOf() }
        list.add(onUpdate)
        onUpdate(partnerPrefJsonByUid[userId].orEmpty())
        return { list.remove(onUpdate) }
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
        partnerPrefJsonByUid[userId] = partnerJson
        partnerPrefListenersByUid[userId]?.toList()?.forEach { it(partnerJson) }
        onSuccess()
    }

    actual fun fetchPartnerShop(
        code: String,
        onResult: (shopJson: String?) -> Unit
    ) = onResult(null)

    actual fun recordPartnerRedemption(
        shopCode: String,
        redeemedDate: String,
        platform: String
    ) {}

    actual fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (responseJson: String) -> Unit,
        onError: (statusCode: Int, message: String) -> Unit
    ) = onError(501, "AI parse unavailable in desktop unit tests.")

    actual fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit
    ) = onSuccess()
}
