package com.rangevault.data

import com.rangevault.csv.WriteBatchChunk
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.DeveloperAccess
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.model.AmmoBucket
import com.rangevault.model.Firearm
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.RangeLocation
import com.rangevault.model.ServiceType
import com.rangevault.model.Session
import com.rangevault.model.SyncStatus
import com.rangevault.model.UserProfile
import com.rangevault.platform.PlatformBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Firebase / Firestore implementation backed by persistentLocalCache + persistentMultipleTabManager,
 * WriteBatch with atomic FieldValue.increment(), and IndexedDB WebP photo upload queue.
 */
class FirebaseRangeRepository : RangeRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _user = MutableStateFlow<UserProfile?>(null)
    override val user: StateFlow<UserProfile?> = _user.asStateFlow()

    private val _firearms = MutableStateFlow<List<Firearm>>(emptyList())
    override val firearms: StateFlow<List<Firearm>> = _firearms.asStateFlow()

    private val _ranges = MutableStateFlow<List<RangeLocation>>(emptyList())
    override val ranges: StateFlow<List<RangeLocation>> = _ranges.asStateFlow()

    private val _sessions = MutableStateFlow<List<Session>>(emptyList())
    override val sessions: StateFlow<List<Session>> = _sessions.asStateFlow()

    private val _maintenanceLogs = MutableStateFlow<List<MaintenanceLog>>(emptyList())
    override val maintenanceLogs: StateFlow<List<MaintenanceLog>> = _maintenanceLogs.asStateFlow()

    private val _ammoBuckets = MutableStateFlow<List<AmmoBucket>>(emptyList())
    override val ammoBuckets: StateFlow<List<AmmoBucket>> = _ammoBuckets.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncStatus(isOnline = PlatformBridge.isOnline(), isDemoMode = false))
    override val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _hasLoadedInitialData = MutableStateFlow(false)
    override val hasLoadedInitialData: StateFlow<Boolean> = _hasLoadedInitialData.asStateFlow()

    private val _hasMoreHistory = MutableStateFlow(false)
    override val hasMoreHistory: StateFlow<Boolean> = _hasMoreHistory.asStateFlow()

    private val _isLoadingFullHistory = MutableStateFlow(false)
    override val isLoadingFullHistory: StateFlow<Boolean> = _isLoadingFullHistory.asStateFlow()

    private var unsubFirearms: (() -> Unit)? = null
    private var unsubRanges: (() -> Unit)? = null
    private var unsubSessions: (() -> Unit)? = null
    private var unsubMaintenance: (() -> Unit)? = null
    private var unsubAmmoBuckets: (() -> Unit)? = null

    private var activeUid: String? = null
    private var currentSessionLimit: Int = INITIAL_SESSION_WINDOW
    private val migratedAmmoThresholdIds = mutableSetOf<String>()
    private val photoBlobCache = LinkedHashMap<String, String>()
    private val maxCachedPhotoBlobs = 60

    private var hasReceivedFirearmsSnapshot = false
    private var hasReceivedRangesSnapshot = false
    private var hasReceivedSessionsSnapshot = false
    private var rawRangesFromFirestore: List<RangeLocation> = emptyList()
    private var seededRangesForUid: String? = null

    override fun start() {
        PlatformBridge.observeOnlineStatus { online ->
            _syncStatus.update { it.copy(isOnline = online) }
            if (online) {
                flushOfflineQueue()
            }
        }

        PlatformBridge.initFirebase(
            onAuthChanged = { auth ->
                unsubscribeAll()
                if (auth == null) {
                    activeUid = null
                    currentSessionLimit = INITIAL_SESSION_WINDOW
                    photoBlobCache.clear()
                    _user.value = null
                    _firearms.value = emptyList()
                    _ranges.value = emptyList()
                    _sessions.value = emptyList()
                    _maintenanceLogs.value = emptyList()
                    _hasMoreHistory.value = false
                    _isLoadingFullHistory.value = false
                    hasReceivedFirearmsSnapshot = false
                    hasReceivedRangesSnapshot = false
                    hasReceivedSessionsSnapshot = false
                    _hasLoadedInitialData.value = false
                    rawRangesFromFirestore = emptyList()
                    seededRangesForUid = null
                } else {
                    activeUid = auth.uid
                    currentSessionLimit = INITIAL_SESSION_WINDOW
                    photoBlobCache.clear()
                    _hasMoreHistory.value = false
                    _isLoadingFullHistory.value = false
                    hasReceivedFirearmsSnapshot = false
                    hasReceivedRangesSnapshot = false
                    hasReceivedSessionsSnapshot = false
                    _hasLoadedInitialData.value = false
                    _user.value = UserProfile(
                        uid = auth.uid,
                        displayName = auth.displayName,
                        maskedEmail = RoundCountCalculator.maskEmail(auth.email),
                        isDemoMode = false,
                        isDeveloper = DeveloperAccess.isDeveloperEmail(auth.email),
                        dryFireModelBeta = false
                    )
                    subscribeUserCollections(auth.uid)
                    flushOfflineQueue()
                    val signedInUid = auth.uid
                    PlatformBridge.fetchDryFireModelBetaFlag(signedInUid) { betaEnabled ->
                        if (betaEnabled && activeUid == signedInUid) {
                            _user.update { it?.copy(dryFireModelBeta = true) }
                        }
                    }
                }
            },
            onSyncMetaChanged = { meta ->
                _syncStatus.update {
                    it.copy(
                        fromCache = meta.fromCache,
                        hasPendingWrites = meta.hasPendingWrites,
                        pendingSessionCount = if (meta.hasPendingWrites) maxOf(it.pendingSessionCount, 1) else 0
                    )
                }
            }
        )
    }

    private fun subscribeUserCollections(uid: String) {
        unsubFirearms = PlatformBridge.subscribeFirearms(
            userId = uid,
            onUpdate = { rawJson ->
                runCatching { json.decodeFromString<List<Firearm>>(rawJson) }
                    .onSuccess { list ->
                        hasReceivedFirearmsSnapshot = true
                        _firearms.value = list.sortedBy { it.name.lowercase() }
                        updateInitialLoadFlag()
                    }
            },
            onError = { /* handled gracefully without leaking sensitive stack traces */ }
        )

        unsubRanges = PlatformBridge.subscribeRanges(
            userId = uid,
            onUpdate = { rawJson ->
                runCatching { json.decodeFromString<List<RangeLocation>>(rawJson) }
                    .onSuccess { list ->
                        hasReceivedRangesSnapshot = true
                        rawRangesFromFirestore = list
                        val hasHome = list.any { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }
                        val combined = if (hasHome) list else list + RangeLocation.defaultHome()
                        _ranges.value = combined.sortedWith(
                            compareByDescending<RangeLocation> { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }
                                .thenBy { it.name.lowercase() }
                        )
                        maybeSeedRangesFromHistory(uid)
                        updateInitialLoadFlag()
                    }
            },
            onError = {}
        )

        subscribeSessionsWindow(uid, INITIAL_SESSION_WINDOW)

        unsubMaintenance = PlatformBridge.subscribeMaintenanceLogs(
            userId = uid,
            onUpdate = { rawJson ->
                runCatching { json.decodeFromString<List<MaintenanceLog>>(rawJson) }
                    .onSuccess { list -> _maintenanceLogs.value = list.sortedByDescending { it.serviceDate } }
            },
            onError = {}
        )

        unsubAmmoBuckets = PlatformBridge.subscribeAmmoBuckets(
            userId = uid,
            onUpdate = { rawJson ->
                runCatching { json.decodeFromString<List<AmmoBucket>>(rawJson) }
                    .onSuccess { list ->
                        val migrated = list.map { raw ->
                            val next = AmmoInventoryEngine.migrateLegacyThreshold(raw)
                            if (next != raw && next.id.isNotBlank() && migratedAmmoThresholdIds.add(next.id)) {
                                PlatformBridge.saveAmmoBucket(
                                    userId = uid,
                                    bucketJson = json.encodeToString(next),
                                    isNew = false,
                                    onSuccess = {},
                                    onError = {}
                                )
                            }
                            next
                        }
                        _ammoBuckets.value = migrated.sortedWith(
                            compareBy<AmmoBucket> { it.caliber.lowercase() }.thenBy { it.category.ordinal }
                        )
                    }
            },
            onError = {}
        )

        PlatformBridge.getPendingPhotoCount { count ->
            _syncStatus.update { it.copy(pendingPhotoCount = count) }
        }
    }

    private fun subscribeSessionsWindow(uid: String, limit: Int) {
        unsubSessions?.invoke()
        unsubSessions = null
        currentSessionLimit = limit
        unsubSessions = PlatformBridge.subscribeSessions(
            userId = uid,
            limit = limit,
            onUpdate = { rawJson ->
                runCatching { json.decodeFromString<List<Session>>(rawJson) }
                    .onSuccess { list ->
                        hasReceivedSessionsSnapshot = true
                        _sessions.value = list.sortedWith(
                            compareByDescending<Session> { it.sessionDate }
                                .thenByDescending { it.createdAt ?: it.updatedAt ?: "9999" }
                                .thenByDescending { it.id }
                        )
                        _hasMoreHistory.value = currentSessionLimit > 0 && list.size >= currentSessionLimit
                        _isLoadingFullHistory.value = false
                        maybeSeedRangesFromHistory(uid)
                        updateInitialLoadFlag()
                    }
                    .onFailure {
                        _isLoadingFullHistory.value = false
                    }
            },
            onError = {
                _isLoadingFullHistory.value = false
            }
        )
    }

    override fun loadFullSessionHistory() {
        val uid = activeUid ?: return
        if (currentSessionLimit <= 0) return
        _isLoadingFullHistory.value = true
        subscribeSessionsWindow(uid, limit = 0)
    }

    private fun cachePhotoBlob(photoId: String, dataUrl: String) {
        photoBlobCache.remove(photoId)
        while (photoBlobCache.size >= maxCachedPhotoBlobs) {
            val eldest = photoBlobCache.keys.firstOrNull() ?: break
            photoBlobCache.remove(eldest)
        }
        photoBlobCache[photoId] = dataUrl
    }

    override fun loadPhotoBlob(photoId: String, onLoaded: (String?) -> Unit) {
        photoBlobCache[photoId]?.let { cached ->
            onLoaded(cached)
            return
        }
        val uid = _user.value?.uid ?: run {
            onLoaded(null)
            return
        }
        PlatformBridge.loadPhotoBlob(
            userId = uid,
            photoId = photoId,
            onLoaded = { dataUrl ->
                if (!dataUrl.isNullOrBlank()) {
                    cachePhotoBlob(photoId, dataUrl)
                    onLoaded(dataUrl)
                } else {
                    onLoaded(null)
                }
            },
            onError = { onLoaded(null) }
        )
    }

    private fun updateInitialLoadFlag() {
        if (hasReceivedFirearmsSnapshot && hasReceivedRangesSnapshot && hasReceivedSessionsSnapshot) {
            _hasLoadedInitialData.value = true
        }
    }

    private fun maybeSeedRangesFromHistory(uid: String) {
        if (!hasReceivedRangesSnapshot || !hasReceivedSessionsSnapshot) return
        if (seededRangesForUid == uid) return
        // Only auto-seed when the user has not yet saved any non-Home ranges
        if (rawRangesFromFirestore.any { !it.isHome && it.id != RangeLocation.HOME_RANGE_ID }) {
            seededRangesForUid = uid
            return
        }
        val seeds = RangeLocationUtils.extractSeedRangesFromSessions(_sessions.value, rawRangesFromFirestore)
        seededRangesForUid = uid
        if (seeds.isEmpty()) return

        // Persist pinned Home + discovered historical ranges cleanly to Firestore
        if (rawRangesFromFirestore.none { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }) {
            val home = RangeLocation.defaultHome()
            PlatformBridge.saveRange(uid, json.encodeToString(home), true, {}, {})
        }
        seeds.forEach { seed ->
            PlatformBridge.saveRange(uid, json.encodeToString(seed), true, {}, {})
        }
    }

    private fun unsubscribeAll() {
        unsubFirearms?.invoke(); unsubFirearms = null
        unsubRanges?.invoke(); unsubRanges = null
        unsubSessions?.invoke(); unsubSessions = null
        unsubMaintenance?.invoke(); unsubMaintenance = null
        unsubAmmoBuckets?.invoke(); unsubAmmoBuckets = null
        migratedAmmoThresholdIds.clear()
    }

    override fun stop() {
        unsubscribeAll()
    }

    override suspend fun saveFirearm(firearm: Firearm): Result<Firearm> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val existing = _firearms.value.find { it.id == firearm.id && firearm.id.isNotBlank() }
        val isNew = existing == null
        val id = if (existing == null) {
            firearm.id.ifBlank {
                val base = RoundCountCalculator.slugify(firearm.name)
                if (_firearms.value.any { it.id == base }) "$base-${PlatformBridge.generateUuid().take(6)}" else base
            }
        } else existing.id

        val baselineDelta = if (existing == null) 0 else RoundCountCalculator.calculateBaselineDelta(existing.baselineRounds, firearm.baselineRounds)
        val resolvedDefault = firearm.isDefault && firearm.isActive
        val payload = firearm.copy(
            id = id,
            name = firearm.name.trim(),
            baselineRounds = firearm.baselineRounds.coerceAtLeast(0),
            lifetimeRounds = if (existing == null) firearm.baselineRounds.coerceAtLeast(0) else existing.lifetimeRounds,
            cleaningIntervalRounds = firearm.cleaningIntervalRounds.coerceAtLeast(1),
            isDefault = resolvedDefault
        )

        val saveRes = suspendCoroutine<Result<Firearm>> { cont ->
            PlatformBridge.saveFirearm(
                userId = uid,
                firearmJson = json.encodeToString(payload),
                baselineDelta = baselineDelta,
                isNew = isNew,
                onSuccess = { cont.resume(Result.success(payload)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }

        if (saveRes.isSuccess && resolvedDefault) {
            val otherDefaultIds = _firearms.value
                .filter { it.isDefault && it.id != payload.id }
                .map { it.id }
            if (otherDefaultIds.isNotEmpty()) {
                setDefaultFirearm(payload.id)
            }
        }
        return saveRes
    }

    override suspend fun setDefaultFirearm(firearmId: String): Result<Unit> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val target = _firearms.value.find { it.id == firearmId }
        if (target != null && !target.isActive) {
            return Result.failure(IllegalStateException("Retired firearms cannot be set as default."))
        }
        val previousDefaultIds = _firearms.value
            .filter { it.isDefault && it.id != firearmId }
            .map { it.id }
        return suspendCoroutine { cont ->
            PlatformBridge.setDefaultFirearmBatch(
                userId = uid,
                firearmId = firearmId,
                previousDefaultIdsJson = json.encodeToString(previousDefaultIds),
                onSuccess = { cont.resume(Result.success(Unit)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun saveRange(range: RangeLocation): Result<RangeLocation> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val isHome = range.isHome || range.id == RangeLocation.HOME_RANGE_ID
        val existing = rawRangesFromFirestore.find { it.id == range.id && range.id.isNotBlank() }
        val isNew = existing == null
        val id = when {
            isHome -> RangeLocation.HOME_RANGE_ID
            existing != null -> existing.id
            range.id.isNotBlank() -> range.id
            else -> {
                val base = RoundCountCalculator.slugify(range.name)
                if (base == RangeLocation.HOME_RANGE_ID || _ranges.value.any { it.id == base }) {
                    "$base-${PlatformBridge.generateUuid().take(6)}"
                } else base
            }
        }
        val cleanName = if (isHome) RangeLocation.HOME_RANGE_NAME else range.name.trim()
        val cleanAddress = range.address?.trim()?.takeIf { it.isNotEmpty() }
        val mapsUrl = range.mapsUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (!isHome) RangeLocationUtils.buildGoogleMapsUrl(cleanName, cleanAddress, range.latitude, range.longitude) else null

        val payload = range.copy(
            id = id,
            name = cleanName,
            address = cleanAddress,
            radiusFeet = range.radiusFeet.coerceIn(100, 5000),
            mapsUrl = mapsUrl,
            isHome = isHome,
            autoTrackEnabled = if (isHome) false else range.autoTrackEnabled,
            notes = range.notes?.trim()?.takeIf { it.isNotEmpty() }
        )
        val saveResult = suspendCoroutine<Result<RangeLocation>> { cont ->
            PlatformBridge.saveRange(
                userId = uid,
                rangeJson = json.encodeToString(payload),
                isNew = isNew,
                onSuccess = { cont.resume(Result.success(payload)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
        if (saveResult.isSuccess && !payload.isHome) {
            val matchingSessionIds = _sessions.value
                .filter { s ->
                    RangeLocationUtils.sessionMatchesRange(s, payload, previousName = existing?.name) &&
                        (s.rangeId != payload.id || s.location != payload.name)
                }
                .map { it.id }
            if (matchingSessionIds.isNotEmpty()) {
                suspendCoroutine<Unit> { cont ->
                    PlatformBridge.renameRangeSessionsBatch(
                        userId = uid,
                        rangeId = payload.id,
                        newRangeName = payload.name,
                        sessionIdsJson = json.encodeToString(matchingSessionIds),
                        onSuccess = { cont.resume(Unit) },
                        onError = { cont.resume(Unit) }
                    )
                }
            }
        }
        return saveResult
    }

    override suspend fun deleteRange(rangeId: String): Result<Unit> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        if (rangeId == RangeLocation.HOME_RANGE_ID) {
            return Result.failure(IllegalStateException("The Home location cannot be deleted."))
        }
        return suspendCoroutine { cont ->
            PlatformBridge.deleteRange(
                userId = uid,
                rangeId = rangeId,
                onSuccess = { cont.resume(Result.success(Unit)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun finishActiveVisit(sessionId: String): Result<Session> {
        val existing = _sessions.value.find { it.id == sessionId }
            ?: return Result.failure(IllegalArgumentException("Active session not found."))
        val now = PlatformBridge.nowIsoTimestamp()
        val elapsed = RangeLocationUtils.computeElapsedMinutes(existing.startedAt, now)
        val finished = existing.copy(
            endedAt = now,
            durationMinutes = elapsed,
            isActiveVisit = false
        )
        return saveSession(finished)
    }

    override suspend fun saveSession(session: Session): Result<Session> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val normalized = RoundCountCalculator.normalizeSession(session)
        val existing = _sessions.value.find { it.id == normalized.id && normalized.id.isNotBlank() }
        val isNew = existing == null
        val finalSessionId = normalized.id.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        val strippedPhotos = normalized.photos.map { photo ->
            val inlineBlob = photo.thumbnailDataUrl?.takeIf { it.isNotBlank() }
                ?: photo.localPreviewUrl?.takeIf { it.isNotBlank() }
            if (inlineBlob != null) {
                val savedBlob = suspendCoroutine<Boolean> { cont ->
                    PlatformBridge.savePhotoBlob(
                        userId = uid,
                        photoId = photo.photoId,
                        sessionId = finalSessionId,
                        dataUrl = inlineBlob,
                        onSuccess = { cont.resume(true) },
                        onError = { cont.resume(false) }
                    )
                }
                if (savedBlob) {
                    cachePhotoBlob(photo.photoId, inlineBlob)
                    photo.copy(
                        thumbnailDataUrl = null,
                        localPreviewUrl = null,
                        hasPhotoBlob = true
                    )
                } else {
                    // Fail-safe fallback: keep inline thumbnail if subcollection write failed
                    photo
                }
            } else {
                photo
            }
        }
        val finalSession = normalized.copy(
            id = finalSessionId,
            photos = strippedPhotos
        )
        val deltas = RoundCountCalculator.calculateSessionRoundDeltas(existing, finalSession)
        val projectedSessions = _sessions.value.filterNot { it.id == finalSession.id } + finalSession
        val clampedDeltasJson = buildClampedRoundDeltasJson(deltas, projectedSessions)

        // Clean up any removed photo blobs when editing an existing session
        val keptPhotoIds = finalSession.photos.map { it.photoId }.toSet()
        existing?.photos.orEmpty().forEach { oldPhoto ->
            if (oldPhoto.photoId !in keptPhotoIds) {
                photoBlobCache.remove(oldPhoto.photoId)
                PlatformBridge.deletePhotoBlob(uid, oldPhoto.photoId)
            }
        }

        val bucketDeltas = AmmoInventoryEngine.calculateSessionBucketDeltas(existing, finalSession)

        return suspendCoroutine { cont ->
            PlatformBridge.saveSessionBatch(
                userId = uid,
                sessionJson = json.encodeToString(finalSession),
                roundDeltasJson = clampedDeltasJson,
                isNew = isNew,
                onSuccess = {
                    applyAmmoBucketDeltas(uid, bucketDeltas)
                    if (PlatformBridge.isOnline()) flushOfflineQueue()
                    cont.resume(Result.success(finalSession))
                },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun deleteSession(sessionId: String): Result<Unit> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val existing = _sessions.value.find { it.id == sessionId } ?: return Result.success(Unit)
        val deltas = RoundCountCalculator.calculateSessionRoundDeltas(existing, null)
        val projectedSessions = _sessions.value.filterNot { it.id == sessionId }
        val clampedDeltasJson = buildClampedRoundDeltasJson(deltas, projectedSessions)
        val storagePaths = existing.photos.map { it.storagePath }.filter { it.isNotBlank() }
        existing.photos.forEach { photo ->
            photoBlobCache.remove(photo.photoId)
            PlatformBridge.deletePendingPhoto(photo.photoId)
            PlatformBridge.deletePhotoBlob(uid, photo.photoId)
        }

        val bucketDeltas = AmmoInventoryEngine.calculateSessionBucketDeltas(existing, null)

        return suspendCoroutine { cont ->
            PlatformBridge.deleteSessionBatch(
                userId = uid,
                sessionId = sessionId,
                roundDeltasJson = clampedDeltasJson,
                photoStoragePathsJson = json.encodeToString(storagePaths),
                onSuccess = {
                    applyAmmoBucketDeltas(uid, bucketDeltas)
                    cont.resume(Result.success(Unit))
                },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    /**
     * Clamps negative lifetime round deltas against `lifetimeRounds` and computes exact
     * date-aware `cleaning` deltas using [RoundCountCalculator.calculateRoundsSinceCleaning]
     * so sessions logged on or before the latest Cleaning date never increment `roundsSinceCleaning`.
     */
    private fun buildClampedRoundDeltasJson(
        rawDeltas: Map<String, Int>,
        projectedSessions: List<Session>
    ): String {
        val firearmsById = _firearms.value.associateBy { it.id }
        val logs = _maintenanceLogs.value
        val payload = buildMap<String, Map<String, Int>> {
            for ((firearmId, delta) in rawDeltas) {
                val gun = firearmsById[firearmId]
                val lifetimeDelta = if (delta == 0) {
                    0
                } else if (gun != null && gun.lifetimeRounds + delta < 0) {
                    -gun.lifetimeRounds
                } else {
                    delta
                }
                val cleaningDelta = if (gun != null) {
                    val targetSinceClean = RoundCountCalculator.calculateRoundsSinceCleaning(
                        firearm = gun,
                        sessions = projectedSessions,
                        maintenanceLogs = logs,
                        hasMoreHistory = _hasMoreHistory.value
                    )
                    (targetSinceClean - gun.roundsSinceCleaning).let { raw ->
                        if (gun.roundsSinceCleaning + raw < 0) -gun.roundsSinceCleaning else raw
                    }
                } else {
                    delta
                }
                if (lifetimeDelta != 0 || cleaningDelta != 0) {
                    put(firearmId, mapOf("lifetime" to lifetimeDelta, "cleaning" to cleaningDelta))
                }
            }
        }
        return json.encodeToString(payload)
    }

    override suspend fun saveMaintenance(log: MaintenanceLog): Result<MaintenanceLog> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val existing = _maintenanceLogs.value.find { it.id == log.id && log.id.isNotBlank() }
        val isNew = existing == null
        val firearm = _firearms.value.find { it.id == log.firearmId }
        val normalizedDate = log.serviceDate.trim().ifEmpty { PlatformBridge.todayIsoDate() }
        val roundAtService = firearm?.let {
            RoundCountCalculator.calculateRoundCountAtService(it, normalizedDate, _sessions.value)
        } ?: log.roundCountAtService
        val finalLog = log.copy(
            id = existing?.id ?: log.id.ifBlank { "maint-${PlatformBridge.generateUuid().take(10)}" },
            firearmNameSnapshot = log.firearmNameSnapshot.ifBlank { firearm?.name ?: "Unknown Firearm" },
            serviceDate = normalizedDate,
            roundCountAtService = roundAtService,
            createdAt = existing?.createdAt
        )
        val projectedLogs = _maintenanceLogs.value.filterNot { it.id == finalLog.id } + finalLog
        val updatedRoundsSinceCleaning = firearm?.let {
            RoundCountCalculator.calculateRoundsSinceCleaning(
                firearm = it,
                sessions = _sessions.value,
                maintenanceLogs = projectedLogs,
                hasMoreHistory = _hasMoreHistory.value
            )
        } ?: -1

        return suspendCoroutine { cont ->
            PlatformBridge.saveMaintenanceBatch(
                userId = uid,
                logJson = json.encodeToString(finalLog),
                isNew = isNew,
                updatedRoundsSinceCleaning = updatedRoundsSinceCleaning,
                onSuccess = { cont.resume(Result.success(finalLog)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun deleteMaintenance(logId: String): Result<Unit> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val existing = _maintenanceLogs.value.find { it.id == logId } ?: return Result.success(Unit)
        val firearm = _firearms.value.find { it.id == existing.firearmId }
        val remainingLogs = _maintenanceLogs.value.filterNot { it.id == logId }
        val updatedRoundsSinceCleaning = firearm?.let {
            RoundCountCalculator.calculateRoundsSinceCleaning(
                firearm = it,
                sessions = _sessions.value,
                maintenanceLogs = remainingLogs,
                hasMoreHistory = _hasMoreHistory.value
            )
        } ?: -1

        return suspendCoroutine { cont ->
            PlatformBridge.deleteMaintenanceBatch(
                userId = uid,
                logId = logId,
                firearmId = existing.firearmId,
                updatedRoundsSinceCleaning = updatedRoundsSinceCleaning,
                onSuccess = { cont.resume(Result.success(Unit)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun saveAmmoBucket(bucket: AmmoBucket): Result<AmmoBucket> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val now = PlatformBridge.nowIsoTimestamp()
        val normCal = AmmoInventoryEngine.normalizeCaliber(bucket.caliber)
        val id = bucket.id.ifBlank { AmmoInventoryEngine.bucketId(normCal, bucket.category) }
        val isNew = _ammoBuckets.value.none { it.id == id }
        val finalBucket = bucket.copy(
            id = id,
            caliber = normCal,
            roundsRemaining = bucket.roundsRemaining.coerceIn(0, 10_000_000),
            lowStockThreshold = bucket.lowStockThreshold.coerceIn(0, 1_000_000),
            updatedAt = now
        )
        return suspendCoroutine { cont ->
            PlatformBridge.saveAmmoBucket(
                userId = uid,
                bucketJson = json.encodeToString(finalBucket),
                isNew = isNew,
                onSuccess = { cont.resume(Result.success(finalBucket)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    override suspend fun deleteAmmoBucket(bucketId: String): Result<Unit> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        return suspendCoroutine { cont ->
            PlatformBridge.deleteAmmoBucket(
                userId = uid,
                bucketId = bucketId,
                onSuccess = { cont.resume(Result.success(Unit)) },
                onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
            )
        }
    }

    private fun applyAmmoBucketDeltas(uid: String, deltas: Map<String, Int>) {
        if (deltas.isEmpty()) return
        val now = PlatformBridge.nowIsoTimestamp()
        for ((bucketId, delta) in deltas) {
            val current = _ammoBuckets.value.find { it.id == bucketId } ?: continue
            val updated = current.copy(
                roundsRemaining = (current.roundsRemaining + delta).coerceIn(0, 10_000_000),
                updatedAt = now
            )
            PlatformBridge.saveAmmoBucket(uid, json.encodeToString(updated), false, {}, {})
        }
    }

    override suspend fun commitImportChunks(chunks: List<WriteBatchChunk>): Result<Int> {
        val uid = _user.value?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        var importedCount = 0
        for (chunk in chunks) {
            val res = suspendCoroutine<Result<Unit>> { cont ->
                PlatformBridge.commitImportChunk(
                    userId = uid,
                    firearmsJson = json.encodeToString(chunk.firearmsToCreate),
                    sessionsJson = json.encodeToString(chunk.sessionsToCreate),
                    roundIncrementsJson = json.encodeToString(chunk.roundIncrements),
                    onSuccess = { cont.resume(Result.success(Unit)) },
                    onError = { err -> cont.resume(Result.failure(RuntimeException(err))) }
                )
            }
            if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: RuntimeException("Import failed"))
            importedCount += chunk.sessionsToCreate.size
        }
        return Result.success(importedCount)
    }

    override suspend fun markPhotoUploaded(sessionId: String, photoId: String, downloadUrl: String) {
        val uid = _user.value?.uid ?: return
        PlatformBridge.updateSessionPhotoUploaded(uid, sessionId, photoId, downloadUrl) {}
    }

    override fun flushOfflineQueue() {
        val uid = _user.value?.uid ?: return
        PlatformBridge.flushPendingPhotos(
            userId = uid,
            onUploaded = { event ->
                PlatformBridge.updateSessionPhotoUploaded(uid, event.sessionId, event.photoId, event.downloadUrl) {}
            },
            onPendingCountChanged = { count ->
                _syncStatus.update { it.copy(pendingPhotoCount = count) }
            }
        )
    }
}
