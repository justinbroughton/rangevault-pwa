package com.rangevault.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.EntitlementSnapshot
import com.rangevault.domain.PaywallPackage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Image
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUUID
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.UIKit.UIPasteboard
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
private data class IosLatLngPayload(
    val lat: Double,
    val lng: Double
)

actual object PlatformBridge {
    private val json = Json { ignoreUnknownKeys = true }

    private fun host(): IosNativeHost? = IosHostRegistry.current

    actual fun todayIsoDate(): String {
        val formatter = NSDateFormatter().apply {
            dateFormat = "yyyy-MM-dd"
            locale = NSLocale("en_US_POSIX")
            timeZone = NSTimeZone.localTimeZone
        }
        return formatter.stringFromDate(NSDate())
    }

    actual fun nowIsoTimestamp(): String {
        val formatter = NSDateFormatter().apply {
            dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
            locale = NSLocale("en_US_POSIX")
            timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
        }
        return formatter.stringFromDate(NSDate())
    }

    actual fun generateUuid(): String = NSUUID().UUIDString().lowercase()

    @OptIn(ExperimentalEncodingApi::class)
    actual fun decodeDataUrlToImageBitmap(dataUrl: String): ImageBitmap? {
        return runCatching {
            val base64 = dataUrl.substringAfter("base64,", "")
            if (base64.isEmpty()) return null
            val bytes = Base64.decode(base64)
            Image.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull()
    }

    actual fun isFirebaseConfigured(): Boolean = host()?.isFirebaseConfigured() ?: false

    actual fun isOnline(): Boolean = host()?.isOnline() ?: true

    actual fun requestPersistentStorage(onResult: (Boolean) -> Unit) {
        onResult(true)
    }

    actual fun observeOnlineStatus(onChange: (Boolean) -> Unit) {
        host()?.observeOnlineStatus { raw ->
            onChange(raw.equals("true", ignoreCase = true))
        }
    }

    actual fun observeServiceWorkerUpdate(onUpdateAvailable: () -> Unit) {
        // Not applicable on native iOS
    }

    actual fun applyServiceWorkerUpdate() {
        // Not applicable on native iOS
    }

    actual fun triggerTextDownload(filename: String, mimeType: String, content: String) {
        host()?.exportTextFile(filename, mimeType, content)
    }

    actual fun pickCsvFile(onLoaded: (String, String) -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("iOS file picker is unavailable.")
            return
        }
        h.pickCsvDocument(onLoaded, onError)
    }

    actual fun captureAndQueuePhoto(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run {
            onError("iOS photo picker is unavailable.")
            return
        }
        h.pickTargetPhoto(
            onCapturedJson = { raw ->
                runCatching { json.decodeFromString<CapturedPhotoResult>(raw) }
                    .onSuccess(onCaptured)
                    .onFailure { onError("Could not parse analyzed target photo.") }
            },
            onError = onError
        )
    }

    actual fun pickTargetPhotoFromGooglePhotos(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        // On iOS, native PHPickerViewController accesses the iPhone photo library directly
        captureAndQueuePhoto(userId, sessionId, onCaptured, onError)
    }

    actual fun cancelGooglePhotosPicker() {
        // Handled natively by PHPickerViewController dismissal
    }

    actual fun pasteTargetPhotoFromClipboard(
        userId: String,
        sessionId: String,
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run {
            onError("iOS clipboard is unavailable.")
            return
        }
        h.pasteClipboardPhoto(
            onCapturedJson = { raw ->
                runCatching { json.decodeFromString<CapturedPhotoResult>(raw) }
                    .onSuccess(onCaptured)
                    .onFailure { onError("Could not parse clipboard target photo.") }
            },
            onError = onError
        )
    }

    actual fun copyTextToClipboard(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    actual fun isAmmoBoxScanSupported(): Boolean = host() != null

    actual fun scanAmmoBoxImage(onText: (String) -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("iOS Ammo Box scanner is unavailable.")
            return
        }
        h.scanAmmoBoxImage(onText = onText, onError = onError)
    }

    actual fun isAmmoPdfImportSupported(): Boolean = host() != null

    actual fun importAmmoPdf(onText: (String) -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("iOS PDF import is unavailable.")
            return
        }
        h.importAmmoPdf(onText = onText, onError = onError)
    }

    actual fun flushPendingPhotos(
        userId: String,
        onUploaded: (PhotoUploadedEvent) -> Unit,
        onPendingCountChanged: (Int) -> Unit
    ) {
        onPendingCountChanged(0)
    }

    actual fun getPendingPhotoCount(onCount: (Int) -> Unit) {
        onCount(0)
    }

    actual fun deletePendingPhoto(photoId: String) {
        // Spark/Firestore thumbnail sync mode: no pending Cloud Storage queue
    }

    actual fun initFirebase(
        onAuthChanged: (FirebaseAuthPayload?) -> Unit,
        onSyncMetaChanged: (FirestoreSyncMeta) -> Unit
    ) {
        val h = host() ?: run {
            onAuthChanged(null)
            return
        }
        h.initFirebase(
            onAuthJson = { raw ->
                val payload = if (raw.isBlank() || raw == "null") {
                    null
                } else {
                    runCatching { json.decodeFromString<FirebaseAuthPayload>(raw) }.getOrNull()
                }
                onAuthChanged(payload)
            },
            onSyncMetaJson = { raw ->
                runCatching { json.decodeFromString<FirestoreSyncMeta>(raw) }
                    .onSuccess(onSyncMetaChanged)
            }
        )
    }

    actual fun signInWithGoogle(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("iOS Google Sign-In host unavailable.")
            return
        }
        h.signInWithGoogle(onSuccess, onError)
    }

    actual fun isAppleSignInSupported(): Boolean = true

    actual fun signInWithApple(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("Sign in with Apple host unavailable.")
            return
        }
        h.signInWithApple(onSuccess, onError)
    }

    actual fun signInWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("Firebase is not configured.")
            return
        }
        h.signInEmailPassword(email, password, onSuccess, onError)
    }

    actual fun signUpWithEmail(email: String, password: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("Firebase is not configured.")
            return
        }
        h.signUpEmailPassword(email, password, onSuccess, onError)
    }

    actual fun sendEmailMagicLink(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        onError("Use Google Sign-In or Sign in with Apple on iOS.")
    }

    actual fun signOut(onComplete: () -> Unit) {
        val h = host() ?: run {
            onComplete()
            return
        }
        h.signOutSession(onComplete)
    }

    actual fun deleteUserAccount(userId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val h = host() ?: run {
            onError("iOS account deletion host unavailable.")
            return
        }
        h.deleteUserAccount(userId, onSuccess, onError)
    }

    actual fun prepareTimerAudio(micEnabled: Boolean) {
        host()?.prepareTimerAudio(micEnabled)
    }

    actual fun stopTimerAudio() {
        host()?.stopTimerAudio()
    }

    actual fun playTimerTone(frequencyHz: Int, durationMs: Int, onStarted: () -> Unit) {
        val h = host()
        if (h != null) {
            h.playTimerTone(frequencyHz, durationMs, onStarted)
        } else {
            onStarted()
        }
    }

    actual fun startDryFireMicListener(
        sensitivity: Float,
        onLevel: (Float) -> Unit,
        onAcousticSpike: (AcousticSpikeEvent) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run {
            onError("iOS microphone host unavailable.")
            return
        }
        h.startDryFireMicListener(
            sensitivity = sensitivity.toDouble(),
            onLevelText = { raw ->
                onLevel(raw.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f)
            },
            onSpikeJson = { rawJson ->
                runCatching { json.decodeFromString<AcousticSpikeEvent>(rawJson) }
                    .onSuccess(onAcousticSpike)
            },
            onError = onError
        )
    }

    actual fun stopDryFireMicListener() {
        host()?.stopDryFireMicListener()
    }

    actual fun setKeepScreenOn(enabled: Boolean) {
        host()?.updateKeepScreenOn(enabled)
    }

    actual fun subscribeFirearms(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        return host()?.subscribeFirearms(userId, onUpdate, onError) ?: {}
    }

    actual fun subscribeRanges(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        return host()?.subscribeRanges(userId, onUpdate, onError) ?: {}
    }

    actual fun subscribeSessions(userId: String, limit: Int, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        return host()?.subscribeSessions(userId, limit, onUpdate, onError) ?: {}
    }

    actual fun savePhotoBlob(
        userId: String,
        photoId: String,
        sessionId: String,
        dataUrl: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.savePhotoBlob(userId, photoId, sessionId, dataUrl, onSuccess, onError)
    }

    actual fun loadPhotoBlob(
        userId: String,
        photoId: String,
        onLoaded: (String?) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onLoaded(null); return }
        h.fetchPhotoBlob(userId, photoId, { raw -> onLoaded(raw.ifBlank { null }) }, onError)
    }

    actual fun deletePhotoBlob(userId: String, photoId: String) {
        host()?.removePhotoBlob(userId, photoId)
    }

    actual fun subscribeMaintenanceLogs(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        return host()?.subscribeMaintenanceLogs(userId, onUpdate, onError) ?: {}
    }

    actual fun subscribeAmmoBuckets(userId: String, onUpdate: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
        return host()?.subscribeAmmoBuckets(userId, onUpdate, onError) ?: {}
    }

    actual fun saveAmmoBucket(
        userId: String,
        bucketJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("iOS bridge unavailable"); return }
        h.saveAmmoBucket(userId, bucketJson, isNew, onSuccess, onError)
    }

    actual fun deleteAmmoBucket(
        userId: String,
        bucketId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("iOS bridge unavailable"); return }
        h.deleteAmmoBucket(userId, bucketId, onSuccess, onError)
    }

    actual fun saveRange(
        userId: String,
        rangeJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.saveRange(userId, rangeJson, isNew, onSuccess, onError)
    }

    actual fun deleteRange(
        userId: String,
        rangeId: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.deleteRange(userId, rangeId, onSuccess, onError)
    }

    actual fun renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.renameRangeSessionsBatch(userId, rangeId, newRangeName, sessionIdsJson, onSuccess, onError)
    }

    actual fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Address search unavailable."); return }
        h.searchAddress(
            query = query,
            onResultsJson = { raw ->
                val list = runCatching { json.decodeFromString<List<RangeSearchResult>>(raw) }
                    .getOrDefault(emptyList())
                onResults(list)
            },
            onError = onError
        )
    }

    actual fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Nearby range search unavailable."); return }
        h.findNearbyRanges(
            latitude = latitude,
            longitude = longitude,
            radiusMiles = radiusMiles,
            onResultsJson = { raw ->
                val list = runCatching { json.decodeFromString<List<RangeSearchResult>>(raw) }
                    .getOrDefault(emptyList())
                onResults(list)
            },
            onError = onError
        )
    }

    actual fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean =
        host()?.readLocalFlag(key, defaultValue) ?: defaultValue

    actual fun setLocalBoolPref(key: String, value: Boolean) {
        host()?.writeLocalFlag(key, value)
    }

    actual fun getLocalStringPref(key: String, defaultValue: String): String =
        host()?.readLocalText(key, defaultValue) ?: defaultValue

    actual fun setLocalStringPref(key: String, value: String) {
        host()?.writeLocalText(key, value)
    }

    actual fun getDeviceLanguageCode(): String =
        host()?.readDeviceLanguageCode() ?: "en"

    actual fun getDeviceRegionCode(): String =
        host()?.readDeviceRegionCode() ?: ""

    actual fun getDeviceMeasurementSystem(): String =
        host()?.readDeviceMeasurementSystem() ?: ""

    actual fun openExternalUrl(url: String) {
        host()?.openBrowserLink(url)
    }

    actual fun isBillingConfigured(): Boolean = host()?.billingConfigured() ?: false

    actual fun syncBillingUser(userId: String?, onEntitlementChanged: (EntitlementSnapshot) -> Unit) {
        val h = host() ?: run { onEntitlementChanged(EntitlementSnapshot()); return }
        h.syncBillingAccount(userId.orEmpty()) { raw ->
            val snap = runCatching { json.decodeFromString<EntitlementSnapshot>(raw) }
                .getOrDefault(EntitlementSnapshot())
            onEntitlementChanged(snap)
        }
    }

    actual fun fetchPaywallPackages(
        onLoaded: (List<PaywallPackage>) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Store billing unavailable."); return }
        h.fetchPaywallPackages(
            onLoadedJson = { raw ->
                val list = runCatching { json.decodeFromString<List<PaywallPackage>>(raw) }
                    .getOrDefault(emptyList())
                onLoaded(list)
            },
            onError = onError
        )
    }

    actual fun purchasePackage(
        packageId: String,
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Store billing unavailable."); return }
        h.purchasePaywallPackage(
            packageId = packageId,
            onSuccessJson = { raw ->
                val snap = runCatching { json.decodeFromString<EntitlementSnapshot>(raw) }
                    .getOrDefault(EntitlementSnapshot())
                onSuccess(snap)
            },
            onError = onError
        )
    }

    actual fun restorePurchases(
        onSuccess: (EntitlementSnapshot) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Store billing unavailable."); return }
        h.restoreBillingPurchases(
            onSuccessJson = { raw ->
                val snap = runCatching { json.decodeFromString<EntitlementSnapshot>(raw) }
                    .getOrDefault(EntitlementSnapshot())
                onSuccess(snap)
            },
            onError = onError
        )
    }

    actual fun openManageSubscriptions() {
        host()?.openSubscriptionSettings()
    }

    actual fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Location unavailable."); return }
        h.fetchCurrentLocation(
            onLocationJson = { raw ->
                val parsed = runCatching { json.decodeFromString<IosLatLngPayload>(raw) }.getOrNull()
                if (parsed != null) {
                    onLocation(parsed.lat, parsed.lng)
                } else {
                    onError("Could not parse GPS coordinates.")
                }
            },
            onError = onError
        )
    }

    actual fun getGeofenceStatus(): GeofenceStatus {
        val raw = host()?.readGeofenceStatusJson() ?: return GeofenceStatus(supported = true)
        return runCatching { json.decodeFromString<GeofenceStatus>(raw) }
            .getOrDefault(GeofenceStatus(supported = true))
    }

    actual fun requestGeofencePermissions(onUpdated: (GeofenceStatus) -> Unit) {
        val h = host() ?: run { onUpdated(GeofenceStatus(supported = true)); return }
        h.requestGeofencePermissions { raw ->
            val status = runCatching { json.decodeFromString<GeofenceStatus>(raw) }
                .getOrDefault(GeofenceStatus(supported = true))
            onUpdated(status)
        }
    }

    actual fun syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSynced: (GeofenceStatus) -> Unit
    ) {
        val h = host() ?: run { onSynced(GeofenceStatus(supported = true)); return }
        h.syncGeofences(userId, rangesJson, defaultFirearmId, defaultFirearmName) { raw ->
            val status = runCatching { json.decodeFromString<GeofenceStatus>(raw) }
                .getOrDefault(GeofenceStatus(supported = true))
            onSynced(status)
        }
    }

    actual fun consumePendingOpenSessionId(): String? = host()?.consumePendingOpenSessionId()

    actual fun observePendingOpenSession(onSessionId: (String) -> Unit) {
        host()?.observePendingOpenSession(onSessionId)
    }

    actual fun syncUnfilledVisitNotifications(unfilledJson: String) {
        host()?.syncUnfilledVisitNotifications(unfilledJson)
    }

    actual fun saveFirearm(
        userId: String,
        firearmJson: String,
        baselineDelta: Int,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.saveFirearm(userId, firearmJson, baselineDelta, isNew, onSuccess, onError)
    }

    actual fun setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.setDefaultFirearmBatch(userId, firearmId, previousDefaultIdsJson, onSuccess, onError)
    }

    actual fun saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.saveSessionBatch(userId, sessionJson, roundDeltasJson, isNew, onSuccess, onError)
    }

    actual fun deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.deleteSessionBatch(userId, sessionId, roundDeltasJson, photoStoragePathsJson, onSuccess, onError)
    }

    actual fun saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Boolean,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.saveMaintenanceBatch(userId, logJson, isNew, updatedRoundsSinceCleaning, onSuccess, onError)
    }

    actual fun deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.deleteMaintenanceBatch(userId, logId, firearmId, updatedRoundsSinceCleaning, onSuccess, onError)
    }

    actual fun commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.commitImportChunk(userId, firearmsJson, sessionsJson, roundIncrementsJson, onSuccess, onError)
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

    actual fun getPlatformName(): String = "ios"

    actual fun getDeviceInfoSummary(): String = host()?.readDeviceInfoSummary() ?: "iPhone"

    actual fun getAppVersionName(): String = host()?.readAppVersionName() ?: ""

    actual fun submitDryFireReport(
        reportId: String,
        reportJson: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val h = host() ?: run { onError("Firestore unavailable"); return }
        h.submitDryFireReport(reportId, reportJson, onSuccess, onError)
    }

    actual fun fetchDryFireModelBetaFlag(userId: String, onResult: (Boolean) -> Unit) {
        val h = host() ?: run { onResult(false); return }
        h.fetchDryFireModelBetaFlag(userId) { raw ->
            onResult(raw.equals("true", ignoreCase = true))
        }
    }

    actual fun subscribeUserPreferences(
        userId: String,
        onUpdate: (shooterHandednessKey: String, measurementSystemKey: String) -> Unit
    ): () -> Unit {
        val h = host() ?: return {}
        if (userId.isBlank()) return {}
        return h.subscribeUserPreferences(userId) { packed ->
            val parts = packed.split('|', limit = 2)
            onUpdate(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" })
        }
    }

    actual fun saveShooterHandednessPref(
        userId: String,
        handednessKey: String,
        updatedAt: String
    ) {
        val h = host() ?: return
        if (userId.isBlank()) return
        h.saveShooterHandednessPref(userId, handednessKey, updatedAt)
    }

    actual fun saveMeasurementSystemPref(
        userId: String,
        systemKey: String,
        updatedAt: String
    ) {
        val h = host() ?: return
        if (userId.isBlank()) return
        h.saveMeasurementSystemPref(userId, systemKey, updatedAt)
    }

    actual fun subscribePartnerPreference(
        userId: String,
        onUpdate: (partnerJson: String) -> Unit
    ): () -> Unit {
        val h = host() ?: return {}
        if (userId.isBlank()) return {}
        return h.subscribePartnerPreference(userId, onUpdate)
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
        val h = host() ?: run { onSuccess(); return }
        if (userId.isBlank()) {
            onSuccess()
            return
        }
        h.savePartnerPreference(
            userId,
            partnerJson,
            trialCode.orEmpty(),
            trialEndsAt.orEmpty(),
            updatedAt,
            onSuccess,
            onError
        )
    }

    actual fun fetchPartnerShop(
        code: String,
        onResult: (shopJson: String?) -> Unit
    ) {
        val h = host() ?: run { onResult(null); return }
        if (code.isBlank()) {
            onResult(null)
            return
        }
        h.fetchPartnerShop(code) { raw ->
            onResult(raw.takeIf { it.isNotBlank() })
        }
    }

    actual fun recordPartnerRedemption(
        shopCode: String,
        redeemedDate: String,
        platform: String
    ) {
        val h = host() ?: return
        if (shopCode.isBlank() || redeemedDate.isBlank()) return
        h.recordPartnerRedemption(shopCode, redeemedDate, platform)
    }

    actual fun callParseAmmoAi(
        requestJson: String,
        onSuccess: (responseJson: String) -> Unit,
        onError: (statusCode: Int, message: String) -> Unit
    ) {
        val h = host() ?: run { onError(500, "iOS bridge unavailable."); return }
        h.callParseAmmoAi(requestJson, onSuccess, onError)
    }

    actual fun callReportAmmoParse(
        requestJson: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit
    ) {
        val h = host() ?: run { onError("iOS bridge unavailable."); return }
        h.callReportAmmoParse(requestJson, onSuccess, onError)
    }
}
