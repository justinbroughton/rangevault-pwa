package com.rangevault.domain

import com.rangevault.model.FirearmType

data class FirearmModelOption(
    val model: String,
    val defaultCaliber: String,
    val type: FirearmType = FirearmType.PISTOL
)

data class FirearmManufacturerEntry(
    val manufacturer: String,
    val models: List<FirearmModelOption>
)

/**
 * Curated catalog of common firearm manufacturers and models (pistols, rifles, and shotguns)
 * with typical factory calibers and firearm types. Users can always select "Other / Custom..." for either field.
 */
object FirearmCatalog {

    const val OTHER_OPTION = "Other / Custom..."

    val entries: List<FirearmManufacturerEntry> = listOf(
        FirearmManufacturerEntry(
            manufacturer = "Aero Precision",
            models = listOf(
                FirearmModelOption("M4E1", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("M5", ".308 Win", FirearmType.RIFLE),
                FirearmModelOption("EPC-9", "9mm", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "BCM",
            models = listOf(
                FirearmModelOption("RECCE-16", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("RECCE-14", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("MK2", "5.56 / .223", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Benelli",
            models = listOf(
                FirearmModelOption("M4", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("M2", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Super Black Eagle 3", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Nova", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("SuperNova", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Ethos", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Beretta",
            models = listOf(
                FirearmModelOption("92FS", "9mm", FirearmType.PISTOL),
                FirearmModelOption("92X Performance", "9mm", FirearmType.PISTOL),
                FirearmModelOption("M9A4", "9mm", FirearmType.PISTOL),
                FirearmModelOption("APX A1", "9mm", FirearmType.PISTOL),
                FirearmModelOption("PX4 Storm", "9mm", FirearmType.PISTOL),
                FirearmModelOption("1301 Tactical", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("A300 Ultima Patrol", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("A400 Xplor", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("686 Silver Pigeon", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Bergara",
            models = listOf(
                FirearmModelOption("B-14 HMR", "6.5 Creedmoor", FirearmType.RIFLE),
                FirearmModelOption("B-14 Ridge", ".308 Win", FirearmType.RIFLE),
                FirearmModelOption("BMR", ".22 LR", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Browning",
            models = listOf(
                FirearmModelOption("Buck Mark", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("Hi-Power", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Citori", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("A5", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Maxus II", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("BT-99", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("X-Bolt", ".308 Win", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Canik",
            models = listOf(
                FirearmModelOption("Rival", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Rival-S", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Mete SFT", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Mete MC9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("TP9SFX", "9mm", FirearmType.PISTOL),
                FirearmModelOption("TTI Combat", "9mm", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Colt",
            models = listOf(
                FirearmModelOption("1911 Government", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("Python", ".357 Mag", FirearmType.PISTOL),
                FirearmModelOption("King Cobra", ".357 Mag", FirearmType.PISTOL),
                FirearmModelOption("LE6920", "5.56 / .223", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "CZ",
            models = listOf(
                FirearmModelOption("Shadow 2", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Shadow 2 Compact", "9mm", FirearmType.PISTOL),
                FirearmModelOption("75 SP-01", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P-01", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P-10 C", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P-10 F", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P-07", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P-09", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Scorpion 3+", "9mm", FirearmType.RIFLE),
                FirearmModelOption("457", ".22 LR", FirearmType.RIFLE),
                FirearmModelOption("Drake", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("1012", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Dan Wesson",
            models = listOf(
                FirearmModelOption("DWX", "9mm", FirearmType.PISTOL),
                FirearmModelOption("DWX Compact", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Specialist", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("TCP", "9mm", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Daniel Defense",
            models = listOf(
                FirearmModelOption("DDM4 V7", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("MK18", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("DD5 V4", ".308 Win", FirearmType.RIFLE),
                FirearmModelOption("H9", "9mm", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "FN",
            models = listOf(
                FirearmModelOption("509 Tactical", "9mm", FirearmType.PISTOL),
                FirearmModelOption("509 Compact", "9mm", FirearmType.PISTOL),
                FirearmModelOption("502 Tactical", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("510", "10mm", FirearmType.PISTOL),
                FirearmModelOption("545", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("FNX-45 Tactical", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("Reflex", "9mm", FirearmType.PISTOL),
                FirearmModelOption("SCAR 16S", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("SCAR 17S", ".308 Win", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Franchi",
            models = listOf(
                FirearmModelOption("Affinity 3", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Instinct L", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Glock",
            models = listOf(
                FirearmModelOption("17", "9mm", FirearmType.PISTOL),
                FirearmModelOption("19", "9mm", FirearmType.PISTOL),
                FirearmModelOption("19X", "9mm", FirearmType.PISTOL),
                FirearmModelOption("26", "9mm", FirearmType.PISTOL),
                FirearmModelOption("34", "9mm", FirearmType.PISTOL),
                FirearmModelOption("43X", "9mm", FirearmType.PISTOL),
                FirearmModelOption("45", "9mm", FirearmType.PISTOL),
                FirearmModelOption("47", "9mm", FirearmType.PISTOL),
                FirearmModelOption("48", "9mm", FirearmType.PISTOL),
                FirearmModelOption("20", "10mm", FirearmType.PISTOL),
                FirearmModelOption("21", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("44", ".22 LR", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Heckler & Koch",
            models = listOf(
                FirearmModelOption("VP9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("VP9L", "9mm", FirearmType.PISTOL),
                FirearmModelOption("VP9SK", "9mm", FirearmType.PISTOL),
                FirearmModelOption("CC9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P30", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P30L", "9mm", FirearmType.PISTOL),
                FirearmModelOption("USP 9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("USP 45", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("HK45", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("SP5", "9mm", FirearmType.RIFLE),
                FirearmModelOption("MR556", "5.56 / .223", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Henry",
            models = listOf(
                FirearmModelOption("Big Boy", ".357 Mag", FirearmType.RIFLE),
                FirearmModelOption("Big Boy X", ".357 Mag", FirearmType.RIFLE),
                FirearmModelOption("Golden Boy", ".22 LR", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Kimber",
            models = listOf(
                FirearmModelOption("1911 Custom II", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("2K11", "9mm", FirearmType.PISTOL),
                FirearmModelOption("R7 Mako", "9mm", FirearmType.PISTOL),
                FirearmModelOption("K6s", ".357 Mag", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Marlin",
            models = listOf(
                FirearmModelOption("1895 SBL", ".45-70", FirearmType.RIFLE),
                FirearmModelOption("1894", ".357 Mag", FirearmType.RIFLE),
                FirearmModelOption("336", ".30-30", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Mossberg",
            models = listOf(
                FirearmModelOption("500", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("590", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("590A1", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("940 Pro Tactical", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Maverick 88", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Nighthawk Custom",
            models = listOf(
                FirearmModelOption("TRS Comp", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Sand Hawk", "9mm", FirearmType.PISTOL),
                FirearmModelOption("President", ".45 ACP", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Remington",
            models = listOf(
                FirearmModelOption("870", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("1100", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("11-87", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("700", ".308 Win", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Ruger",
            models = listOf(
                FirearmModelOption("Mark IV", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("RXM", "9mm", FirearmType.PISTOL),
                FirearmModelOption("LCP Max", ".380 ACP", FirearmType.PISTOL),
                FirearmModelOption("GP100", ".357 Mag", FirearmType.PISTOL),
                FirearmModelOption("SP101", ".357 Mag", FirearmType.PISTOL),
                FirearmModelOption("10/22", ".22 LR", FirearmType.RIFLE),
                FirearmModelOption("PC Carbine", "9mm", FirearmType.RIFLE),
                FirearmModelOption("AR-556", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("Precision Rifle", "6.5 Creedmoor", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Shadow Systems",
            models = listOf(
                FirearmModelOption("MR920", "9mm", FirearmType.PISTOL),
                FirearmModelOption("DR920", "9mm", FirearmType.PISTOL),
                FirearmModelOption("CR920", "9mm", FirearmType.PISTOL),
                FirearmModelOption("XR920", "9mm", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Sig Sauer",
            models = listOf(
                FirearmModelOption("P365", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P365 XL", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P365 XMacro", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P365 Fuse", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P320", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P320 XFive Legion", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P226", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P229", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P322", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("MPX", "9mm", FirearmType.RIFLE),
                FirearmModelOption("MCX Spear LT", "5.56 / .223", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Smith & Wesson",
            models = listOf(
                FirearmModelOption("M&P9 M2.0", "9mm", FirearmType.PISTOL),
                FirearmModelOption("M&P9 Shield Plus", "9mm", FirearmType.PISTOL),
                FirearmModelOption("M&P9 Metal", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Bodyguard 2.0", ".380 ACP", FirearmType.PISTOL),
                FirearmModelOption("M&P22 Compact", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("Model 686", ".357 Mag", FirearmType.PISTOL),
                FirearmModelOption("Model 642", ".38 Special", FirearmType.PISTOL),
                FirearmModelOption("Model 41", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("FPC", "9mm", FirearmType.RIFLE),
                FirearmModelOption("M&P15", "5.56 / .223", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Springfield Armory",
            models = listOf(
                FirearmModelOption("Echelon", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Hellcat", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Hellcat Pro", "9mm", FirearmType.PISTOL),
                FirearmModelOption("1911 Prodigy", "9mm", FirearmType.PISTOL),
                FirearmModelOption("1911 Operator", ".45 ACP", FirearmType.PISTOL),
                FirearmModelOption("XD-M Elite", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Saint Victor", "5.56 / .223", FirearmType.RIFLE),
                FirearmModelOption("M1A", ".308 Win", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Staccato",
            models = listOf(
                FirearmModelOption("HD P4", "9mm", FirearmType.PISTOL),
                FirearmModelOption("HD P4.5", "9mm", FirearmType.PISTOL),
                FirearmModelOption("P", "9mm", FirearmType.PISTOL),
                FirearmModelOption("C", "9mm", FirearmType.PISTOL),
                FirearmModelOption("C2", "9mm", FirearmType.PISTOL),
                FirearmModelOption("CS", "9mm", FirearmType.PISTOL),
                FirearmModelOption("XC", "9mm", FirearmType.PISTOL),
                FirearmModelOption("XL", "9mm", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Stoeger",
            models = listOf(
                FirearmModelOption("M3000", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("M3K", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Condor", "12 ga", FirearmType.SHOTGUN)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Taurus",
            models = listOf(
                FirearmModelOption("TX22", ".22 LR", FirearmType.PISTOL),
                FirearmModelOption("G3c", "9mm", FirearmType.PISTOL),
                FirearmModelOption("GX4", "9mm", FirearmType.PISTOL),
                FirearmModelOption("856", ".38 Special", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Tikka",
            models = listOf(
                FirearmModelOption("T3x Lite", ".308 Win", FirearmType.RIFLE),
                FirearmModelOption("T3x TAC A1", "6.5 Creedmoor", FirearmType.RIFLE),
                FirearmModelOption("T1x", ".22 LR", FirearmType.RIFLE)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Walther",
            models = listOf(
                FirearmModelOption("PDP", "9mm", FirearmType.PISTOL),
                FirearmModelOption("PDP Pro", "9mm", FirearmType.PISTOL),
                FirearmModelOption("PDP F-Series", "9mm", FirearmType.PISTOL),
                FirearmModelOption("PPQ M2", "9mm", FirearmType.PISTOL),
                FirearmModelOption("Q5 Match", "9mm", FirearmType.PISTOL),
                FirearmModelOption("PPK/S", ".380 ACP", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Wilson Combat",
            models = listOf(
                FirearmModelOption("EDC X9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("SFX9", "9mm", FirearmType.PISTOL),
                FirearmModelOption("CQB", ".45 ACP", FirearmType.PISTOL)
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Winchester",
            models = listOf(
                FirearmModelOption("SXP", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("SX4", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Model 101", "12 ga", FirearmType.SHOTGUN),
                FirearmModelOption("Model 70", ".308 Win", FirearmType.RIFLE)
            )
        )
    )

    val manufacturerNames: List<String> = entries.map { it.manufacturer }

    fun manufacturerNamesForType(type: FirearmType? = null): List<String> {
        if (type == null) return manufacturerNames
        return entries
            .filter { entry -> entry.models.any { it.type == type } }
            .map { it.manufacturer }
    }

    fun modelsForManufacturer(manufacturer: String, type: FirearmType? = null): List<FirearmModelOption> {
        val norm = manufacturer.trim()
        if (norm.isEmpty()) return emptyList()
        val all = entries.firstOrNull { it.manufacturer.equals(norm, ignoreCase = true) }?.models.orEmpty()
        return if (type == null) all else all.filter { it.type == type }
    }

    fun findManufacturerMatch(raw: String?, type: FirearmType? = null): String? {
        val norm = raw?.trim().orEmpty()
        if (norm.isEmpty()) return null
        return entries.firstOrNull { entry ->
            entry.manufacturer.equals(norm, ignoreCase = true) &&
                (type == null || entry.models.any { it.type == type })
        }?.manufacturer
    }

    fun findModelMatch(manufacturer: String, rawModel: String?, type: FirearmType? = null): FirearmModelOption? {
        val norm = rawModel?.trim().orEmpty()
        if (norm.isEmpty()) return null
        return modelsForManufacturer(manufacturer, type).firstOrNull { it.model.equals(norm, ignoreCase = true) }
    }

    fun defaultNickname(manufacturer: String, model: String): String {
        return listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }
}
