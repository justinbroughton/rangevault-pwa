package com.rangevault.domain

data class FirearmModelOption(
    val model: String,
    val defaultCaliber: String
)

data class FirearmManufacturerEntry(
    val manufacturer: String,
    val models: List<FirearmModelOption>
)

/**
 * Curated catalog of common firearm manufacturers and models (pistols, rifles, and shotguns)
 * with typical factory calibers. Users can always select "Other / Custom..." for either field.
 */
object FirearmCatalog {

    const val OTHER_OPTION = "Other / Custom..."

    val entries: List<FirearmManufacturerEntry> = listOf(
        FirearmManufacturerEntry(
            manufacturer = "Aero Precision",
            models = listOf(
                FirearmModelOption("M4E1", "5.56 / .223"),
                FirearmModelOption("M5", ".308 Win"),
                FirearmModelOption("EPC-9", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "BCM",
            models = listOf(
                FirearmModelOption("RECCE-16", "5.56 / .223"),
                FirearmModelOption("RECCE-14", "5.56 / .223"),
                FirearmModelOption("MK2", "5.56 / .223")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Benelli",
            models = listOf(
                FirearmModelOption("M4", "12 ga"),
                FirearmModelOption("M2", "12 ga"),
                FirearmModelOption("Super Black Eagle 3", "12 ga"),
                FirearmModelOption("Nova", "12 ga")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Beretta",
            models = listOf(
                FirearmModelOption("92FS", "9mm"),
                FirearmModelOption("92X Performance", "9mm"),
                FirearmModelOption("M9A4", "9mm"),
                FirearmModelOption("APX A1", "9mm"),
                FirearmModelOption("PX4 Storm", "9mm"),
                FirearmModelOption("1301 Tactical", "12 ga"),
                FirearmModelOption("A300 Ultima Patrol", "12 ga")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Bergara",
            models = listOf(
                FirearmModelOption("B-14 HMR", "6.5 Creedmoor"),
                FirearmModelOption("B-14 Ridge", ".308 Win"),
                FirearmModelOption("BMR", ".22 LR")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Browning",
            models = listOf(
                FirearmModelOption("Buck Mark", ".22 LR"),
                FirearmModelOption("Hi-Power", "9mm"),
                FirearmModelOption("Citori", "12 ga")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Canik",
            models = listOf(
                FirearmModelOption("Rival", "9mm"),
                FirearmModelOption("Rival-S", "9mm"),
                FirearmModelOption("Mete SFT", "9mm"),
                FirearmModelOption("Mete MC9", "9mm"),
                FirearmModelOption("TP9SFX", "9mm"),
                FirearmModelOption("TTI Combat", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Colt",
            models = listOf(
                FirearmModelOption("1911 Government", ".45 ACP"),
                FirearmModelOption("Python", ".357 Mag"),
                FirearmModelOption("King Cobra", ".357 Mag"),
                FirearmModelOption("LE6920", "5.56 / .223")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "CZ",
            models = listOf(
                FirearmModelOption("Shadow 2", "9mm"),
                FirearmModelOption("Shadow 2 Compact", "9mm"),
                FirearmModelOption("75 SP-01", "9mm"),
                FirearmModelOption("P-01", "9mm"),
                FirearmModelOption("P-10 C", "9mm"),
                FirearmModelOption("P-10 F", "9mm"),
                FirearmModelOption("P-07", "9mm"),
                FirearmModelOption("P-09", "9mm"),
                FirearmModelOption("Scorpion 3+", "9mm"),
                FirearmModelOption("457", ".22 LR")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Dan Wesson",
            models = listOf(
                FirearmModelOption("DWX", "9mm"),
                FirearmModelOption("DWX Compact", "9mm"),
                FirearmModelOption("Specialist", ".45 ACP"),
                FirearmModelOption("TCP", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Daniel Defense",
            models = listOf(
                FirearmModelOption("DDM4 V7", "5.56 / .223"),
                FirearmModelOption("MK18", "5.56 / .223"),
                FirearmModelOption("DD5 V4", ".308 Win"),
                FirearmModelOption("H9", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "FN",
            models = listOf(
                FirearmModelOption("509 Tactical", "9mm"),
                FirearmModelOption("509 Compact", "9mm"),
                FirearmModelOption("502 Tactical", ".22 LR"),
                FirearmModelOption("510", "10mm"),
                FirearmModelOption("545", ".45 ACP"),
                FirearmModelOption("FNX-45 Tactical", ".45 ACP"),
                FirearmModelOption("Reflex", "9mm"),
                FirearmModelOption("SCAR 16S", "5.56 / .223"),
                FirearmModelOption("SCAR 17S", ".308 Win")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Glock",
            models = listOf(
                FirearmModelOption("17", "9mm"),
                FirearmModelOption("19", "9mm"),
                FirearmModelOption("19X", "9mm"),
                FirearmModelOption("26", "9mm"),
                FirearmModelOption("34", "9mm"),
                FirearmModelOption("43X", "9mm"),
                FirearmModelOption("45", "9mm"),
                FirearmModelOption("47", "9mm"),
                FirearmModelOption("48", "9mm"),
                FirearmModelOption("20", "10mm"),
                FirearmModelOption("21", ".45 ACP"),
                FirearmModelOption("44", ".22 LR")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Heckler & Koch",
            models = listOf(
                FirearmModelOption("VP9", "9mm"),
                FirearmModelOption("VP9L", "9mm"),
                FirearmModelOption("VP9SK", "9mm"),
                FirearmModelOption("CC9", "9mm"),
                FirearmModelOption("P30", "9mm"),
                FirearmModelOption("P30L", "9mm"),
                FirearmModelOption("USP 9", "9mm"),
                FirearmModelOption("USP 45", ".45 ACP"),
                FirearmModelOption("HK45", ".45 ACP"),
                FirearmModelOption("SP5", "9mm"),
                FirearmModelOption("MR556", "5.56 / .223")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Henry",
            models = listOf(
                FirearmModelOption("Big Boy", ".357 Mag"),
                FirearmModelOption("Big Boy X", ".357 Mag"),
                FirearmModelOption("Golden Boy", ".22 LR")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Kimber",
            models = listOf(
                FirearmModelOption("1911 Custom II", ".45 ACP"),
                FirearmModelOption("2K11", "9mm"),
                FirearmModelOption("R7 Mako", "9mm"),
                FirearmModelOption("K6s", ".357 Mag")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Marlin",
            models = listOf(
                FirearmModelOption("1895 SBL", ".45-70"),
                FirearmModelOption("1894", ".357 Mag"),
                FirearmModelOption("336", ".30-30")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Mossberg",
            models = listOf(
                FirearmModelOption("500", "12 ga"),
                FirearmModelOption("590A1", "12 ga"),
                FirearmModelOption("940 Pro Tactical", "12 ga")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Nighthawk Custom",
            models = listOf(
                FirearmModelOption("TRS Comp", "9mm"),
                FirearmModelOption("Sand Hawk", "9mm"),
                FirearmModelOption("President", ".45 ACP")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Remington",
            models = listOf(
                FirearmModelOption("870", "12 ga"),
                FirearmModelOption("700", ".308 Win")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Ruger",
            models = listOf(
                FirearmModelOption("Mark IV", ".22 LR"),
                FirearmModelOption("RXM", "9mm"),
                FirearmModelOption("LCP Max", ".380 ACP"),
                FirearmModelOption("GP100", ".357 Mag"),
                FirearmModelOption("SP101", ".357 Mag"),
                FirearmModelOption("10/22", ".22 LR"),
                FirearmModelOption("PC Carbine", "9mm"),
                FirearmModelOption("AR-556", "5.56 / .223"),
                FirearmModelOption("Precision Rifle", "6.5 Creedmoor")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Shadow Systems",
            models = listOf(
                FirearmModelOption("MR920", "9mm"),
                FirearmModelOption("DR920", "9mm"),
                FirearmModelOption("CR920", "9mm"),
                FirearmModelOption("XR920", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Sig Sauer",
            models = listOf(
                FirearmModelOption("P365", "9mm"),
                FirearmModelOption("P365 XL", "9mm"),
                FirearmModelOption("P365 XMacro", "9mm"),
                FirearmModelOption("P365 Fuse", "9mm"),
                FirearmModelOption("P320", "9mm"),
                FirearmModelOption("P320 XFive Legion", "9mm"),
                FirearmModelOption("P226", "9mm"),
                FirearmModelOption("P229", "9mm"),
                FirearmModelOption("P322", ".22 LR"),
                FirearmModelOption("MPX", "9mm"),
                FirearmModelOption("MCX Spear LT", "5.56 / .223")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Smith & Wesson",
            models = listOf(
                FirearmModelOption("M&P9 M2.0", "9mm"),
                FirearmModelOption("M&P9 Shield Plus", "9mm"),
                FirearmModelOption("M&P9 Metal", "9mm"),
                FirearmModelOption("Bodyguard 2.0", ".380 ACP"),
                FirearmModelOption("M&P22 Compact", ".22 LR"),
                FirearmModelOption("Model 686", ".357 Mag"),
                FirearmModelOption("Model 642", ".38 Special"),
                FirearmModelOption("Model 41", ".22 LR"),
                FirearmModelOption("FPC", "9mm"),
                FirearmModelOption("M&P15", "5.56 / .223")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Springfield Armory",
            models = listOf(
                FirearmModelOption("Echelon", "9mm"),
                FirearmModelOption("Hellcat", "9mm"),
                FirearmModelOption("Hellcat Pro", "9mm"),
                FirearmModelOption("1911 Prodigy", "9mm"),
                FirearmModelOption("1911 Operator", ".45 ACP"),
                FirearmModelOption("XD-M Elite", "9mm"),
                FirearmModelOption("Saint Victor", "5.56 / .223"),
                FirearmModelOption("M1A", ".308 Win")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Staccato",
            models = listOf(
                FirearmModelOption("HD P4", "9mm"),
                FirearmModelOption("HD P4.5", "9mm"),
                FirearmModelOption("P", "9mm"),
                FirearmModelOption("C", "9mm"),
                FirearmModelOption("C2", "9mm"),
                FirearmModelOption("CS", "9mm"),
                FirearmModelOption("XC", "9mm"),
                FirearmModelOption("XL", "9mm")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Taurus",
            models = listOf(
                FirearmModelOption("TX22", ".22 LR"),
                FirearmModelOption("G3c", "9mm"),
                FirearmModelOption("GX4", "9mm"),
                FirearmModelOption("856", ".38 Special")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Tikka",
            models = listOf(
                FirearmModelOption("T3x Lite", ".308 Win"),
                FirearmModelOption("T3x TAC A1", "6.5 Creedmoor"),
                FirearmModelOption("T1x", ".22 LR")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Walther",
            models = listOf(
                FirearmModelOption("PDP", "9mm"),
                FirearmModelOption("PDP Pro", "9mm"),
                FirearmModelOption("PDP F-Series", "9mm"),
                FirearmModelOption("PPQ M2", "9mm"),
                FirearmModelOption("Q5 Match", "9mm"),
                FirearmModelOption("PPK/S", ".380 ACP")
            )
        ),
        FirearmManufacturerEntry(
            manufacturer = "Wilson Combat",
            models = listOf(
                FirearmModelOption("EDC X9", "9mm"),
                FirearmModelOption("SFX9", "9mm"),
                FirearmModelOption("CQB", ".45 ACP")
            )
        )
    )

    val manufacturerNames: List<String> = entries.map { it.manufacturer }

    fun modelsForManufacturer(manufacturer: String): List<FirearmModelOption> {
        val norm = manufacturer.trim()
        if (norm.isEmpty()) return emptyList()
        return entries.firstOrNull { it.manufacturer.equals(norm, ignoreCase = true) }?.models.orEmpty()
    }

    fun findManufacturerMatch(raw: String?): String? {
        val norm = raw?.trim().orEmpty()
        if (norm.isEmpty()) return null
        return entries.firstOrNull { it.manufacturer.equals(norm, ignoreCase = true) }?.manufacturer
    }

    fun findModelMatch(manufacturer: String, rawModel: String?): FirearmModelOption? {
        val norm = rawModel?.trim().orEmpty()
        if (norm.isEmpty()) return null
        return modelsForManufacturer(manufacturer).firstOrNull { it.model.equals(norm, ignoreCase = true) }
    }

    fun defaultNickname(manufacturer: String, model: String): String {
        return listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }
}
