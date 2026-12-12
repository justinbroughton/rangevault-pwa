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
data class Firearm(
    val id: String = "",
    val name: String = "",
    val manufacturer: String? = null,
    val model: String? = null,
    val caliber: String = "9mm",
    val baselineRounds: Int = 0,
    val lifetimeRounds: Int = 0,
    val roundsSinceCleaning: Int = 0,
    val cleaningIntervalRounds: Int = 500,
    val attachmentsConfig: AttachmentsConfig = AttachmentsConfig(),
    val isActive: Boolean = true,
    val isDefault: Boolean = false,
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
    val drills: List<DrillEntry> = emptyList()
)

@Serializable
enum class TargetPreset(
    val label: String,
    val defaultDiameterIn: Double,
    val bullseyeRadiusIn: Double,
    val ring9RadiusIn: Double,
    val ring8RadiusIn: Double,
    val ring7RadiusIn: Double
) {
    SPLATTERBURST_12("12\" Splatterburst", 12.0, 1.0, 2.0, 4.0, 6.0),
    SPLATTERBURST_8("8\" Splatterburst", 8.0, 0.75, 1.5, 2.75, 4.0),
    B8_BULLSEYE("5.5\" B-8 Bullseye", 5.5, 0.85, 1.68, 2.75, 4.0),
    USPSA_A_ZONE("6\" USPSA A-Zone", 6.0, 1.5, 3.0, 4.5, 6.0),
    CUSTOM("Custom Target", 12.0, 1.0, 2.0, 4.0, 6.0)
}

@Serializable
data class TargetCalibration(
    val centerX: Double = 0.5,
    val centerY: Double = 0.5,
    val radiusNorm: Double = 0.38,
    val aspectRatio: Double = 0.75
)

@Serializable
data class ShotMarker(
    val x: Double,
    val y: Double,
    val ringScore: Int = 0
)

@Serializable
data class TargetMetrics(
    val shotCount: Int = 0,
    val extremeSpreadIn: Double = 0.0,
    val extremeSpreadMoa: Double = 0.0,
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
    val opticClickMoa: Double = 1.0,
    val elevationClicks: Int = 0, // positive = UP, negative = DOWN
    val windageClicks: Int = 0    // positive = RIGHT, negative = LEFT
)

@Serializable
data class TargetAnalysis(
    val preset: TargetPreset = TargetPreset.SPLATTERBURST_12,
    val targetDiameterIn: Double = 12.0,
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
    val isDemoMode: Boolean = false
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
                "Demo Mode (Local)"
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
