package com.rangevault.platform

import com.rangevault.domain.SplatterburstCv
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Swift-implemented native iOS host bridge for Firebase Auth/Google Sign-In, Firestore,
 * PHPickerViewController, CoreLocation 500-ft geofencing, UNUserNotificationCenter,
 * and UIDocumentPickerViewController CSV import/export.
 *
 * All callback parameters are plain Strings (or empty lambdas) so Kotlin/Native <-> Swift
 * Objective-C bridging requires zero KotlinInt/KotlinBoolean/KotlinDouble boxing.
 */
interface IosNativeHost {
    fun isFirebaseConfigured(): Boolean
    fun isOnline(): Boolean
    fun observeOnlineStatus(callback: (String) -> Unit)

    fun exportTextFile(filename: String, mimeType: String, content: String)
    fun pickCsvDocument(onLoaded: (String, String) -> Unit, onError: (String) -> Unit)
    fun pickTargetPhoto(onCapturedJson: (String) -> Unit, onError: (String) -> Unit)
    fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit)
    fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit)
    fun pasteClipboardPhoto(onCapturedJson: (String) -> Unit, onError: (String) -> Unit)

    fun initFirebase(onAuthJson: (String) -> Unit, onSyncMetaJson: (String) -> Unit)
    fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signInEmailPassword(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signUpEmailPassword(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun signOutSession(onComplete: () -> Unit)
    fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun prepareTimerAudio(micEnabled: Boolean)
    fun stopTimerAudio()
    fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit)
    fun startDryFireMicListener(
        sensitivity: Double,
        onLevelText: (String) -> Unit,
        onSpikeJson: (String) -> Unit,
        onError: (String) -> Unit
    )
    fun stopDryFireMicListener()
    fun updateKeepScreenOn(enabled: Boolean)

    fun subscribeFirearms(userId: String, onUpdateJson: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeRanges(userId: String, onUpdateJson: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeSessions(userId: String, limitCount: Int, onUpdateJson: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeMaintenanceLogs(userId: String, onUpdateJson: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun subscribeAmmoBuckets(userId: String, onUpdateJson: (String) -> Unit, onError: (String) -> Unit): () -> Unit
    fun saveAmmoBucket(userId: String, bucketJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteAmmoBucket(userId: String, bucketId: String, onSuccess: () -> Unit, onError: (String) -> Unit)

    fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
    fun fetchPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String) -> Unit,
        onError: (String) -> Unit
    )
    fun removePhotoBlob(userId: String, photoId: String)

    fun saveRange(userId: String, rangeJson: String, isNew: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun deleteRange(userId: String, rangeId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )

    fun searchAddress(query: String, onResultsJson: (String) -> Unit, onError: (String) -> Unit)
    fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResultsJson: (String) -> Unit,
        onError: (String) -> Unit
    )
    fun readLocalFlag(prefKey: String, defaultFlag: Boolean): Boolean
    fun writeLocalFlag(prefKey: String, flagValue: Boolean)
    fun readLocalText(prefKey: String, defaultText: String): String
    fun writeLocalText(prefKey: String, textValue: String)
    fun readDeviceLanguageCode(): String
    fun readDeviceRegionCode(): String
    fun readDeviceMeasurementSystem(): String
    fun openBrowserLink(targetUrl: String)

    // RevenueCat Subscriptions & RangeVault Pro Entitlements
    fun billingConfigured(): Boolean
    fun syncBillingAccount(userId: String, onEntitlementJson: (String) -> Unit)
    fun fetchPaywallPackages(onLoadedJson: (String) -> Unit, onError: (String) -> Unit)
    fun purchasePaywallPackage(packageId: String, onSuccessJson: (String) -> Unit, onError: (String) -> Unit)
    fun restoreBillingPurchases(onSuccessJson: (String) -> Unit, onError: (String) -> Unit)
    fun openSubscriptionSettings()
    fun fetchCurrentLocation(onLocationJson: (String) -> Unit, onError: (String) -> Unit)

    fun readGeofenceStatusJson(): String
    fun requestGeofencePermissions(onUpdatedJson: (String) -> Unit)
    fun syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSyncedJson: (String) -> Unit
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

    fun readDeviceInfoSummary(): String
    fun readAppVersionName(): String
    fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
    fun fetchDryFireModelBetaFlag(userId: String, onResult: (String) -> Unit)
    fun subscribeUserPreferences(userId: String, onUpdate: (String) -> Unit): () -> Unit
    fun saveShooterHandednessPref(userId: String, handednessKey: String, updatedAt: String)
    fun saveMeasurementSystemPref(userId: String, systemKey: String, updatedAt: String)
    fun subscribePartnerPreference(userId: String, onUpdate: (String) -> Unit): () -> Unit
    fun savePartnerPreference(
        userId: String,
        partnerJson: String,
        trialCode: String,
        trialEndsAt: String,
        updatedAt: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
    fun fetchPartnerShop(code: String, onResult: (String) -> Unit)
    fun recordPartnerRedemption(shopCode: String, redeemedDate: String, platform: String)
    fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (String) -> Unit,
        onError: (Int, String) -> Unit
    )
    fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    )
}

object IosHostRegistry {
    var current: IosNativeHost? = null
        private set

    fun attach(host: IosNativeHost) {
        current = host
    }
}

/**
 * Invoked by Swift after decoding an iOS photo to an oriented RGBA buffer (<= 480px long edge)
 * and generating JPEG preview + <= 42 KB Firestore thumbnail data URLs.
 * Runs the shared Kotlin [SplatterburstCv] detector and returns a serialized [CapturedPhotoResult].
 */
object IosTargetAnalyzerHelper {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @OptIn(ExperimentalEncodingApi::class)
    fun analyzeAndBuildPhotoJson(
        rgbaBase64: String,
        cvWidth: Int,
        cvHeight: Int,
        naturalWidth: Int,
        naturalHeight: Int,
        previewDataUrl: String,
        thumbnailDataUrl: String,
        byteSize: Int
    ): String {
        val rgba = runCatching { Base64.decode(rgbaBase64) }.getOrElse { ByteArray(0) }
        val cv = SplatterburstCv.analyzeRgbaBytes(
            rgba = rgba,
            width = cvWidth,
            height = cvHeight,
            naturalWidth = naturalWidth,
            naturalHeight = naturalHeight
        )
        val result = CapturedPhotoResult(
            photoId = PlatformBridge.generateUuid(),
            previewDataUrl = previewDataUrl,
            thumbnailDataUrl = thumbnailDataUrl.ifBlank { null },
            byteSize = byteSize,
            mimeType = "image/jpeg",
            calibration = cv.calibration,
            candidateShots = cv.candidateShots,
            autoCalibrated = cv.autoCalibrated,
            hasRaggedCluster = cv.hasRaggedCluster
        )
        return json.encodeToString(result)
    }
}
