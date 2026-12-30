package com.rangevault.data

import com.rangevault.csv.WriteBatchChunk
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.model.AmmoBucket
import com.rangevault.model.AmmoCategory
import com.rangevault.model.AmmoPurchase
import com.rangevault.model.AttachmentsConfig
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.PhotoUploadStatus
import com.rangevault.model.RangeLocation
import com.rangevault.model.ServiceType
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.model.ShotMarker
import com.rangevault.model.SyncStatus
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetPreset
import com.rangevault.model.UserProfile
import com.rangevault.platform.PlatformBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number

const val INITIAL_SESSION_WINDOW = 150

interface RangeRepository {
    val user: StateFlow<UserProfile?>
    val firearms: StateFlow<List<Firearm>>
    val ranges: StateFlow<List<RangeLocation>>
    val sessions: StateFlow<List<Session>>
    val maintenanceLogs: StateFlow<List<MaintenanceLog>>
    val ammoBuckets: StateFlow<List<AmmoBucket>>
    val syncStatus: StateFlow<SyncStatus>
    val hasLoadedInitialData: StateFlow<Boolean>
    val hasMoreHistory: StateFlow<Boolean>
    val isLoadingFullHistory: StateFlow<Boolean>

    fun start()
    fun stop()
    fun loadFullSessionHistory() {}
    fun loadPhotoBlob(photoId: String, onLoaded: (String?) -> Unit) {
        onLoaded(null)
    }

    suspend fun saveFirearm(firearm: Firearm): Result<Firearm>
    suspend fun setDefaultFirearm(firearmId: String): Result<Unit>
    suspend fun saveRange(range: RangeLocation): Result<RangeLocation>
    suspend fun deleteRange(rangeId: String): Result<Unit>
    suspend fun saveSession(session: Session): Result<Session>
    suspend fun finishActiveVisit(sessionId: String): Result<Session>
    suspend fun deleteSession(sessionId: String): Result<Unit>
    suspend fun logMaintenance(log: MaintenanceLog): Result<MaintenanceLog> = saveMaintenance(log)
    suspend fun saveMaintenance(log: MaintenanceLog): Result<MaintenanceLog>
    suspend fun deleteMaintenance(logId: String): Result<Unit>
    suspend fun saveAmmoBucket(bucket: AmmoBucket): Result<AmmoBucket>
    suspend fun deleteAmmoBucket(bucketId: String): Result<Unit>
    suspend fun commitImportChunks(chunks: List<WriteBatchChunk>): Result<Int>
    suspend fun markPhotoUploaded(sessionId: String, photoId: String, downloadUrl: String)

    // Optional offline simulation for Demo Mode testing
    fun toggleSimulatedOffline() {}
    fun flushOfflineQueue() {}
}

/**
 * Full-featured offline-capable Demo Repository with realistic pistol profiles, range visits,
 * drills, and maintenance history so RangeVault is immediately testable without Firebase keys.
 */
