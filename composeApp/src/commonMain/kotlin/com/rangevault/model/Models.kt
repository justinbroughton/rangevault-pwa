package com.rangevault.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class SessionType(val label: String) {
    LIVE_FIRE("Live Fire"),
    DRY_FIRE("Dry Fire"),
    CLASS("Class"),
    MATCH("Match");

    companion object {
        fun fromFlexibleStringOrNull(raw: String): SessionType? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
            val normalized = trimmed.uppercase()
                .replace('-', '_')
                .replace(' ', '_')
            return when (normalized) {
                "LIVE_FIRE", "LIVEFIRE", "LIVE", "RANGE", "RANGE_VISIT" -> LIVE_FIRE
                "DRY_FIRE", "DRYFIRE", "DRY" -> DRY_FIRE
                "CLASS", "TRAINING", "COURSE" -> CLASS
                "MATCH", "COMPETITION", "USPSA", "IDPA", "STEEL" -> MATCH
                else -> null
            }
        }

        fun fromFlexibleString(raw: String): SessionType =
            fromFlexibleStringOrNull(raw) ?: LIVE_FIRE
    }
}

@Serializable
enum class ServiceType(val label: String) {
    CLEANING("Cleaning"),
    LUBRICATION("Lubrication"),
    PARTS_REPLACEMENT("Parts Replacement"),
    OPTIC_BATTERY("Optic Battery"),
    INSPECTION("Inspection")
}

@Serializable
enum class PhotoUploadStatus {
    PENDING_OFFLINE,
    UPLOADING,
    UPLOADED,
    FAILED
}

@Serializable
data class AttachmentsConfig(
    val optic: String = "",
    val light: String = "",
    val holster: String = "",
    val carryPosition: String = "",
    val opticClickMoa: Double = 1.0
) {
    fun activeChips(): List<Pair<String, String>> = buildList {
        if (light.isNotBlank()) add("Light" to light.trim())
        if (holster.isNotBlank()) add("Holster" to holster.trim())
        if (carryPosition.isNotBlank()) add("Carry" to carryPosition.trim())
    }
}

@Serializable
data class DryFireClickProfile(
    val bandSpectrum: List<Double> = emptyList(),
    val avgAbs10k: Double = 0.0,
    val avgPct10k: Double = 0.0,
    val avgPct12k: Double = 0.0,
    val avgCentroidHz: Double = 0.0,
    val avgPeak: Double = 0.0,
    val noiseMaxAbs10k: Double? = null,
    val noiseMaxLinSim: Double? = null,
    val noiseMaxPct10k: Double? = null,
    val sampleCount: Int = 0,
    val noiseSampleCount: Int = 0,
    val calibratedAt: String = ""
)

@Serializable
enum class FirearmType(val label: String) {
    PISTOL("Pistol"),
    RIFLE("Rifle"),
    SHOTGUN("Shotgun");

    companion object {
        fun fromFlexibleString(raw: String?): FirearmType {
            val normalized = raw?.trim()?.uppercase().orEmpty()
            return when (normalized) {
                "RIFLE", "CARBINE", "SBR", "PCC" -> RIFLE
                "SHOTGUN", "SG" -> SHOTGUN
                else -> PISTOL
            }
        }
    }
}

