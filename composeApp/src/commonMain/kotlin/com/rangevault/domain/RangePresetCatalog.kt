package com.rangevault.domain

/**
 * Curated shooting-domain presets for dropdown selectors across RangeVault.
 * Every UI field backed by these presets also supports custom / free-text entry
 * so rare calibers, loads, holsters, or equipment are never blocked.
 */
object RangePresetCatalog {

    val CARRY_POSITIONS: List<String> = listOf(
        "AIWB",
        "IWB (Strong-Side)",
        "OWB",
        "OWB / Competition Belt",
        "Pocket",
        "Shoulder",
        "Ankle",
        "Off-Body / Bag"
    )

    val PISTOL_CALIBERS: List<String> = listOf(
        "9mm",
        ".22 LR",
        ".380 ACP",
        ".38 Special",
        ".357 Mag",
        ".40 S&W",
        "10mm Auto",
        ".45 ACP",
        "5.7x28mm"
    )

    val RIFLE_CALIBERS: List<String> = listOf(
        "5.56 / .223",
        ".22 LR",
        ".300 BLK",
        "7.62x39",
        ".308 Win",
        "6.5 Creedmoor",
        ".30-30",
        ".45-70",
        "9mm"
    )

    val SHOTGUN_CALIBERS: List<String> = listOf(
        "12 ga",
        "20 ga",
        "28 ga",
        "16 ga",
        ".410 Bore"
    )

    val COMMON_CALIBERS: List<String> = listOf(
        "9mm",
        ".22 LR",
        ".380 ACP",
        ".38 Special",
        ".357 Mag",
        ".40 S&W",
        "10mm Auto",
        ".45 ACP",
        "5.7x28mm",
        "5.56 / .223",
        ".300 BLK",
        "6.5 Creedmoor",
        ".308 Win",
        "7.62x39",
        "12 ga",
        "20 ga",
        "28 ga",
        "16 ga",
        ".410 Bore"
    )

    fun calibersForType(type: com.rangevault.model.FirearmType): List<String> = when (type) {
        com.rangevault.model.FirearmType.PISTOL -> PISTOL_CALIBERS
        com.rangevault.model.FirearmType.RIFLE -> RIFLE_CALIBERS
        com.rangevault.model.FirearmType.SHOTGUN -> SHOTGUN_CALIBERS
    }

    val AMMO_TYPES: List<String> = listOf(
        "FMJ",
        "JHP",
        "TMJ / Syntech",
        "Match / BTHP",
        "Frangible",
        "LRN / Cast",
        "Wadcutter / SWC",
        "Buckshot",
        "Birdshot",
        "Slug"
    )

    val COMMON_AMMO_BRANDS: List<String> = listOf(
        "Blazer Brass",
        "Federal",
        "Speer Lawman",
        "Fiocchi",
        "Sellier & Bellot",
        "Magtech",
        "Winchester",
        "Hornady",
        "PMC",
        "CCI",
        "Sig Sauer",
        "Aguila",
        "Remington"
    )

    val CLEANING_INTERVALS_RDS: List<Int> = listOf(250, 500, 750, 1000, 1500, 2000)

    val TARGET_DISTANCES_YDS: List<Int> = listOf(3, 5, 7, 10, 15, 25, 50, 100, 200, 300)

    fun defaultCaliberForType(type: com.rangevault.model.FirearmType): String = when (type) {
        com.rangevault.model.FirearmType.PISTOL -> "9mm"
        com.rangevault.model.FirearmType.RIFLE -> "5.56 / .223"
        com.rangevault.model.FirearmType.SHOTGUN -> "12 ga"
    }

    val GEOFENCE_RADII_FT: List<Int> = listOf(300, 500, 750, 1000, 1500)

    val COMMON_MAINTENANCE_PRODUCTS: List<String> = listOf(
        "Slip 2000 725 + EWL",
        "Hoppe's No. 9 + Oil",
        "Break-Free CLP",
        "Ballistol",
        "FrogLube",
        "Lucas Extreme Duty Oil",
        "Clenzoil",
        "Shooter Lube"
    )

    val COMMON_WEAPON_LIGHTS: List<String> = listOf(
        "SureFire X300U",
        "SureFire X300T",
        "Streamlight TLR-1 HL",
        "Streamlight TLR-7A",
        "Streamlight TLR-7X",
        "Streamlight TLR-7 Sub",
        "Modlite PL350",
        "Olight Baldr"
    )

    val COMMON_HOLSTERS: List<String> = listOf(
        "Four Brothers",
        "We The People",
        "Tenicor",
        "Safariland",
        "Tier 1 Concealed",
        "T.REX Arms",
        "PHLster",
        "Vedder",
        "Black Arch",
        "Blade-Tech",
        "Comp-Tac",
        "Dara",
        "Werkz"
    )

    fun ammoGrainsForCaliber(caliber: String?): List<Int> {
        val c = caliber?.trim()?.lowercase().orEmpty()
        return when {
            c.contains("9mm") || c.contains("9x19") -> listOf(115, 124, 147, 150)
            c.contains("45") -> listOf(185, 200, 230)
            c.contains("223") || c.contains("5.56") || c.contains("556") -> listOf(55, 62, 69, 77)
            c.contains("22") -> listOf(36, 38, 40)
            c.contains("380") -> listOf(90, 95, 100)
            c.contains("10mm") || c.contains("10 mm") -> listOf(180, 200)
            c.contains("40") -> listOf(165, 180)
            c.contains("38") || c.contains("357") -> listOf(125, 130, 148, 158)
            c.contains("300") -> listOf(110, 125, 147, 200, 220)
            c.contains("6.5") -> listOf(120, 130, 140, 147)
            c.contains("308") || c.contains("7.62") -> listOf(147, 150, 168, 175)
            else -> listOf(115, 124, 147, 180, 230, 55, 40)
        }
    }

    /**
     * Merges user-recorded history items (kept first) with curated presets,
     * trimming whitespace, ignoring blanks, and deduplicating case-insensitively.
     */
    fun mergeHistoryWithPresets(history: List<String>, presets: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (raw in history + presets) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val key = trimmed.lowercase()
            if (seen.add(key)) {
                result.add(trimmed)
            }
        }
        return result
    }

    /**
     * Merges user-recorded positive integer values with curated presets,
     * removing non-positive entries, deduplicating, and sorting numerically ascending.
     */
    fun mergeNumericHistoryWithPresets(history: List<Int>, presets: List<Int>): List<String> =
        (history.filter { it > 0 } + presets.filter { it > 0 })
            .distinct()
            .sorted()
            .map { it.toString() }
}