class DemoRangeRepository(
    private val todayProvider: () -> String = { PlatformBridge.todayIsoDate() },
    private val startEmpty: Boolean = false,
    private val isDeveloper: Boolean = false
) : RangeRepository {

    private val _user = MutableStateFlow<UserProfile?>(
        if (startEmpty) {
            UserProfile(
                uid = "sandbox-new-user",
                displayName = "New-User Sandbox",
                maskedEmail = "sandbox (not saved)",
                isDemoMode = true,
                isDeveloper = isDeveloper
            )
        } else {
            UserProfile(
                uid = "demo-shooter",
                displayName = "RangeVault Demo",
                maskedEmail = "de***@rangevault.app",
                isDemoMode = true,
                isDeveloper = isDeveloper
            )
        }
    )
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

    private val _syncStatus = MutableStateFlow(SyncStatus(isOnline = true, isDemoMode = true))
    override val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _hasLoadedInitialData = MutableStateFlow(true)
    override val hasLoadedInitialData: StateFlow<Boolean> = _hasLoadedInitialData.asStateFlow()

    private val _hasMoreHistory = MutableStateFlow(false)
    override val hasMoreHistory: StateFlow<Boolean> = _hasMoreHistory.asStateFlow()

    private val _isLoadingFullHistory = MutableStateFlow(false)
    override val isLoadingFullHistory: StateFlow<Boolean> = _isLoadingFullHistory.asStateFlow()

    private var allSessions: List<Session> = emptyList()
    private var currentSessionLimit: Int = INITIAL_SESSION_WINDOW
    private val demoPhotoBlobs = mutableMapOf<String, String>()
    private var simulatedOffline = false
    private var queuedWrites = 0

    private fun publishSessionsWindow() {
        allSessions = allSessions.sortedWith(
            compareByDescending<Session> { it.sessionDate }
                .thenByDescending { it.createdAt ?: it.updatedAt ?: "9999" }
                .thenByDescending { it.id }
        )
        val hasMore = currentSessionLimit > 0 && allSessions.size > currentSessionLimit
        _sessions.value = if (hasMore) allSessions.take(currentSessionLimit) else allSessions
        _hasMoreHistory.value = hasMore
    }

    override fun loadFullSessionHistory() {
        currentSessionLimit = 0
        _isLoadingFullHistory.value = false
        publishSessionsWindow()
    }

    override fun loadPhotoBlob(photoId: String, onLoaded: (String?) -> Unit) {
        onLoaded(demoPhotoBlobs[photoId])
    }

    init {
        if (startEmpty) {
            _ranges.value = listOf(RangeLocation.defaultHome())
        } else {
            seedInitialData()
        }
    }

    private fun seedInitialData() {
        val today = runCatching { LocalDate.parse(todayProvider()) }.getOrElse { LocalDate(2026, 12, 10) }
        val d2 = today.minus(2, DateTimeUnit.DAY).toString()
        val d6 = today.minus(6, DateTimeUnit.DAY).toString()
        val d14 = today.minus(14, DateTimeUnit.DAY).toString()
        val d24 = today.minus(24, DateTimeUnit.DAY).toString()
        val d45 = today.minus(45, DateTimeUnit.DAY).toString()

        val initialFirearms = listOf(
            Firearm(
                id = "staccato-hd-p4",
                name = "Staccato HD P4",
                manufacturer = "Staccato",
                model = "HD P4",
                caliber = "9mm",
                baselineRounds = 800,
                lifetimeRounds = 1425,
                roundsSinceCleaning = 425, // 85% of 500 -> Amber warning!
                cleaningIntervalRounds = 500,
                attachmentsConfig = AttachmentsConfig(
                    light = "SureFire X300T-B",
                    holster = "Tenicor Malus Sol",
                    carryPosition = "OWB / Range Belt"
                ),
                isActive = true,
                isDefault = true,
                createdAt = d45,
                updatedAt = d2
            ),
            Firearm(
                id = "hk-vp9",
                name = "HK VP9",
                manufacturer = "Heckler & Koch",
                model = "VP9 OR",
                caliber = "9mm",
                baselineRounds = 1200,
                lifetimeRounds = 2060,
                roundsSinceCleaning = 560, // 112% of 500 -> Red alert!
                cleaningIntervalRounds = 500,
                attachmentsConfig = AttachmentsConfig(
                    light = "Streamlight TLR-1 HL",
                    holster = "Safariland 6390RDS",
                    carryPosition = "OWB"
                ),
                isActive = true,
                createdAt = d45,
                updatedAt = d6
            ),
            Firearm(
                id = "sig-p365",
                name = "Sig Sauer P365",
                manufacturer = "Sig Sauer",
                model = "P365 X-Macro",
                caliber = "9mm",
                baselineRounds = 400,
                lifetimeRounds = 650,
                roundsSinceCleaning = 150, // 30% -> OK!
                cleaningIntervalRounds = 500,
                attachmentsConfig = AttachmentsConfig(
                    light = "Streamlight TLR-7 Sub",
                    holster = "Tenicor Certum3",
                    carryPosition = "AIWB"
                ),
                isActive = true,
                createdAt = d45,
                updatedAt = d14
            )
        )

        fun demoTargetPhoto(
            id: String,
            sessionId: String,
            firearmId: String,
            distanceYds: Int,
            caption: String,
            shotsInches: List<Pair<Double, Double>>
        ): SessionPhoto {
            val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.42, aspectRatio = 1.0)
            val markers = shotsInches.map { (dx, dy) ->
                val (nx, ny) = TargetAnalyzer.toNormalized(dx, dy, cal, 12.0)
                ShotMarker(nx, ny)
            }
            val analysis = TargetAnalyzer.analyze(
                preset = TargetPreset.SPLATTERBURST_12,
                targetDiameterIn = 12.0,
                distanceYds = distanceYds,
                calibration = cal,
                rawShots = markers,
                opticClickMoa = 1.0
            )
            return SessionPhoto(
                photoId = id,
                storagePath = "users/demo-shooter/sessions/$sessionId/$id.webp",
                firearmId = firearmId,
                distanceYds = distanceYds,
                caption = caption,
                uploadStatus = PhotoUploadStatus.UPLOADED,
                analysis = analysis
            )
        }

        val initialSessions = listOf(
            Session(
                id = "demo-session-1",
                sessionDate = d2,
                sessionType = SessionType.LIVE_FIRE,
                location = "Indoor Tactical Range",
                durationMinutes = 65,
                totalRounds = 250,
                firearmIds = listOf("staccato-hd-p4", "sig-p365"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "staccato-hd-p4",
                        firearmNameSnapshot = "Staccato HD P4",
                        roundsFired = 150,
                        ammoBrand = "Federal American Eagle",
                        ammoGrain = 124,
                        ammoType = "FMJ",
                        drills = listOf(
                            DrillEntry(
                                name = "16-Yard Slow Fire Group",
                                distanceYds = 16,
                                scoreOrNotes = "10-shot group, 2.4 in"
                            ),
                            DrillEntry(
                                name = "7-Yard 2-Shot Reload Drill",
                                distanceYds = 7,
                                parTimeSec = 3.5,
                                firstShotSec = 1.42,
                                bestTimeSec = 3.08,
                                scoreOrNotes = "All A-zone"
                            )
                        )
                    ),
                    FirearmEntry(
                        firearmId = "sig-p365",
                        firearmNameSnapshot = "Sig Sauer P365",
                        roundsFired = 100,
                        ammoBrand = "Speer Lawman",
                        ammoGrain = 124,
                        ammoType = "FMJ",
                        drills = listOf(
                            DrillEntry(
                                name = "5-Yard Doubles",
                                distanceYds = 5,
                                parTimeSec = 2.0,
                                firstShotSec = 1.18,
                                bestTimeSec = 1.84,
                                scoreOrNotes = "Consistent dot return"
                            )
                        )
                    )
                ),
                photos = listOf(
                    demoTargetPhoto(
                        id = "demo-target-1",
                        sessionId = "demo-session-1",
                        firearmId = "staccato-hd-p4",
                        distanceYds = 25,
                        caption = "25yd 12\" Splatterburst — tight center cluster",
                        shotsInches = listOf(-0.25 to 0.35, 0.15 to 0.10, -0.10 to -0.20, 0.30 to 0.40, -1.65 to 1.45)
                    ),
                    demoTargetPhoto(
                        id = "demo-target-2",
                        sessionId = "demo-session-1",
                        firearmId = "sig-p365",
                        distanceYds = 10,
                        caption = "10yd AIWB cold-bore 5-shot string",
                        shotsInches = listOf(-0.65 to -0.40, -0.35 to -0.20, -0.80 to -0.75, -0.10 to 0.15, -0.50 to -0.55)
                    )
                ),
                notes = "Confirmed zero on RMR HD at 16 yds. Support-hand grip pressure kept splits flat."
            ),
            Session(
                id = "demo-session-2",
                sessionDate = d6,
                sessionType = SessionType.MATCH,
                location = "Bay Area Practical Shooters",
                instructorOrOrg = "USPSA Carry Optics",
                durationMinutes = 240,
                totalRounds = 210,
                firearmIds = listOf("hk-vp9"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "hk-vp9",
                        firearmNameSnapshot = "HK VP9",
                        roundsFired = 210,
                        ammoBrand = "CCI Blazer Brass",
                        ammoGrain = 115,
                        ammoType = "FMJ",
                        drills = listOf(
                            DrillEntry(
                                name = "Classifier 99-11 El Presidente",
                                distanceYds = 10,
                                firstShotSec = 1.38,
                                bestTimeSec = 6.45,
                                scoreOrNotes = "10A 2C - 8.37 HF"
                            )
                        )
                    )
                ),
                photos = listOf(
                    demoTargetPhoto(
                        id = "demo-target-3",
                        sessionId = "demo-session-2",
                        firearmId = "hk-vp9",
                        distanceYds = 25,
                        caption = "25yd match sight-in group",
                        shotsInches = listOf(0.55 to 0.70, 0.90 to 0.35, -0.20 to 0.60, 0.45 to -0.35, 0.25 to 0.20)
                    )
                ),
                notes = "6 stages, zero mikes, 1 procedural on Stage 4 fault line. Focus on entry footwork."
            ),
            Session(
                id = "demo-session-3",
                sessionDate = d14,
                sessionType = SessionType.DRY_FIRE,
                location = "Home",
                durationMinutes = 25,
                totalRounds = 0,
                firearmIds = listOf("sig-p365"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "sig-p365",
                        firearmNameSnapshot = "Sig Sauer P365",
                        roundsFired = 0,
                        drills = listOf(
                            DrillEntry(
                                name = "Draw to First Shot",
                                distanceYds = 7,
                                parTimeSec = 1.4,
                                firstShotSec = 1.28,
                                bestTimeSec = 1.15,
                                avgTimeSec = 1.24,
                                repCount = 5,
                                underParCount = 5,
                                repTimesSec = listOf(1.28, 1.24, 1.19, 1.15, 1.34),
                                scoreOrNotes = "5 reps • Best 1.15s • Avg 1.24s • Par 1.40s (5/5 under) • Clean cover garment clear"
                            )
                        )
                    )
                ),
                notes = "25 mins par-timer draw & reloads from concealment."
            ),
            Session(
                id = "demo-session-4",
                sessionDate = d24,
                sessionType = SessionType.CLASS,
                location = "Valley Defense Academy",
                instructorOrOrg = "Modern Samurai Project",
                durationMinutes = 480,
                totalRounds = 425,
                firearmIds = listOf("staccato-hd-p4"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "staccato-hd-p4",
                        firearmNameSnapshot = "Staccato HD P4",
                        roundsFired = 425,
                        ammoBrand = "Federal American Eagle",
                        ammoGrain = 124,
                        ammoType = "FMJ",
                        drills = listOf(
                            DrillEntry(
                                name = "Bill Drill",
                                distanceYds = 7,
                                parTimeSec = 2.5,
                                firstShotSec = 1.24,
                                bestTimeSec = 2.19,
                                scoreOrNotes = "6A in 2.19s"
                            )
                        )
                    )
                ),
                photos = listOf(
                    demoTargetPhoto(
                        id = "demo-target-4",
                        sessionId = "demo-session-4",
                        firearmId = "staccato-hd-p4",
                        distanceYds = 25,
                        caption = "25yd baseline group",
                        shotsInches = listOf(0.85 to 1.25, -0.70 to 0.90, 1.30 to -0.40, 0.10 to 1.65, -0.95 to 0.25)
                    )
                ),
                notes = "Red dot wave presentation & target-focused vision drills."
            ),
            Session(
                id = "demo-session-5",
                sessionDate = d45,
                sessionType = SessionType.LIVE_FIRE,
                location = "Outdoor Range",
                durationMinutes = 90,
                totalRounds = 200,
                firearmIds = listOf("hk-vp9", "sig-p365"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "hk-vp9",
                        firearmNameSnapshot = "HK VP9",
                        roundsFired = 150,
                        ammoBrand = "Federal HST",
                        ammoGrain = 147,
                        ammoType = "JHP"
                    ),
                    FirearmEntry(
                        firearmId = "sig-p365",
                        firearmNameSnapshot = "Sig Sauer P365",
                        roundsFired = 50,
                        ammoBrand = "Federal HST",
                        ammoGrain = 147,
                        ammoType = "JHP"
                    )
                ),
                notes = "Carry ammo function check — 100% reliable across both pistols."
            )
        )

        val initialLogs = listOf(
            MaintenanceLog(
                id = "demo-maint-1",
                firearmId = "staccato-hd-p4",
                firearmNameSnapshot = "Staccato HD P4",
                serviceDate = d24,
                serviceType = ServiceType.CLEANING,
                roundCountAtService = 1000,
                productsUsed = "Slip 2000 725 + EWL",
                notes = "Full field strip, feed ramp polish, fresh EWL on slide rails."
            ),
            MaintenanceLog(
                id = "demo-maint-2",
                firearmId = "sig-p365",
                firearmNameSnapshot = "Sig Sauer P365",
                serviceDate = d14,
                serviceType = ServiceType.INSPECTION,
                roundCountAtService = 550,
                productsUsed = "Recoil spring check",
                notes = "Annual preventive spring and extractor inspection."
            ),
            MaintenanceLog(
                id = "demo-maint-3",
                firearmId = "hk-vp9",
                firearmNameSnapshot = "HK VP9",
                serviceDate = d45,
                serviceType = ServiceType.CLEANING,
                roundCountAtService = 1500,
                productsUsed = "Hoppe's No. 9 + Lucas Extreme Duty Oil",
                notes = "Cleaned striker channel & extractor."
            )
        )

        val initialRanges = listOf(
            RangeLocation.defaultHome().copy(createdAt = d45, updatedAt = d45),
            RangeLocation(
                id = "indoor-tactical-range",
                name = "Indoor Tactical Range",
                address = "1420 Industrial Way, San Jose, CA",
                latitude = 37.3382,
                longitude = -121.8863,
                radiusFeet = 500,
                mapsUrl = RangeLocationUtils.buildGoogleMapsUrl("Indoor Tactical Range", null, 37.3382, -121.8863),
                isHome = false,
                autoTrackEnabled = true,
                createdAt = d45,
                updatedAt = d2
            ),
            RangeLocation(
                id = "outdoor-range",
                name = "Outdoor Range",
                address = "14750 Skyline Blvd, Los Gatos, CA",
                latitude = 37.2431,
                longitude = -122.1045,
                radiusFeet = 500,
                mapsUrl = RangeLocationUtils.buildGoogleMapsUrl("Outdoor Range", null, 37.2431, -122.1045),
                isHome = false,
                autoTrackEnabled = true,
                createdAt = d45,
                updatedAt = d45
            ),
            RangeLocation(
                id = "bay-area-practical-shooters",
                name = "Bay Area Practical Shooters",
                address = "5100 Range Rd, Richmond, CA",
                latitude = 37.9358,
                longitude = -122.3477,
                radiusFeet = 500,
                mapsUrl = RangeLocationUtils.buildGoogleMapsUrl("Bay Area Practical Shooters", null, 37.9358, -122.3477),
                isHome = false,
                autoTrackEnabled = true,
                createdAt = d45,
                updatedAt = d6
            )
        )

        val initialAmmoBuckets = listOf(
            AmmoBucket(
                id = AmmoInventoryEngine.bucketId("9mm", AmmoCategory.PRACTICE),
                caliber = "9mm",
                category = AmmoCategory.PRACTICE,
                roundsRemaining = 1450,
                lowStockThreshold = 500,
                weightedAvgCpr = 0.23,
                purchases = listOf(
                    AmmoPurchase("ap-1", d14, 500, 119.99, "Fiocchi 124gr FMJ"),
                    AmmoPurchase("ap-2", d45, 1000, 224.00, "Blazer Brass 115gr FMJ")
                ),
                updatedAt = d14
            ),
            AmmoBucket(
                id = AmmoInventoryEngine.bucketId("9mm", AmmoCategory.DEFENSE),
                caliber = "9mm",
                category = AmmoCategory.DEFENSE,
                roundsRemaining = 80,
                lowStockThreshold = 100,
                weightedAvgCpr = 0.72,
                purchases = listOf(
                    AmmoPurchase("ap-3", d24, 100, 72.00, "Federal HST 147gr JHP")
                ),
                updatedAt = d24
            ),
            AmmoBucket(
                id = AmmoInventoryEngine.bucketId("9mm", AmmoCategory.SUBSONIC),
                caliber = "9mm",
                category = AmmoCategory.SUBSONIC,
                roundsRemaining = 400,
                lowStockThreshold = 200,
                weightedAvgCpr = 0.29,
                purchases = listOf(
                    AmmoPurchase("ap-4", d6, 500, 145.00, "Remington UMC 147gr FMJ")
                ),
                updatedAt = d6
            )
        )

        _firearms.value = initialFirearms
        _ranges.value = initialRanges
        allSessions = initialSessions
        publishSessionsWindow()
        _maintenanceLogs.value = initialLogs
        _ammoBuckets.value = initialAmmoBuckets
        recalculateAllFirearmsRoundsSinceCleaning()
    }

    override fun start() {
        updateSyncIndicator()
    }

    override fun stop() {}

    override suspend fun saveFirearm(firearm: Firearm): Result<Firearm> = runCatching {
        val now = PlatformBridge.nowIsoTimestamp()
        val existing = _firearms.value.find { it.id == firearm.id && firearm.id.isNotBlank() }
        val resolvedDefault = firearm.isDefault && firearm.isActive
        val saved = if (existing == null) {
            val id = firearm.id.ifBlank {
                val base = RoundCountCalculator.slugify(firearm.name)
                if (_firearms.value.any { it.id == base }) "$base-${PlatformBridge.generateUuid().take(6)}" else base
            }
            val baseline = firearm.baselineRounds.coerceAtLeast(0)
            firearm.copy(
                id = id,
                name = firearm.name.trim(),
                baselineRounds = baseline,
                lifetimeRounds = if (firearm.lifetimeRounds > 0) firearm.lifetimeRounds else baseline,
                cleaningIntervalRounds = firearm.cleaningIntervalRounds.coerceAtLeast(1),
                isDefault = resolvedDefault,
                createdAt = now,
                updatedAt = now
            )
        } else {
            val delta = RoundCountCalculator.calculateBaselineDelta(existing.baselineRounds, firearm.baselineRounds)
            firearm.copy(
                name = firearm.name.trim(),
                baselineRounds = firearm.baselineRounds.coerceAtLeast(0),
                lifetimeRounds = (existing.lifetimeRounds + delta).coerceAtLeast(0),
                roundsSinceCleaning = existing.roundsSinceCleaning,
                cleaningIntervalRounds = firearm.cleaningIntervalRounds.coerceAtLeast(1),
                isDefault = resolvedDefault,
                createdAt = existing.createdAt,
                updatedAt = now
            )
        }

        _firearms.update { list ->
            val filtered = list
                .filterNot { it.id == saved.id }
                .map { if (saved.isDefault && it.isDefault) it.copy(isDefault = false, updatedAt = now) else it }
            (filtered + saved).sortedBy { it.name.lowercase() }
        }
        recordWriteActivity()
        saved
    }

    override suspend fun setDefaultFirearm(firearmId: String): Result<Unit> = runCatching {
        val target = _firearms.value.find { it.id == firearmId }
            ?: throw IllegalArgumentException("Firearm not found.")
        if (!target.isActive) {
            throw IllegalStateException("Retired firearms cannot be set as default.")
        }
        val now = PlatformBridge.nowIsoTimestamp()
        _firearms.update { list ->
            list.map { f ->
                val shouldBeDefault = f.id == firearmId
                if (f.isDefault == shouldBeDefault) f else f.copy(isDefault = shouldBeDefault, updatedAt = now)
            }
        }
        recordWriteActivity()
    }

    override suspend fun saveRange(range: RangeLocation): Result<RangeLocation> = runCatching {
        val now = PlatformBridge.nowIsoTimestamp()
        val isHome = range.isHome || range.id == RangeLocation.HOME_RANGE_ID
        val existing = _ranges.value.find { it.id == range.id && range.id.isNotBlank() }
        val resolvedId = when {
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

        val saved = range.copy(
            id = resolvedId,
            name = cleanName,
            address = cleanAddress,
            radiusFeet = range.radiusFeet.coerceIn(100, 5000),
            mapsUrl = mapsUrl,
            isHome = isHome,
            autoTrackEnabled = if (isHome) false else range.autoTrackEnabled,
            notes = range.notes?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        _ranges.update { list ->
            val filtered = list.filterNot { it.id == saved.id }
            (filtered + saved).sortedWith(compareByDescending<RangeLocation> { it.isHome }.thenBy { it.name.lowercase() })
        }
        if (!saved.isHome) {
            allSessions = allSessions.map { s ->
                if (RangeLocationUtils.sessionMatchesRange(s, saved, previousName = existing?.name) &&
                    (s.rangeId != saved.id || s.location != saved.name)
                ) {
                    s.copy(rangeId = saved.id, location = saved.name, updatedAt = now)
                } else s
            }
            publishSessionsWindow()
        }
        recordWriteActivity()
        saved
    }

    override suspend fun deleteRange(rangeId: String): Result<Unit> = runCatching {
        if (rangeId == RangeLocation.HOME_RANGE_ID) {
            throw IllegalStateException("The Home location cannot be deleted.")
        }
        _ranges.update { list -> list.filterNot { it.id == rangeId } }
        recordWriteActivity()
    }

    override suspend fun finishActiveVisit(sessionId: String): Result<Session> = runCatching {
        val existing = allSessions.find { it.id == sessionId }
            ?: throw IllegalArgumentException("Active session not found.")
        val now = PlatformBridge.nowIsoTimestamp()
        val elapsed = RangeLocationUtils.computeElapsedMinutes(existing.startedAt, now)
        val finished = existing.copy(
            endedAt = now,
            durationMinutes = elapsed,
            isActiveVisit = false,
            updatedAt = now
        )
        allSessions = allSessions.filterNot { it.id == finished.id } + finished
        publishSessionsWindow()
        recordWriteActivity()
        finished
    }

    override suspend fun saveSession(session: Session): Result<Session> = runCatching {
        val now = PlatformBridge.nowIsoTimestamp()
        val normalized = RoundCountCalculator.normalizeSession(session)
        val existing = allSessions.find { it.id == normalized.id && normalized.id.isNotBlank() }
        val resolvedId = normalized.id.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        val strippedPhotos = normalized.photos.map { photo ->
            val inlineBlob = photo.thumbnailDataUrl?.takeIf { it.isNotBlank() }
                ?: photo.localPreviewUrl?.takeIf { it.isNotBlank() }
            if (inlineBlob != null) {
                demoPhotoBlobs[photo.photoId] = inlineBlob
                photo.copy(
                    thumbnailDataUrl = null,
                    localPreviewUrl = null,
                    hasPhotoBlob = true
                )
            } else {
                photo
            }
        }
        val finalSession = normalized.copy(
            id = resolvedId,
            photos = strippedPhotos,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        val deltas = RoundCountCalculator.calculateSessionRoundDeltas(existing, finalSession)
        applyFirearmDeltas(deltas)
        applyAmmoBucketDeltas(AmmoInventoryEngine.calculateSessionBucketDeltas(existing, finalSession))

        val keptPhotoIds = finalSession.photos.map { it.photoId }.toSet()
        existing?.photos.orEmpty().forEach { oldPhoto ->
            if (oldPhoto.photoId !in keptPhotoIds) {
                demoPhotoBlobs.remove(oldPhoto.photoId)
            }
        }

        allSessions = allSessions.filterNot { it.id == finalSession.id } + finalSession
        publishSessionsWindow()
        recalculateAllFirearmsRoundsSinceCleaning()
        recordWriteActivity()
        finalSession
    }

    override suspend fun deleteSession(sessionId: String): Result<Unit> = runCatching {
        val existing = allSessions.find { it.id == sessionId } ?: return@runCatching
        val deltas = RoundCountCalculator.calculateSessionRoundDeltas(existing, null)
        applyFirearmDeltas(deltas)
        applyAmmoBucketDeltas(AmmoInventoryEngine.calculateSessionBucketDeltas(existing, null))

        existing.photos.forEach { photo ->
            demoPhotoBlobs.remove(photo.photoId)
            PlatformBridge.deletePendingPhoto(photo.photoId)
        }

        allSessions = allSessions.filterNot { it.id == sessionId }
        publishSessionsWindow()
        recalculateAllFirearmsRoundsSinceCleaning()
        recordWriteActivity()
    }

    private fun recalculateAllFirearmsRoundsSinceCleaning() {
        val logs = _maintenanceLogs.value
        _firearms.update { list ->
            list.map { f ->
                val computed = RoundCountCalculator.calculateRoundsSinceCleaning(
                    firearm = f,
                    sessions = allSessions,
                    maintenanceLogs = logs,
                    hasMoreHistory = false
                )
                if (f.roundsSinceCleaning == computed) f else f.copy(roundsSinceCleaning = computed)
            }
        }
    }

    override suspend fun saveMaintenance(log: MaintenanceLog): Result<MaintenanceLog> = runCatching {
        val now = PlatformBridge.nowIsoTimestamp()
        val firearm = _firearms.value.find { it.id == log.firearmId }
        val existing = _maintenanceLogs.value.find { it.id == log.id && log.id.isNotBlank() }
        val normalizedDate = log.serviceDate.trim().ifEmpty { PlatformBridge.todayIsoDate() }
        val computedAtService = firearm?.let {
            RoundCountCalculator.calculateRoundCountAtService(it, normalizedDate, allSessions)
        } ?: log.roundCountAtService
        val finalLog = log.copy(
            id = existing?.id ?: log.id.ifBlank { "maint-${PlatformBridge.generateUuid().take(10)}" },
            firearmNameSnapshot = log.firearmNameSnapshot.ifBlank { firearm?.name ?: "Unknown Firearm" },
            serviceDate = normalizedDate,
            roundCountAtService = computedAtService,
            createdAt = existing?.createdAt ?: now
        )

        _maintenanceLogs.update { list ->
            (list.filterNot { it.id == finalLog.id } + finalLog).sortedWith(
                compareByDescending<MaintenanceLog> { it.serviceDate }
                    .thenByDescending { it.createdAt ?: "9999" }
            )
        }

        recalculateAllFirearmsRoundsSinceCleaning()
        recordWriteActivity()
        finalLog
    }

    override suspend fun deleteMaintenance(logId: String): Result<Unit> = runCatching {
        if (_maintenanceLogs.value.none { it.id == logId }) return@runCatching
        _maintenanceLogs.update { list -> list.filterNot { it.id == logId } }
        recalculateAllFirearmsRoundsSinceCleaning()
        recordWriteActivity()
    }

    override suspend fun saveAmmoBucket(bucket: AmmoBucket): Result<AmmoBucket> = runCatching {
        val now = PlatformBridge.nowIsoTimestamp()
        val normCal = AmmoInventoryEngine.normalizeCaliber(bucket.caliber)
        val id = bucket.id.ifBlank { AmmoInventoryEngine.bucketId(normCal, bucket.category) }
        val finalBucket = bucket.copy(
            id = id,
            caliber = normCal,
            roundsRemaining = bucket.roundsRemaining.coerceIn(0, 10_000_000),
            lowStockThreshold = bucket.lowStockThreshold.coerceIn(0, 1_000_000),
            updatedAt = now
        )
        _ammoBuckets.update { list ->
            (list.filterNot { it.id == id } + finalBucket).sortedWith(
                compareBy<AmmoBucket> { it.caliber.lowercase() }.thenBy { it.category.ordinal }
            )
        }
        recordWriteActivity()
        finalBucket
    }

    override suspend fun deleteAmmoBucket(bucketId: String): Result<Unit> = runCatching {
        _ammoBuckets.update { list -> list.filterNot { it.id == bucketId } }
        recordWriteActivity()
    }

    private fun applyAmmoBucketDeltas(deltas: Map<String, Int>) {
        if (deltas.isEmpty()) return
        val now = PlatformBridge.nowIsoTimestamp()
        _ammoBuckets.update { list ->
            list.map { b ->
                val delta = deltas[b.id] ?: 0
                if (delta == 0) b
                else b.copy(
                    roundsRemaining = (b.roundsRemaining + delta).coerceIn(0, 10_000_000),
                    updatedAt = now
                )
            }
        }
    }

    override suspend fun commitImportChunks(chunks: List<WriteBatchChunk>): Result<Int> = runCatching {
        var totalImported = 0
        for (chunk in chunks) {
            if (chunk.firearmsToCreate.isNotEmpty()) {
                _firearms.update { existing ->
                    val existingIds = existing.map { it.id }.toSet()
                    val toAdd = chunk.firearmsToCreate.filter { it.id !in existingIds }
                    (existing + toAdd).sortedBy { it.name.lowercase() }
                }
            }
            if (chunk.sessionsToCreate.isNotEmpty()) {
                allSessions = allSessions + chunk.sessionsToCreate
                publishSessionsWindow()
                totalImported += chunk.sessionsToCreate.size
            }
            applyFirearmDeltas(chunk.roundIncrements)
        }
        recalculateAllFirearmsRoundsSinceCleaning()
        recordWriteActivity()
        totalImported
    }

    override suspend fun markPhotoUploaded(sessionId: String, photoId: String, downloadUrl: String) {
        allSessions = allSessions.map { s ->
            if (s.id != sessionId) s
            else s.copy(
                photos = s.photos.map { p ->
                    if (p.photoId == photoId) {
                        p.copy(downloadUrl = downloadUrl, uploadStatus = PhotoUploadStatus.UPLOADED)
                    } else p
                }
            )
        }
        publishSessionsWindow()
        updateSyncIndicator()
    }

    /**
     * Generates [count] deterministic multi-year sessions spanning 4 calendar years (today.year - 3 .. today.year),
     * including 48 analyzed targets across all 4 years so multi-year Dashboard & Analytics scaling can be
     * verified locally or in Appium CI without ever touching live Firestore.
     */
    fun seedMultiYearBenchmark(count: Int = 200) {
        if (_firearms.value.isEmpty()) {
            seedInitialData()
        }
        val today = runCatching { LocalDate.parse(todayProvider()) }.getOrElse { LocalDate(2026, 12, 17) }
        val guns = _firearms.value.ifEmpty {
            listOf(
                Firearm(id = "staccato-hd-p4", name = "Staccato HD P4", caliber = "9mm"),
                Firearm(id = "hk-vp9", name = "HK VP9", caliber = "9mm"),
                Firearm(id = "sig-p365", name = "Sig Sauer P365", caliber = "9mm")
            )
        }
        val ammoBrands = listOf(
            Triple("Federal American Eagle", 124, "FMJ"),
            Triple("Speer Lawman", 124, "FMJ"),
            Triple("Blazer Brass", 115, "FMJ"),
            Triple("Federal HST", 147, "JHP")
        )
        val rangeNames = listOf("Indoor Tactical Range", "Outdoor Tactical Bay")
        val targetYears = listOf(today.year, today.year - 1, today.year - 2, today.year - 3)
        val perYear = (count / targetYears.size).coerceAtLeast(1)
        val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.42, aspectRatio = 1.0)
        val generated = mutableListOf<Session>()

        var globalIdx = 0
        for ((yearOffset, year) in targetYears.withIndex()) {
            val maxMonth = if (year == today.year) today.month.number else 12
            val sessionsThisYear = if (yearOffset == targetYears.lastIndex) {
                (count - generated.size).coerceAtLeast(1)
            } else {
                perYear
            }
            for (i in 0 until sessionsThisYear) {
                globalIdx++
                val month = ((i * maxMonth) / sessionsThisYear).coerceIn(0, maxMonth - 1) + 1
                val maxDay = when (month) {
                    2 -> 28
                    4, 6, 9, 11 -> 30
                    else -> 31
                }.let { mDay ->
                    if (year == today.year && month == today.month.number) minOf(mDay, today.day) else mDay
                }
                val day = ((i * 7 + yearOffset * 3) % maxDay.coerceAtLeast(1)) + 1
                val isoDate = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

                val sessionType = when (globalIdx % 20) {
                    0, 4, 8, 12, 16 -> SessionType.DRY_FIRE
                    5, 15 -> SessionType.CLASS
                    10, 19 -> SessionType.MATCH
                    else -> SessionType.LIVE_FIRE
                }
                val gun = guns[globalIdx % guns.size]
                val (brand, grain, ammoType) = ammoBrands[globalIdx % ammoBrands.size]
                val isDry = sessionType == SessionType.DRY_FIRE
                val rounds = if (isDry) 0 else listOf(100, 150, 200, 250)[globalIdx % 4]
                val durationMin = if (isDry) listOf(15, 20, 30)[globalIdx % 3] else listOf(45, 60, 75, 90)[globalIdx % 4]
                val location = if (isDry) RangeLocation.HOME_RANGE_NAME else rangeNames[globalIdx % rangeNames.size]
                val isNeedle = (year == today.year - 2 && i == sessionsThisYear / 2)
                val notes = if (isNeedle) {
                    "Night Vision Clinic — Low-light bill drills with Federal HST 147gr"
                } else {
                    when (sessionType) {
                        SessionType.DRY_FIRE -> "Dry-fire draw & trigger press block #$globalIdx ($year)"
                        SessionType.CLASS -> "Defensive pistol clinic #$globalIdx — cadence & reloads"
                        SessionType.MATCH -> "Club USPSA stage practice #$globalIdx — transitions"
                        SessionType.LIVE_FIRE -> "Live-fire group & recoil control #$globalIdx ($brand ${grain}gr)"
                    }
                }
                val dryFireDrills = listOf("Draw to First Shot", "Reload Drill", "Presentation from Ready")
                val drillName = when (sessionType) {
                    SessionType.DRY_FIRE -> dryFireDrills[globalIdx % dryFireDrills.size]
                    SessionType.CLASS -> "Dot Torture @ 7yd"
                    SessionType.MATCH -> "Bill Drill (6 rds @ 7yd)"
                    SessionType.LIVE_FIRE -> "15-Yard Slow Fire Group"
                }
                val drillEntry = if (isDry) {
                    // Show realistic multi-year dry-fire speed improvement (newer years faster!)
                    val baseTime = when (globalIdx % dryFireDrills.size) {
                        0 -> 1.18 + (yearOffset * 0.14) // Draw to First Shot: ~1.60s (2023) -> ~1.18s (2026)
                        1 -> 1.75 + (yearOffset * 0.18) // Reload Drill: ~2.29s -> ~1.75s
                        else -> 0.85 + (yearOffset * 0.10) // Presentation from Ready: ~1.15s -> ~0.85s
                    }
                    val parGoal = when (globalIdx % dryFireDrills.size) {
                        0 -> 1.45
                        1 -> 2.10
                        else -> 1.05
                    }
                    val jitter = ((i % 5) - 2) * 0.03
                    val reps = listOf(
                        baseTime + jitter + 0.06,
                        baseTime + jitter - 0.03,
                        baseTime + jitter + 0.02,
                        baseTime + jitter - 0.06,
                        baseTime + jitter + 0.01
                    ).map { ((it.coerceAtLeast(0.45)) * 100.0).toInt() / 100.0 }
                    com.rangevault.domain.DryFireAnalyticsHelper.buildDrillEntry(
                        drillName = drillName,
                        repTimesSec = reps,
                        parTimeSec = parGoal,
                        notes = if (isNeedle) "Clean A-zone hits" else "Mic click stop"
                    )
                } else {
                    DrillEntry(
                        name = drillName,
                        distanceYds = 15,
                        scoreOrNotes = if (isNeedle) "Clean A-zone hits" else "Consistent cadence"
                    )
                }

                // Attach 12 analyzed targets per year (48 total > 40-pt threshold for Monthly Avg chart bucketing)
                val photos = if (!isDry && i % 4 == 0) {
                    val spreadScale = 0.75 + (yearOffset * 0.22) // Tighter groups in newer years
                    val baseOffsets = listOf(
                        -0.45 * spreadScale to -0.25 * spreadScale,
                        0.35 * spreadScale to 0.40 * spreadScale,
                        -0.20 * spreadScale to 0.50 * spreadScale,
                        0.40 * spreadScale to -0.35 * spreadScale,
                        -0.10 * spreadScale to 0.15 * spreadScale
                    )
                    val markers = baseOffsets.map { (dx, dy) ->
                        val (nx, ny) = TargetAnalyzer.toNormalized(dx, dy, cal, 12.0)
                        ShotMarker(nx, ny)
                    }
                    val distanceYds = listOf(10, 15, 25)[globalIdx % 3]
                    val analysis = TargetAnalyzer.analyze(
                        preset = TargetPreset.SPLATTERBURST_12,
                        targetDiameterIn = 12.0,
                        distanceYds = distanceYds,
                        calibration = cal,
                        rawShots = markers,
                        opticClickMoa = 1.0
                    )
                    listOf(
                        SessionPhoto(
                            photoId = "bench-photo-$globalIdx",
                            storagePath = "users/demo-shooter/sessions/bench-$globalIdx/target.webp",
                            firearmId = gun.id,
                            distanceYds = distanceYds,
                            caption = "${gun.name} @ ${distanceYds}yd ($year)",
                            uploadStatus = PhotoUploadStatus.UPLOADED,
                            analysis = analysis
                        )
                    )
                } else {
                    emptyList()
                }

                generated += Session(
                    id = "bench-session-$globalIdx",
                    sessionDate = isoDate,
                    sessionType = sessionType,
                    location = location,
                    rangeId = if (isDry) RangeLocation.HOME_RANGE_ID else null,
                    durationMinutes = durationMin,
                    totalRounds = rounds,
                    firearmIds = listOf(gun.id),
                    firearmEntries = listOf(
                        FirearmEntry(
                            firearmId = gun.id,
                            firearmNameSnapshot = gun.name,
                            roundsFired = rounds,
                            ammoBrand = if (isDry) null else brand,
                            ammoGrain = if (isDry) null else grain,
                            ammoType = if (isDry) null else ammoType,
                            drills = listOf(drillEntry)
                        )
                    ),
                    notes = notes,
                    photos = photos,
                    createdAt = "${isoDate}T18:00:00Z",
                    updatedAt = "${isoDate}T18:00:00Z"
                )
            }
        }

        val nonBenchmark = allSessions.filterNot { it.id.startsWith("bench-session-") }
        currentSessionLimit = INITIAL_SESSION_WINDOW
        allSessions = nonBenchmark + generated
        publishSessionsWindow()
        updateSyncIndicator()
    }

    override fun toggleSimulatedOffline() {
        simulatedOffline = !simulatedOffline
        if (!simulatedOffline) {
            flushOfflineQueue()
        } else {
            updateSyncIndicator()
        }
    }

    override fun flushOfflineQueue() {
        queuedWrites = 0
        // Mark any PENDING_OFFLINE demo photos as UPLOADED when going back online
        allSessions = allSessions.map { s ->
            if (s.photos.any { it.uploadStatus == PhotoUploadStatus.PENDING_OFFLINE }) {
                s.copy(
                    photos = s.photos.map { p ->
                        if (p.uploadStatus == PhotoUploadStatus.PENDING_OFFLINE) {
                            p.copy(uploadStatus = PhotoUploadStatus.UPLOADED, downloadUrl = p.localPreviewUrl ?: p.downloadUrl)
                        } else p
                    }
                )
            } else s
        }
        publishSessionsWindow()
        updateSyncIndicator()
    }

    private fun applyFirearmDeltas(deltas: Map<String, Int>) {
        if (deltas.isEmpty()) return
        val now = PlatformBridge.nowIsoTimestamp()
        _firearms.update { list ->
            list.map { f ->
                val delta = deltas[f.id] ?: 0
                if (delta == 0) f
                else f.copy(
                    lifetimeRounds = (f.lifetimeRounds + delta).coerceAtLeast(0),
                    roundsSinceCleaning = (f.roundsSinceCleaning + delta).coerceAtLeast(0),
                    updatedAt = now
                )
            }
        }
    }

    private fun recordWriteActivity() {
        if (simulatedOffline) {
            queuedWrites++
        }
        updateSyncIndicator()
    }

    private fun updateSyncIndicator() {
        val pendingPhotos = _sessions.value.sumOf { s ->
            s.photos.count { it.uploadStatus == PhotoUploadStatus.PENDING_OFFLINE || it.uploadStatus == PhotoUploadStatus.UPLOADING }
        }
        _syncStatus.value = SyncStatus(
            isOnline = !simulatedOffline,
            fromCache = simulatedOffline,
            hasPendingWrites = queuedWrites > 0,
            pendingSessionCount = queuedWrites,
            pendingPhotoCount = pendingPhotos,
            isDemoMode = true
        )
    }
}