@Serializable
data class Firearm(
    val id: String = "",
    val name: String = "",
    val manufacturer: String? = null,
    val model: String? = null,
    val caliber: String = "9mm",
    val firearmType: FirearmType = FirearmType.PISTOL,
    val baselineRounds: Int = 0,
    val lifetimeRounds: Int = 0,
    val roundsSinceCleaning: Int = 0,
    val cleaningIntervalRounds: Int = 500,
    val attachmentsConfig: AttachmentsConfig = AttachmentsConfig(),
    val dryFireClickProfile: DryFireClickProfile? = null,
    val isActive: Boolean = true,
    val isDefault: Boolean = false,
    val isBorrowedOrRented: Boolean = false,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Serializable
data class DrillEntry(
    val name: String = "",
    val distanceYds: Int? = null,
    val parTimeSec: Double? = null,
    val firstShotSec: Double? = null,
    val bestTimeSec: Double? = null,
    val avgTimeSec: Double? = null,
    val repCount: Int? = null,
    val underParCount: Int? = null,
    val repTimesSec: List<Double> = emptyList(),
    val scoreOrNotes: String? = null
)

@Serializable
data class FirearmEntry(
    val firearmId: String = "",
    val firearmNameSnapshot: String = "",
    val roundsFired: Int = 0,
    val ammoBrand: String? = null,
    val ammoGrain: Int? = null,
    val ammoType: String? = null,
    val ammoBucketId: String? = null,
    val ammoDeductedRounds: Int = 0,
    val ammoCprSnapshot: Double? = null,
    val drills: List<DrillEntry> = emptyList()
)

@Serializable
enum class CaliberSpec(
    val label: String,
    val shortLabel: String,
    val diameterIn: Double
) {
    CAL_22_LR(".22 LR (.223\")", ".22 LR", 0.223),
    CAL_223_556(".223 / 5.56 (.224\")", ".223/5.56", 0.224),
    CAL_65("6.5mm (.264\")", "6.5mm", 0.264),
    CAL_308_762(".308 / 7.62 (.308\")", ".308", 0.308),
    CAL_9MM("9mm / .380 (.355\")", "9mm", 0.355),
    CAL_38_357(".38 / .357 (.357\")", ".38/.357", 0.357),
    CAL_40_10MM(".40 S&W / 10mm (.400\")", ".40/10mm", 0.400),
    CAL_45_ACP(".45 ACP (.452\")", ".45 ACP", 0.452),
    CAL_SHOTGUN_20GA("20 ga (.615\")", "20 ga", 0.615),
    CAL_SHOTGUN_12GA("12 ga (.729\")", "12 ga", 0.729);

    companion object {
        fun fromCaliberString(raw: String?): CaliberSpec {
            val s = raw?.trim()?.lowercase().orEmpty()
            return when {
                s.contains("12 ga") || s.contains("12ga") || s.contains("12 gauge") -> CAL_SHOTGUN_12GA
                s.contains("20 ga") || s.contains("20ga") || s.contains("20 gauge") -> CAL_SHOTGUN_20GA
                s.contains("223") || s.contains("5.56") || s.contains("556") -> CAL_223_556
                s.contains("22") -> CAL_22_LR
                s.contains("6.5") -> CAL_65
                s.contains("308") || s.contains("7.62") || s.contains("30-06") || s.contains("300") -> CAL_308_762
                s.contains("45") -> CAL_45_ACP
                s.contains("40") || s.contains("10mm") || s.contains("10 mm") -> CAL_40_10MM
                s.contains("357") || s.contains("38 sp") || s == ".38" || s == "38" -> CAL_38_357
                else -> CAL_9MM
            }
        }

        fun nearestToDiameter(diameterIn: Double): CaliberSpec {
            return entries.minByOrNull { kotlin.math.abs(it.diameterIn - diameterIn) } ?: CAL_9MM
        }
    }
}

@Serializable
enum class TargetGeometryType {
    CONCENTRIC_CIRCLE,
    NRA_B8,
    USPSA_METRIC,
    IDPA_SILHOUETTE,
    SIGHT_IN_GRID
}

@Serializable
enum class CalibrationMode {
    CIRCLE_RING,
    TWO_POINT_RULER
}

@Serializable
enum class TargetPreset(
    val label: String,
    val defaultDiameterIn: Double,
    val bullseyeRadiusIn: Double,
    val ring9RadiusIn: Double,
    val ring8RadiusIn: Double,
    val ring7RadiusIn: Double,
    val isSplatterburst: Boolean = false,
    val geometry: TargetGeometryType = TargetGeometryType.CONCENTRIC_CIRCLE,
    val defaultRulerLengthIn: Double = 6.0
) {
    SPLATTERBURST_12("12\" Splatterburst", 12.0, 1.0, 2.0, 4.0, 6.0, isSplatterburst = true, defaultRulerLengthIn = 12.0),
    SPLATTERBURST_8("8\" Splatterburst", 8.0, 0.75, 1.5, 2.75, 4.0, isSplatterburst = true, defaultRulerLengthIn = 8.0),
    SPLATTERBURST_6("6\" Splatterburst", 6.0, 0.50, 1.00, 2.00, 3.00, isSplatterburst = true, defaultRulerLengthIn = 6.0),
    SPLATTERBURST_4("4\" Splatterburst", 4.0, 0.35, 0.70, 1.35, 2.00, isSplatterburst = true, defaultRulerLengthIn = 4.0),
    SPLATTERBURST_3("3\" Splatterburst", 3.0, 0.25, 0.55, 1.00, 1.50, isSplatterburst = true, defaultRulerLengthIn = 3.0),
    SPLATTERBURST_2("2\" Splatterburst", 2.0, 0.20, 0.40, 0.70, 1.00, isSplatterburst = true, defaultRulerLengthIn = 2.0),
    B8_BULLSEYE("NRA B-8 Bullseye (5.5\" Black)", 5.54, 0.8475, 1.68, 2.77, 4.00, geometry = TargetGeometryType.NRA_B8, defaultRulerLengthIn = 5.54),
    USPSA_A_ZONE("USPSA Metric (A/C/D)", 6.0, 1.5, 3.0, 4.5, 6.0, geometry = TargetGeometryType.USPSA_METRIC, defaultRulerLengthIn = 6.0),
    IDPA_SILHOUETTE("IDPA Silhouette (8\" -0)", 8.0, 4.0, 6.0, 9.0, 12.0, geometry = TargetGeometryType.IDPA_SILHOUETTE, defaultRulerLengthIn = 8.0),
    SIGHT_IN_GRID_1("1\" Sight-In Grid", 6.0, 1.0, 2.0, 3.0, 4.0, geometry = TargetGeometryType.SIGHT_IN_GRID, defaultRulerLengthIn = 1.0),
    CUSTOM("Custom Target", 12.0, 1.0, 2.0, 4.0, 6.0, defaultRulerLengthIn = 6.0)
}

@Serializable
data class TargetCalibration(
    val centerX: Double = 0.5,
    val centerY: Double = 0.5,
    val radiusNorm: Double = 0.38,
    val aspectRatio: Double = 0.75,
    val calibrationMode: CalibrationMode = CalibrationMode.CIRCLE_RING,
    val rulerX1: Double? = null,
    val rulerY1: Double? = null,
    val rulerX2: Double? = null,
    val rulerY2: Double? = null,
    val rulerLengthIn: Double = 1.0
)

@Serializable
data class ShotMarker(
    val x: Double,
    val y: Double,
    val ringScore: Int = 0,
    val zoneLabel: String? = null
)

@Serializable
data class TargetMetrics(
    val shotCount: Int = 0,
    val extremeSpreadIn: Double = 0.0,
    val extremeSpreadMoa: Double = 0.0,
    val edgeToEdgeSpreadIn: Double = 0.0,
    val meanRadiusIn: Double = 0.0,
    val meanRadiusMoa: Double = 0.0,
    val horizontalSpreadIn: Double = 0.0,
    val verticalSpreadIn: Double = 0.0,
    val poiOffsetXIn: Double = 0.0,
    val poiOffsetYIn: Double = 0.0,
    val poiOffsetXMoa: Double = 0.0,
    val poiOffsetYMoa: Double = 0.0,
    val mpiNormX: Double = 0.5,
    val mpiNormY: Double = 0.5,
    val groupRadiusIn: Double = 0.0,
    val ringScoreTotal: Int = 0,
    val ringScoreMax: Int = 0,
    val ringScorePercent: Double = 0.0,
    val xCount: Int = 0,
    val scoreSummaryLabel: String? = null,
    val opticClickMoa: Double = 1.0,
    val elevationClicks: Int = 0, // positive = UP, negative = DOWN
    val windageClicks: Int = 0    // positive = RIGHT, negative = LEFT
)

@Serializable
data class TargetAnalysis(
    val preset: TargetPreset = TargetPreset.SPLATTERBURST_12,
    val targetDiameterIn: Double = 12.0,
    val caliberDiameterIn: Double = CaliberSpec.CAL_9MM.diameterIn,
    val distanceYds: Int = 15,
    val calibration: TargetCalibration = TargetCalibration(),
    val shots: List<ShotMarker> = emptyList(),
    val metrics: TargetMetrics = TargetMetrics()
)

@Serializable
data class SessionPhoto(
    val photoId: String = "",
    val storagePath: String = "",
    val downloadUrl: String? = null,
    val firearmId: String? = null,
    val distanceYds: Int? = null,
    val caption: String? = null,
    val uploadStatus: PhotoUploadStatus = PhotoUploadStatus.PENDING_OFFLINE,
    val thumbnailDataUrl: String? = null,
    val hasPhotoBlob: Boolean = false,
    val analysis: TargetAnalysis? = null,
    @Transient
    val localPreviewUrl: String? = null
)

@Serializable
data class RangeLocation(
    val id: String = "",
    val name: String = "",
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusFeet: Int = DEFAULT_RADIUS_FEET,
    val mapsUrl: String? = null,
    val isHome: Boolean = false,
    val autoTrackEnabled: Boolean = true,
    val visitFee: Double? = null,
    val notes: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null

    companion object {
        const val HOME_RANGE_ID = "home"
        const val HOME_RANGE_NAME = "Home"
        const val DEFAULT_RADIUS_FEET = 500

        fun defaultHome(): RangeLocation = RangeLocation(
            id = HOME_RANGE_ID,
            name = HOME_RANGE_NAME,
            isHome = true,
            autoTrackEnabled = false,
            notes = "Default location for all dry-fire practice sessions."
        )
    }
}

@Serializable
data class Session(
    val id: String = "",
    val sessionDate: String = "", // YYYY-MM-DD
    val sessionType: SessionType = SessionType.LIVE_FIRE,
    val rangeId: String? = null,
    val location: String? = null,
    val instructorOrOrg: String? = null,
    val durationMinutes: Int? = null,
    val totalRounds: Int = 0,
    val firearmIds: List<String> = emptyList(),
    val firearmEntries: List<FirearmEntry> = emptyList(),
    val photos: List<SessionPhoto> = emptyList(),
    val notes: String? = null,
    val importHash: String? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val isActiveVisit: Boolean = false,
    val autoLogged: Boolean = false,
    val needsReview: Boolean = false,
    val rangeFeeSnapshot: Double? = null,
    val rangeFeeCustom: Boolean = false,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Serializable
data class MaintenanceLog(
    val id: String = "",
    val firearmId: String = "",
    val firearmNameSnapshot: String = "",
    val serviceDate: String = "", // YYYY-MM-DD
    val serviceType: ServiceType = ServiceType.CLEANING,
    val roundCountAtService: Int = 0,
    val productsUsed: String? = null,
    val notes: String? = null,
    val createdAt: String? = null
)

@Serializable
data class UserProfile(
    val uid: String,
    val displayName: String? = null,
    val maskedEmail: String? = null,
    val isDemoMode: Boolean = false,
    val isDeveloper: Boolean = false,
    val dryFireModelBeta: Boolean = false
)

@Serializable
data class SyncStatus(
    val isOnline: Boolean = true,
    val fromCache: Boolean = false,
    val hasPendingWrites: Boolean = false,
    val pendingSessionCount: Int = 0,
    val pendingPhotoCount: Int = 0,
    val isDemoMode: Boolean = false
) {
    val isSynced: Boolean
        get() = isOnline && !hasPendingWrites && pendingSessionCount == 0 && pendingPhotoCount == 0

    fun displayText(): String {
        if (isDemoMode) {
            return if (!isOnline || pendingSessionCount > 0 || pendingPhotoCount > 0) {
                buildQueuedLabel("Demo Offline")
            } else {
                "Local Demo"
            }
        }
        return if (isSynced) {
            "Synced"
        } else {
            buildQueuedLabel(if (!isOnline) "Offline" else "Syncing")
        }
    }

    private fun buildQueuedLabel(prefix: String): String {
        val parts = buildList {
            if (pendingSessionCount > 0) {
                add("$pendingSessionCount ${if (pendingSessionCount == 1) "write" else "writes"}")
            } else if (hasPendingWrites) {
                add("pending writes")
            }
            if (pendingPhotoCount > 0) {
                add("$pendingPhotoCount ${if (pendingPhotoCount == 1) "photo" else "photos"}")
            }
        }
        return if (parts.isEmpty()) prefix else "$prefix - ${parts.joinToString(", ")} queued"
    }
}

@Serializable
data class BackupArchive(
    val schemaVersion: Int = 3,
    val exportedAt: String,
    val firearms: List<Firearm>,
    val ranges: List<RangeLocation> = emptyList(),
    val sessions: List<Session>,
    val maintenanceLogs: List<MaintenanceLog>
)

@Serializable
data class AmmoPreset(
    val brand: String? = null,
    val grain: Int? = null,
    val type: String? = null
) {
    fun label(): String = buildList {
        if (grain != null) add("${grain}gr")
        if (!type.isNullOrBlank()) add(type.trim())
        if (!brand.isNullOrBlank()) add(brand.trim())
    }.joinToString(" ").ifBlank { "Custom Load" }
}

/**
 * Pure purpose categories for ammo inventory buckets.
 * Rimfire is captured by caliber (e.g., .22 LR, .17 HMR, .22 WMR) so rimfire users
 * can keep Practice, Subsonic, and Match ammo separate.
 */
@Serializable
enum class AmmoCategory(
    val labelKey: String,
    val defaultLowThreshold: Int,
    val defaultRotationMonths: Int = 0
) {
    PRACTICE("ammo.cat_practice", 500, 0),
    DEFENSE("ammo.cat_defense", 0, 12),
    SUBSONIC("ammo.cat_subsonic", 200, 0),
    MATCH("ammo.cat_match", 50, 0),
    TARGET("ammo.cat_target", 50, 0),
    HUNTING("ammo.cat_hunting", 20, 0);

    companion object {
        fun fromKey(raw: String?): AmmoCategory {
            val norm = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == norm } ?: PRACTICE
        }
    }
}

@Serializable
data class AmmoPurchase(
    val id: String = "",
    val date: String = "",
    val qty: Int = 0,
    val totalPaid: Double? = null,
    val note: String? = null
)

@Serializable
data class AmmoBucket(
    val id: String = "",
    val caliber: String = "9mm",
    val category: AmmoCategory = AmmoCategory.PRACTICE,
    val roundsRemaining: Int = 0,
    val lowStockThreshold: Int = 500,
    val customLowStockThreshold: Boolean = false,
    val rotationMonths: Int? = null,
    val weightedAvgCpr: Double? = null,
    val purchases: List<AmmoPurchase> = emptyList(),
    val dismissedLowStockAt: Int? = null,
    val dismissedRotationPurchaseId: String? = null,
    val updatedAt: String? = null
) {
    val effectiveRotationMonths: Int
        get() = (rotationMonths ?: category.defaultRotationMonths).coerceAtLeast(0)

    val isLowStock: Boolean
        get() = lowStockThreshold > 0 && roundsRemaining <= lowStockThreshold

    val shouldShowHomeAlert: Boolean
        get() = isLowStock && (dismissedLowStockAt == null || roundsRemaining < dismissedLowStockAt)
}
