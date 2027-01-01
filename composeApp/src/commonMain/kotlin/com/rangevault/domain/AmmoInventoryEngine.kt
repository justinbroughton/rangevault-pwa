package com.rangevault.domain

import com.rangevault.model.AmmoBucket
import com.rangevault.model.AmmoCategory
import com.rangevault.model.AmmoPurchase
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AmmoScanSource {
    BOX_LABEL,
    RECEIPT
}

data class ParsedAmmoResult(
    val source: AmmoScanSource,
    val items: List<ParsedAmmoItem>,
    val detectedDate: String? = null
)

data class PastSessionMatch(
    val session: Session,
    val entryIndex: Int,
    val firearmName: String,
    val caliber: String,
    val roundsFired: Int,
    val candidateBuckets: List<Pair<String, String>>, // (bucketId, displayLabel)
    val defaultBucketId: String
)

data class RetroactiveDeduction(
    val sessionId: String,
    val entryIndex: Int,
    val bucketId: String
)

/**
 * Result of parsing an ammo box label (via on-device OCR) or pasted order/receipt text.
 */
data class ParsedAmmoItem(
    val caliber: String,
    val category: AmmoCategory,
    val roundsPerBox: Int,
    val boxCount: Int = 1,
    val totalPaid: Double? = null,
    val note: String? = null,
    val rawSnippet: String = "",
    val detectedCaliber: Boolean = false,
    val detectedCategory: Boolean = false,
    val detectedRounds: Boolean = false
) {
    val totalRounds: Int get() = (roundsPerBox.coerceAtLeast(1) * boxCount.coerceAtLeast(1))
}

object AmmoInventoryEngine {
    val SUPPORTED_CALIBERS = listOf(
        "9mm",
        ".45 ACP",
        ".40 S&W",
        "10mm",
        ".380 ACP",
        ".38 Special",
        ".357 Mag",
        "5.56 / .223",
        ".300 BLK",
        ".308 / 7.62x51",
        "7.62x39",
        "6.5 Creedmoor",
        ".22 LR",
        ".22 WMR",
        ".17 HMR",
        "12 ga",
        "20 ga"
    )

    val QUICK_PACK_SIZES = listOf(20, 50, 100, 250, 1000)

    const val MAX_PURCHASE_HISTORY = 25

    fun normalizeCaliber(raw: String): String {
        val t = raw.trim().lowercase()
        return when {
            t.contains("9mm") || t.contains("9 mm") || t.contains("9x19") || t.contains("luger") || t.contains("parabellum") -> "9mm"
            t.contains("45 acp") || t.contains("45 auto") || t.contains(".45") -> ".45 ACP"
            t.contains("40 s&w") || t.contains("40 sw") || t.contains(".40") -> ".40 S&W"
            t.contains("10mm") || t.contains("10 mm") -> "10mm"
            t.contains("380") -> ".380 ACP"
            t.contains("38 special") || t.contains("38 spl") -> ".38 Special"
            t.contains("357") -> ".357 Mag"
            t.contains("5.56") || t.contains("223") || t.contains("m193") || t.contains("m855") -> "5.56 / .223"
            t.contains("300 blk") || t.contains("300 blackout") || t.contains("300 aac") -> ".300 BLK"
            t.contains("6.5 creed") || t.contains("6.5cm") || t.contains("6.5 cm") -> "6.5 Creedmoor"
            t.contains("7.62x39") -> "7.62x39"
            t.contains("308") || t.contains("7.62x51") -> ".308 / 7.62x51"
            t.contains("22 wmr") || t.contains("22 mag") -> ".22 WMR"
            t.contains("17 hmr") -> ".17 HMR"
            t.contains("22 lr") || t.contains("22lr") || t.contains("long rifle") -> ".22 LR"
            t.contains("12 ga") || t.contains("12ga") || t.contains("12 gauge") || t.contains("12-gauge") -> "12 ga"
            t.contains("20 ga") || t.contains("20ga") || t.contains("20 gauge") || t.contains("20-gauge") -> "20 ga"
            raw.isNotBlank() -> raw.trim()
            else -> "9mm"
        }
    }

    fun bucketId(caliber: String, category: AmmoCategory): String {
        val normCal = normalizeCaliber(caliber)
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return "${normCal}__${category.name.lowercase()}"
    }

    fun caliberMatches(firearmCaliber: String, bucketCaliber: String): Boolean {
        val a = firearmCaliber.trim()
        val b = bucketCaliber.trim()
        if (a.equals(b, ignoreCase = true)) return true
        return normalizeCaliber(a).equals(normalizeCaliber(b), ignoreCase = true)
    }

    fun defaultLowThreshold(caliber: String, category: AmmoCategory): Int {
        val norm = normalizeCaliber(caliber)
        return when (category) {
            AmmoCategory.PRACTICE -> when (norm) {
                ".22 LR" -> 1000
                "12 ga", "20 ga" -> 150
                else -> 500
            }
            AmmoCategory.DEFENSE -> 0
            AmmoCategory.SUBSONIC -> 200
            AmmoCategory.MATCH -> 50
            AmmoCategory.TARGET -> 50
            AmmoCategory.HUNTING -> 20
        }
    }

    private fun legacyDefaultLowThreshold(caliber: String, category: AmmoCategory): Int {
        val norm = normalizeCaliber(caliber)
        return when (category) {
            AmmoCategory.PRACTICE -> defaultLowThreshold(norm, category)
            AmmoCategory.DEFENSE -> if (norm == "12 ga" || norm == "20 ga") 25 else 100
            AmmoCategory.SUBSONIC -> 200
            AmmoCategory.MATCH -> 100
            AmmoCategory.TARGET -> 100
            AmmoCategory.HUNTING -> 60
        }
    }

    /**
     * Migrates existing buckets that are still sitting on the previous built-in default
     * threshold (and haven't been customized by the user) to the new category defaults.
     */
    fun migrateLegacyThreshold(bucket: AmmoBucket): AmmoBucket {
        if (bucket.customLowStockThreshold) return bucket
        val legacy = legacyDefaultLowThreshold(bucket.caliber, bucket.category)
        val target = defaultLowThreshold(bucket.caliber, bucket.category)
        if (target != legacy && bucket.lowStockThreshold == legacy) {
            return bucket.copy(
                lowStockThreshold = target,
                dismissedLowStockAt = null
            )
        }
        return bucket
    }

    data class AmmoRotationDue(
        val bucket: AmmoBucket,
        val purchase: AmmoPurchase,
        val ageMonths: Int,
        val thresholdMonths: Int
    )

    fun monthsBetweenIso(olderIso: String, newerIso: String): Int? {
        val oParts = olderIso.trim().take(10).split("-").mapNotNull { it.toIntOrNull() }
        val nParts = newerIso.trim().take(10).split("-").mapNotNull { it.toIntOrNull() }
        if (oParts.size != 3 || nParts.size != 3) return null
        var months = (nParts[0] - oParts[0]) * 12 + (nParts[1] - oParts[1])
        if (nParts[2] < oParts[2]) months -= 1
        return months.coerceAtLeast(0)
    }

    /**
     * Finds the oldest batch still sitting in inventory using FIFO ordering
     * (walking purchases newest-to-oldest until accumulated qty covers [AmmoBucket.roundsRemaining]).
     */
    fun oldestRemainingPurchase(bucket: AmmoBucket): AmmoPurchase? {
        if (bucket.roundsRemaining <= 0 || bucket.purchases.isEmpty()) return null
        val sortedNewestFirst = bucket.purchases
            .filter { it.qty > 0 && it.date.trim().length >= 10 }
            .sortedByDescending { it.date.trim().take(10) }
        if (sortedNewestFirst.isEmpty()) return null
        var acc = 0
        for (p in sortedNewestFirst) {
            acc += p.qty
            if (acc >= bucket.roundsRemaining) {
                return p
            }
        }
        return sortedNewestFirst.last()
    }

    fun rotationDue(bucket: AmmoBucket, todayIso: String): AmmoRotationDue? {
        val threshold = bucket.effectiveRotationMonths
        if (threshold <= 0 || bucket.roundsRemaining <= 0) return null
        val oldest = oldestRemainingPurchase(bucket) ?: return null
        val ageMonths = monthsBetweenIso(oldest.date, todayIso) ?: return null
        if (ageMonths < threshold) return null
        return AmmoRotationDue(
            bucket = bucket,
            purchase = oldest,
            ageMonths = ageMonths,
            thresholdMonths = threshold
        )
    }

    fun shouldShowRotationHomeAlert(bucket: AmmoBucket, todayIso: String): AmmoRotationDue? {
        val due = rotationDue(bucket, todayIso) ?: return null
        if (bucket.dismissedRotationPurchaseId == due.purchase.id) return null
        return due
    }

    /**
     * Adds [qty] rounds to [existing] (or creates a new bucket) and updates weighted-average $/rd
     * when [totalPaid] > 0. Clears any previous low-stock dismissal when restocked above threshold.
     */
    fun applyRestock(
        existing: AmmoBucket?,
        caliber: String,
        category: AmmoCategory,
        qty: Int,
        totalPaid: Double?,
        note: String?,
        purchaseDate: String,
        purchaseId: String,
        nowIso: String,
        lowStockThresholdOverride: Int? = null
    ): AmmoBucket {
        val cleanCal = normalizeCaliber(caliber)
        val safeQty = qty.coerceAtLeast(1)
        val safePaid = totalPaid?.takeIf { it > 0.0 && it.isFinite() }
        val prevRounds = existing?.roundsRemaining?.coerceAtLeast(0) ?: 0
        val nextRounds = (prevRounds + safeQty).coerceAtMost(10_000_000)

        val nextAvgCpr = if (safePaid != null) {
            val prevAvg = existing?.weightedAvgCpr
            if (prevAvg != null && prevAvg >= 0.0 && prevRounds > 0) {
                ((prevRounds * prevAvg) + safePaid) / nextRounds.toDouble()
            } else {
                safePaid / safeQty.toDouble()
            }
        } else {
            existing?.weightedAvgCpr
        }

        val hasOverride = lowStockThresholdOverride != null
        val threshold = lowStockThresholdOverride?.coerceIn(0, 1_000_000)
            ?: existing?.lowStockThreshold
            ?: defaultLowThreshold(cleanCal, category)
        val isCustomThreshold = if (hasOverride) true else (existing?.customLowStockThreshold ?: false)

        val purchase = AmmoPurchase(
            id = purchaseId,
            date = purchaseDate,
            qty = safeQty,
            totalPaid = safePaid?.let { roundCents(it) },
            note = note?.trim()?.take(120)?.takeIf { it.isNotEmpty() }
        )
        val updatedPurchases = (listOf(purchase) + existing?.purchases.orEmpty()).take(MAX_PURCHASE_HISTORY)
        val clearedDismiss = if (nextRounds > threshold) null else existing?.dismissedLowStockAt

        return AmmoBucket(
            id = existing?.id?.takeIf { it.isNotBlank() } ?: bucketId(cleanCal, category),
            caliber = cleanCal,
            category = category,
            roundsRemaining = nextRounds,
            lowStockThreshold = threshold,
            customLowStockThreshold = isCustomThreshold,
            rotationMonths = existing?.rotationMonths,
            weightedAvgCpr = nextAvgCpr?.let { roundFourDecimals(it) },
            purchases = updatedPurchases,
            dismissedLowStockAt = clearedDismiss,
            dismissedRotationPurchaseId = existing?.dismissedRotationPurchaseId,
            updatedAt = nowIso
        )
    }

    /**
     * Removes a single [AmmoPurchase] entry from [bucket] without disturbing other purchases
     * or linked sessions. Subtracts the purchase qty from [AmmoBucket.roundsRemaining] and
     * recalculates [AmmoBucket.weightedAvgCpr] from remaining priced purchases.
     */
    fun removePurchase(
        bucket: AmmoBucket,
        purchaseId: String,
        nowIso: String
    ): AmmoBucket {
        val target = bucket.purchases.firstOrNull { it.id == purchaseId } ?: return bucket
        val remainingPurchases = bucket.purchases.filterNot { it.id == purchaseId }
        val nextRounds = (bucket.roundsRemaining - target.qty.coerceAtLeast(0)).coerceIn(0, 10_000_000)

        val priced = remainingPurchases.filter { it.qty > 0 && it.totalPaid != null && it.totalPaid > 0.0 && it.totalPaid.isFinite() }
        val nextAvgCpr = if (priced.isNotEmpty()) {
            val totalCost = priced.sumOf { it.totalPaid!! }
            val totalQty = priced.sumOf { it.qty }
            if (totalQty > 0) roundFourDecimals(totalCost / totalQty.toDouble()) else null
        } else {
            null
        }

        return bucket.copy(
            roundsRemaining = nextRounds,
            weightedAvgCpr = nextAvgCpr,
            purchases = remainingPurchases,
            dismissedLowStockAt = if (nextRounds > bucket.lowStockThreshold) null else bucket.dismissedLowStockAt,
            updatedAt = nowIso
        )
    }

    /**
     * Computes per-bucket round deltas when transitioning from [oldSession] to [newSession].
     * Negative value = deduct rounds; positive value = restore rounds.
     */
    fun calculateSessionBucketDeltas(oldSession: Session?, newSession: Session?): Map<String, Int> {
        val deltas = mutableMapOf<String, Int>()
        fun addEntries(entries: List<FirearmEntry>?, sign: Int) {
            entries.orEmpty().forEach { entry ->
                val bId = entry.ammoBucketId?.trim().orEmpty()
                val deducted = entry.ammoDeductedRounds.coerceAtLeast(0)
                if (bId.isNotEmpty() && deducted > 0) {
                    deltas[bId] = (deltas[bId] ?: 0) + (deducted * sign)
                }
            }
        }
        // Restore old session's deducted rounds (+), apply new session's deduction (-)
        addEntries(oldSession?.firearmEntries, +1)
        addEntries(newSession?.firearmEntries, -1)
        return deltas.filterValues { it != 0 }
    }

    fun findUnlinkedSessionsForBuckets(
        sessions: List<Session>,
        firearms: List<Firearm>,
        purchaseDate: String,
        savedBuckets: List<Pair<String, AmmoCategory>>,
        existingBucketIds: Set<String> = emptySet()
    ): List<PastSessionMatch> {
        if (purchaseDate.isBlank() || savedBuckets.isEmpty()) return emptyList()
        val firearmMap = firearms.associateBy { it.id }
        val distinctBuckets = savedBuckets
            .map { (cal, cat) -> normalizeCaliber(cal) to cat }
            .distinct()

        val matches = mutableListOf<PastSessionMatch>()
        sessions
            .filter { it.sessionType != SessionType.DRY_FIRE && it.sessionDate.isNotBlank() && it.sessionDate >= purchaseDate }
            .sortedByDescending { it.sessionDate }
            .forEach { session ->
                session.firearmEntries.forEachIndexed { entryIdx, entry ->
                    if (entry.roundsFired <= 0) return@forEachIndexed
                    val linkedId = entry.ammoBucketId?.trim().orEmpty()
                    val isLinkedToLiveBucket = linkedId.isNotEmpty() &&
                        entry.ammoDeductedRounds > 0 &&
                        (existingBucketIds.isEmpty() || linkedId in existingBucketIds)
                    if (isLinkedToLiveBucket) return@forEachIndexed
                    val firearmCal = firearmMap[entry.firearmId]?.caliber?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                    val matching = distinctBuckets.filter { (cal, _) -> caliberMatches(firearmCal, cal) }
                    if (matching.isEmpty()) return@forEachIndexed

                    val candidates = matching.map { (cal, cat) ->
                        val catTitle = cat.name.lowercase().replaceFirstChar { it.uppercase() }
                        bucketId(cal, cat) to "$cal • $catTitle"
                    }
                    val defaultId = matching
                        .firstOrNull { (_, cat) -> cat == AmmoCategory.PRACTICE }
                        ?.let { (cal, cat) -> bucketId(cal, cat) }
                        ?: candidates.first().first
                    val firearmName = entry.firearmNameSnapshot.ifBlank {
                        firearmMap[entry.firearmId]?.name ?: firearmCal
                    }
                    matches += PastSessionMatch(
                        session = session,
                        entryIndex = entryIdx,
                        firearmName = firearmName,
                        caliber = normalizeCaliber(firearmCal),
                        roundsFired = entry.roundsFired,
                        candidateBuckets = candidates,
                        defaultBucketId = defaultId
                    )
                }
            }
        return matches
    }

    fun formatMoney(amount: Double): String {
        val absVal = abs(amount)
        val cents = (absVal * 100.0).roundToInt()
        val whole = cents / 100
        val frac = (cents % 100).toString().padStart(2, '0')
        return "${if (amount < 0) "-" else ""}$$whole.$frac"
    }

    private fun roundCents(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun roundFourDecimals(v: Double): Double = (v * 10_000.0).roundToInt() / 10_000.0
}

/**
 * Pure Kotlin multiplatform parser for:
 *  - On-device OCR text from ammo box front / end flaps (Android ML Kit, iOS Apple Vision)
 *  - Pasted online order / receipt emails (including multi-item Shopify orders like Ammo Hero)
 */
object AmmoLabelParser {

    private val NON_AMMO_KEYWORDS = listOf(
        "shipping insurance",
        "route package protection",
        "package protection",
        "shipping protection",
        "extended warranty",
        "gift card",
        "t-shirt",
        "hoodie",
        "sticker",
        "magazine",
        "red dot",
        "optic"
    )

    private val UPC_RE = Regex("""\b\d{11,14}\b""")
    private val FPS_RE = Regex("""\b(\d{3,4})\s*fps\b""", RegexOption.IGNORE_CASE)
    private val GRAIN_RE = Regex("""\b(\d\s+\d{2}|\d{2,3})\s*(?:gr|grain|grains)\.?\b""", RegexOption.IGNORE_CASE)
    private val BOX_BOILERPLATE_RE = Regex(
        """(?i)(?:\bpowered\s+by\b|\bmade\s+in\s+(?:the\s+)?u\.?\s*s\.?\s*a\.?\b|\bmade\s+in\b|\bu\.?\s*s\.?\s*a\.?\b|\bwarning\s*:.*$|\bsee\s+all\s+warnings.*$|\bcenterfire\b|\bcartridges?\s*/\s*cartouches?\b|\bcartridges?\b|\bcartouches?\b|\bbrass\s+case\b|\bammunition\b|\bfor\s+target\s+shooting\b)""",
    )
    private val PRICE_RE = Regex("""\$\s*(\d{1,5}(?:,\d{3})*\.\d{2})""")
    private val TOTAL_RE = Regex("""\btotal\s*:?\s*(?:usd\s*)?\$\s*(\d{1,5}(?:,\d{3})*\.\d{2})""", RegexOption.IGNORE_CASE)
    private val SUBTOTAL_RE = Regex("""\bsubtotal\b[^\n$]*\$\s*(\d{1,5}(?:,\d{3})*\.\d{2})""", RegexOption.IGNORE_CASE)
    private val SHIPPING_RE = Regex("""\bshipping\s*:?\s*\$\s*(\d{1,5}(?:,\d{3})*\.\d{2})""", RegexOption.IGNORE_CASE)
    private val TAXES_RE = Regex("""\btax(?:es)?\s*:?\s*\$\s*(\d{1,5}(?:,\d{3})*\.\d{2})""", RegexOption.IGNORE_CASE)
    private val MULTIPLIER_RE = Regex("""[×xX]\s*(\d{1,3})\s*$""")
    private val INLINE_MULTIPLIER_RE = Regex("""(?:\s|^)[×xX]\s*(\d{1,3})(?:\s|$)""")
    private val EXPLICIT_QTY_RE = Regex(
        """\b(\d{1,2}(?:,\d{3})+|\d{1,5})\s*(?:rd|rds|round|rounds|cartridge|cartridges|shells?|ct|count|pack)\b""",
        RegexOption.IGNORE_CASE
    )
    private val LABEL_QTY_RE = Regex(
        """\b(?:quantity|qty|count)\s*[:#]?\s*(\d{1,2}(?:,\d{3})+|\d{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val PACK_SIZE_TOKEN =
        """(?:10|15|20|25|30|40|50|60|100|150|200|250|300|350|400|450|500|600|750|800|900|1,?000|1,?200|1,?500|2,?000|2,?500|3,?000|4,?000|5,?000|6,?000|7,?500|8,?000|10,?000)"""
    private val STANDALONE_PACK_RE = Regex("""^\s*(?:(?:[1-9]|$PACK_SIZE_TOKEN)\s+)*($PACK_SIZE_TOKEN)\s*$""")
    private val TRAILING_PACK_AFTER_SHORT_TAIL_RE = Regex(
        """^(?:[a-z]{1,8}\s+)+($PACK_SIZE_TOKEN)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val VALID_PACK_SIZES = setOf(
        5, 10, 15, 20, 25, 30, 40, 50, 60, 100, 150, 200, 250, 300, 350, 400, 450, 500,
        600, 750, 800, 900, 1000, 1200, 1500, 2000, 2500, 3000, 4000, 5000, 6000, 7500, 8000, 10000
    )

    private val RECEIPT_SIGNAL_RE = Regex(
        """(?im)(?:\b(?:order\s+summary|items\s+in\s+this\s+shipment|this\s+shipment\s+included|leave\s+review\s+with\s+shop|subtotal|invoice|receipt|shopify|ship\s+to|billing\s+address|shipping\s+address|order\s*(?:#|number|no\.?)?\s*\d{4,}|delivered\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|taxes?\s*:?\s*\$|shipping\s*:?\s*(?:\$|free)|total\s*:?\s*(?:usd\s*)?\$|qty\s*:?\s*\d))""",
    )
    private val TABLE_HEADER_RE = Regex("""^(?:item\s*#?|sku|product)\b.*\bdescription\b.*\bqty\b""", RegexOption.IGNORE_CASE)
    private val TRAILING_TABLE_QTY_RE = Regex("""^(.*?)\s{2,}(\d{1,3})\s*$""")
    private val PACK_THEN_QTY_ROUNDS_RE = Regex(
        """\b($PACK_SIZE_TOKEN)\s+(\d{1,2})\s+(?:rd|rds|round|rounds)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses either a single ammo box label OCR dump or a multi-line order/receipt.
     * Always returns at least 1 item when [rawText] contains non-blank text (falling back to editable defaults).
     */
    fun parse(rawText: String): List<ParsedAmmoItem> = parseWithSource(rawText).items

    private val ISO_DATE_RE = Regex("""\b(20\d{2})-(0?[1-9]|1[0-2])-(0?[1-9]|[12]\d|3[01])\b""")
    private val US_SLASH_DATE_RE = Regex("""\b(0?[1-9]|1[0-2])/(0?[1-9]|[12]\d|3[01])/(20\d{2}|\d{2})\b""")
    private val MONTH_MAP = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12
    )
    private val MONTH_NAME_DATE_RE = Regex(
        """\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?:\s*,?\s*(20\d{2}))?\b""",
        RegexOption.IGNORE_CASE
    )
    private val DAY_MONTH_DATE_RE = Regex(
        """\b(\d{1,2})\s+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?(?:\s*,?\s*(20\d{2}))?\b""",
        RegexOption.IGNORE_CASE
    )

    private fun isValidCalendarDate(year: Int, month: Int, day: Int): Boolean {
        if (year !in 2000..2100 || month !in 1..12 || day < 1) return false
        val maxDay = when (month) {
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return day <= maxDay
    }

    private fun formatIsoDate(year: Int, month: Int, day: Int): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    /**
     * Extracts a purchase/delivery date from receipt or order OCR/PDF text as ISO `YYYY-MM-DD`.
     * Never returns a future date beyond [todayIso]. When a month/day omits the year (e.g., "Nov 30"),
     * uses [todayIso]'s year (or previous year if that would fall in the future).
     */
    fun detectPurchaseDate(rawText: String, todayIso: String): String? {
        val todayParts = todayIso.split("-")
        val todayYear = todayParts.getOrNull(0)?.toIntOrNull() ?: return null
        val cleaned = rawText.replace("\r\n", "\n").replace("\r", "\n")

        ISO_DATE_RE.find(cleaned)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            val d = m.groupValues[3].toIntOrNull() ?: return@let
            if (isValidCalendarDate(y, mo, d)) {
                val iso = formatIsoDate(y, mo, d)
                if (iso <= todayIso) return iso
            }
        }

        US_SLASH_DATE_RE.find(cleaned)?.let { m ->
            val mo = m.groupValues[1].toIntOrNull() ?: return@let
            val d = m.groupValues[2].toIntOrNull() ?: return@let
            val rawY = m.groupValues[3].toIntOrNull() ?: return@let
            val y = if (rawY < 100) 2000 + rawY else rawY
            if (isValidCalendarDate(y, mo, d)) {
                val iso = formatIsoDate(y, mo, d)
                if (iso <= todayIso) return iso
            }
        }

        val monthMatch = MONTH_NAME_DATE_RE.find(cleaned)
        if (monthMatch != null) {
            val mo = MONTH_MAP[monthMatch.groupValues[1].lowercase()]
            val d = monthMatch.groupValues[2].toIntOrNull()
            val explicitY = monthMatch.groupValues[3].toIntOrNull()
            if (mo != null && d != null) {
                var y = explicitY ?: todayYear
                if (isValidCalendarDate(y, mo, d)) {
                    var iso = formatIsoDate(y, mo, d)
                    if (explicitY == null && iso > todayIso) {
                        y -= 1
                        if (isValidCalendarDate(y, mo, d)) iso = formatIsoDate(y, mo, d)
                    }
                    if (iso <= todayIso) return iso
                }
            }
        }

        val dayMonthMatch = DAY_MONTH_DATE_RE.find(cleaned)
        if (dayMonthMatch != null) {
            val d = dayMonthMatch.groupValues[1].toIntOrNull()
            val mo = MONTH_MAP[dayMonthMatch.groupValues[2].lowercase()]
            val explicitY = dayMonthMatch.groupValues[3].toIntOrNull()
            if (mo != null && d != null) {
                var y = explicitY ?: todayYear
                if (isValidCalendarDate(y, mo, d)) {
                    var iso = formatIsoDate(y, mo, d)
                    if (explicitY == null && iso > todayIso) {
                        y -= 1
                        if (isValidCalendarDate(y, mo, d)) iso = formatIsoDate(y, mo, d)
                    }
                    if (iso <= todayIso) return iso
                }
            }
        }

        return null
    }

    /**
     * Explicit receipt / order parse (never guesses box vs receipt).
     */
    fun parseReceipt(rawText: String, todayIso: String? = null): ParsedAmmoResult {
        val cleaned = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (cleaned.isEmpty()) return ParsedAmmoResult(AmmoScanSource.RECEIPT, emptyList())
        val items = parseOrderSummary(cleaned).ifEmpty { listOf(parseSingleLabel(cleaned)) }
        val detectedDate = todayIso?.let { detectPurchaseDate(cleaned, it) }
        return ParsedAmmoResult(AmmoScanSource.RECEIPT, items, detectedDate)
    }

    /**
     * Explicit single ammo box label parse (never guesses box vs receipt).
     */
    fun parseBoxLabel(rawText: String): ParsedAmmoResult {
        val cleaned = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (cleaned.isEmpty()) return ParsedAmmoResult(AmmoScanSource.BOX_LABEL, emptyList())
        return ParsedAmmoResult(AmmoScanSource.BOX_LABEL, listOf(parseSingleLabel(cleaned)))
    }

    /**
     * Same as [parse], plus classifies the input as [AmmoScanSource.RECEIPT] vs [AmmoScanSource.BOX_LABEL]
     * so the UI can show a consistent Receipt Review checklist for 1+ item receipts or the Box/Manual stepper for box labels.
     */
    fun parseWithSource(rawText: String): ParsedAmmoResult {
        val cleaned = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (cleaned.isEmpty()) return ParsedAmmoResult(AmmoScanSource.BOX_LABEL, emptyList())

        // Try structured Shopify / multi-item order parsing first (e.g., Ammo Hero order summary)
        val orderItems = parseOrderSummary(cleaned)
        if (orderItems.isNotEmpty()) {
            val isReceipt = orderItems.size > 1 ||
                RECEIPT_SIGNAL_RE.containsMatchIn(cleaned) ||
                cleaned.lines().any { MULTIPLIER_RE.containsMatchIn(it) || INLINE_MULTIPLIER_RE.containsMatchIn(it) }
            val source = if (isReceipt) AmmoScanSource.RECEIPT else AmmoScanSource.BOX_LABEL
            return ParsedAmmoResult(source, orderItems)
        }

        // Fallback: single box label OCR text
        return ParsedAmmoResult(AmmoScanSource.BOX_LABEL, listOf(parseSingleLabel(cleaned)))
    }

    private fun parseOrderSummary(text: String): List<ParsedAmmoItem> {
        // Focus on the Order Summary / shipment items section if present (prevents picking up headers/footers/URLs)
        val summaryStart = Regex("""(?im)^\s*order\s+summary\s*$""").find(text)?.range?.last?.plus(1)
            ?: Regex("""(?im)^\s*items\s+in\s+this\s+shipment\s*$""").find(text)?.range?.last?.plus(1)
            ?: Regex("""(?im)this\s+shipment\s+included[^\n]*""").find(text)?.range?.last?.plus(1)
            ?: Regex("""(?im)leave\s+review\s+with(?:\s+shop)?[^\n]*""").findAll(text).lastOrNull()?.range?.last?.plus(1)
            ?: 0
        val scopedText = text.substring(summaryStart)
        val endMatch = Regex("""(?im)^\s*(?:customer\s+information|shipping\s+address|billing\s+address|contact\b|ship\s+to\b|payment\b|if\s+you\s+have\s+any\s+questions|thank\s+you\s+for\s+your\s+business)""").find(scopedText)
        val body = if (endMatch != null) scopedText.substring(0, endMatch.range.first) else scopedText

        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.all { ch -> ch == '-' || ch == '*' } }
        val hasPriceOrMultiplier = lines.any { MULTIPLIER_RE.containsMatchIn(it) || INLINE_MULTIPLIER_RE.containsMatchIn(it) || PRICE_RE.containsMatchIn(it) }
        if (!hasPriceOrMultiplier && lines.size < 2) {
            return emptyList()
        }

        // Parse summary totals for proportional tax/shipping allocation across ammo items
        val fullTotal = TOTAL_RE.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val shipping = SHIPPING_RE.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
        val taxes = TAXES_RE.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0

        // Stop scanning line items once we hit Subtotal/Shipping/Taxes/Total
        val hasQtyTableHeader = lines.any { TABLE_HEADER_RE.containsMatchIn(it) }
        val itemLines = mutableListOf<String>()
        val trailingPrices = mutableListOf<Double>()
        var hitTotals = false
        for (line in lines) {
            if (!hitTotals &&
                Regex("""^(?:subtotal|shipping|taxes?|total)\b""", RegexOption.IGNORE_CASE).containsMatchIn(line) &&
                !Regex("""shipping\s+insurance|shipping\s+items|shipping\s+not\s+required""", RegexOption.IGNORE_CASE).containsMatchIn(line)
            ) {
                hitTotals = true
                continue
            }
            if (hitTotals) {
                if (Regex("""^\$\s*\d{1,5}(?:,\d{3})*\.\d{2}$""").matches(line)) {
                    PRICE_RE.find(line)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.let { trailingPrices += it }
                }
                continue
            }
            if (Regex("""^(?:shipping\s+items|shipping\s+not\s+required\s+items|standard\s+shipping)\b""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                continue
            }
            if (TABLE_HEADER_RE.containsMatchIn(line)) {
                continue
            }
            itemLines += line
        }

        val blocks = mutableListOf<List<String>>()
        val tableQtyByBlock = mutableMapOf<Int, Int>()
        val rawStandaloneQty = if (hasQtyTableHeader) {
            itemLines.lastOrNull()?.trim()?.toIntOrNull()?.takeIf { it in 1..99 }
        } else null
        val cleanedItemLines = itemLines.filterNot { Regex("""^[1-9]$""").matches(it) }
        val priceLineIndices = cleanedItemLines.withIndex().filter { PRICE_RE.containsMatchIn(it.value) }.map { it.index }
        val firstPriceIdx = priceLineIndices.firstOrNull()
        val firstPriceLine = firstPriceIdx?.let { cleanedItemLines[it] }
        // Detect Shopify mobile screenshot layout where `$price` sits on the FIRST line of each item
        // (even if thumbnail quantity badges like "1" appear right above the first price line!).
        val priceStartsItem = firstPriceLine != null &&
            detectCaliber(firstPriceLine).second &&
            !PRICE_RE.matches(firstPriceLine.trim()) &&
            firstPriceIdx + 1 < cleanedItemLines.size &&
            !PRICE_RE.containsMatchIn(cleanedItemLines[firstPriceIdx + 1])

        if (priceLineIndices.isEmpty() && hasQtyTableHeader) {
            // ShipStation / AE Ammo shipping notice table (Item # | Description | Qty, no prices).
            // Strip any trailing Qty-column integer from reconstructed rows so "1000  2" + "Rounds"
            // does NOT get misread as "2 Rounds"!
            val sanitized = mutableListOf<String>()
            var detectedQty: Int? = rawStandaloneQty
            for (line in cleanedItemLines) {
                val m = TRAILING_TABLE_QTY_RE.matchEntire(line)
                val q = m?.groupValues?.get(2)?.toIntOrNull()
                if (m != null && q != null && q in 1..99 && !GRAIN_RE.containsMatchIn(m.groupValues[2])) {
                    sanitized += m.groupValues[1].trim()
                    detectedQty = q
                } else {
                    sanitized += line
                }
            }
            if (sanitized.any { detectCaliber(it).second }) {
                tableQtyByBlock[blocks.size] = detectedQty ?: 1
                blocks += sanitized
            }
        } else if (priceLineIndices.isEmpty()) {
            // Column-separated OCR fallback (all descriptions first, all `$prices` grouped at bottom):
            // split right after each standalone pack size (e.g., "1000", "50").
            val current = mutableListOf<String>()
            for (line in cleanedItemLines) {
                current += line
                if (STANDALONE_PACK_RE.matches(line) && current.any { detectCaliber(it).second }) {
                    blocks += current.toList()
                    current.clear()
                }
            }
            if (current.isNotEmpty() && current.any { detectCaliber(it).second }) {
                blocks += current.toList()
            }
        } else if (priceLineIndices.size == 1) {
            // Single-price order (e.g., Gmail screenshot where `$price` is vertically centered next
            // to the middle of a wrapped description): keep all item lines together as one block.
            blocks += cleanedItemLines
        } else if (priceStartsItem && firstPriceIdx == 0) {
            // Shopify mobile screenshot layout: `$price` sits on the FIRST line of every item.
            val current = mutableListOf<String>()
            for (line in cleanedItemLines) {
                if (PRICE_RE.containsMatchIn(line) && current.isNotEmpty()) {
                    blocks += current.toList()
                    current.clear()
                }
                current += line
            }
            if (current.isNotEmpty()) {
                blocks += current.toList()
            }
        } else if (priceStartsItem && firstPriceIdx > 0) {
            // Vertically centered multi-item email layout: description lines wrap above AND below
            // `$price`. Wait until a block has seen a `$price`, then close it on its trailing pack size.
            val current = mutableListOf<String>()
            var blockHasPrice = false
            for (line in cleanedItemLines) {
                if (PRICE_RE.containsMatchIn(line) && blockHasPrice) {
                    // Safety fallback if the previous item lacked a standalone pack-size line.
                    blocks += current.toList()
                    current.clear()
                    blockHasPrice = false
                }
                current += line
                if (PRICE_RE.containsMatchIn(line)) {
                    blockHasPrice = true
                } else if (blockHasPrice && (STANDALONE_PACK_RE.matches(line) || LABEL_QTY_RE.containsMatchIn(line))) {
                    blocks += current.toList()
                    current.clear()
                    blockHasPrice = false
                }
            }
            if (current.isNotEmpty()) {
                blocks += current.toList()
            }
        } else {
            // Standard layout (email confirmation or same-line receipt row): `$price` closes each item block.
            // If the line immediately after `$price` is a standalone pack size (e.g., Ammo Hero puts "2000"
            // on the row right below "124Gr FMJ Ammunition 1150 FPS × 1  $619.89"), attach it before closing.
            val current = mutableListOf<String>()
            var i = 0
            while (i < cleanedItemLines.size) {
                val line = cleanedItemLines[i]
                current += line
                if (PRICE_RE.containsMatchIn(line)) {
                    if (i + 1 < cleanedItemLines.size &&
                        (STANDALONE_PACK_RE.matches(cleanedItemLines[i + 1]) ||
                            TRAILING_PACK_AFTER_SHORT_TAIL_RE.matches(cleanedItemLines[i + 1]) ||
                            LABEL_QTY_RE.containsMatchIn(cleanedItemLines[i + 1]))
                    ) {
                        i++
                        current += cleanedItemLines[i]
                    } else if (i + 2 < cleanedItemLines.size) {
                        // Handle wrapped 1-word tail (e.g., "FPS") sitting between "$price" and standalone pack size ("1000")
                        val mid = cleanedItemLines[i + 1]
                        val after = cleanedItemLines[i + 2]
                        val midLooksLikeTail = mid.length <= 24 &&
                            !detectCaliber(mid).second &&
                            !PRICE_RE.containsMatchIn(mid) &&
                            NON_AMMO_KEYWORDS.none { mid.lowercase().contains(it) }
                        if (midLooksLikeTail &&
                            (STANDALONE_PACK_RE.matches(after) ||
                                TRAILING_PACK_AFTER_SHORT_TAIL_RE.matches(after) ||
                                LABEL_QTY_RE.containsMatchIn(after))
                        ) {
                            current += mid
                            current += after
                            i += 2
                        }
                    }
                    blocks += current.toList()
                    current.clear()
                }
                i++
            }
            if (current.isNotEmpty() && current.any { MULTIPLIER_RE.containsMatchIn(it) || INLINE_MULTIPLIER_RE.containsMatchIn(it) }) {
                blocks += current.toList()
            }
        }

        if (blocks.isEmpty()) return emptyList()

        data class RawOrderItem(val item: ParsedAmmoItem, val linePrice: Double?)
        val rawParsed = mutableListOf<RawOrderItem>()
        blocks.forEachIndexed { idx, block ->
            val joined = block.joinToString(" ")
            val lower = joined.lowercase()
            if (NON_AMMO_KEYWORDS.any { lower.contains(it) }) return@forEachIndexed
            val (caliber, hasCal) = detectCaliber(joined)
            if (!hasCal) return@forEachIndexed

            val (category, hasCat) = detectCategory(joined, caliber)
            val multiplier = tableQtyByBlock[idx]
                ?: block.firstNotNullOfOrNull { line ->
                    MULTIPLIER_RE.find(line)?.groupValues?.get(1)?.toIntOrNull()
                        ?: INLINE_MULTIPLIER_RE.find(line)?.groupValues?.get(1)?.toIntOrNull()
                }
                ?: PACK_THEN_QTY_ROUNDS_RE.find(joined)?.groupValues?.get(2)?.toIntOrNull()
                ?: 1
            val labelQtyRoundCount = block.reversed().firstNotNullOfOrNull { line ->
                LABEL_QTY_RE.find(line)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()?.takeIf { it in 10..50_000 }
            }
            val variantQty = labelQtyRoundCount
                ?: block.reversed().firstNotNullOfOrNull { line ->
                    STANDALONE_PACK_RE.find(line)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
                        ?: TRAILING_PACK_AFTER_SHORT_TAIL_RE.find(line)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
                }
                ?: detectRoundCount(stripUpcs(joined))
            val roundsPerBox = variantQty ?: 50
            val linePrice = block.reversed().firstNotNullOfOrNull { line ->
                PRICE_RE.find(line)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            } ?: if (priceLineIndices.isEmpty() && idx < trailingPrices.size) trailingPrices[idx] else null
            val noteCandidates = block.filter { line ->
                val trimmed = line.trim()
                val alnumCount = trimmed.count { it.isLetterOrDigit() }
                !STANDALONE_PACK_RE.matches(line) &&
                    !LABEL_QTY_RE.containsMatchIn(line) &&
                    !PRICE_RE.matches(line) &&
                    !Regex("""^\d{1,5}$""").matches(trimmed) &&
                    !Regex("""^[A-Z0-9]+-[A-Z0-9-]+$""").matches(trimmed) &&
                    alnumCount >= 6 &&
                    !trimmed.contains('{') &&
                    !trimmed.contains('}')
            }
            val grainOrCalRe = Regex("""\b\d{2,3}\s*(?:gr|grain)\b""", RegexOption.IGNORE_CASE)
            val note = buildShortNote(
                noteCandidates.firstOrNull { detectCaliber(it) != null || grainOrCalRe.containsMatchIn(it) }
                    ?: noteCandidates.firstOrNull()
                    ?: joined
            )

            rawParsed += RawOrderItem(
                item = ParsedAmmoItem(
                    caliber = caliber,
                    category = category,
                    roundsPerBox = roundsPerBox,
                    boxCount = multiplier.coerceAtLeast(1),
                    totalPaid = linePrice,
                    note = note,
                    rawSnippet = stripUpcs(joined).take(120),
                    detectedCaliber = true,
                    detectedCategory = hasCat,
                    detectedRounds = variantQty != null
                ),
                linePrice = linePrice
            )
        }

        if (rawParsed.isEmpty()) return emptyList()

        // Allocate taxes + shipping proportionally onto ammo line prices so $/rd reflects landed cost
        val ammoSubtotal = rawParsed.sumOf { it.linePrice ?: 0.0 }
        val extraFees = taxes + shipping
        return rawParsed.map { entry ->
            val lp = entry.linePrice
            val landedPaid = when {
                lp != null && ammoSubtotal > 0.0 && extraFees > 0.0 ->
                    lp + extraFees * (lp / ammoSubtotal)
                lp != null -> lp
                fullTotal != null && rawParsed.size == 1 -> fullTotal
                else -> null
            }
            entry.item.copy(totalPaid = landedPaid)
        }
    }

    fun parseSingleLabel(rawText: String): ParsedAmmoItem {
        val noUpc = stripUpcs(rawText)
        val (caliber, hasCal) = detectCaliber(noUpc)
        val (category, hasCat) = detectCategory(noUpc, caliber)
        val qty = detectRoundCount(noUpc)
        val total = TOTAL_RE.find(noUpc)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            ?: SUBTOTAL_RE.find(noUpc)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            ?: PRICE_RE.find(noUpc)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val note = buildShortNote(noUpc)

        return ParsedAmmoItem(
            caliber = caliber,
            category = category,
            roundsPerBox = qty ?: 50,
            boxCount = 1,
            totalPaid = total,
            note = note,
            rawSnippet = noUpc.replace("\n", " ").replace(Regex("\\s+"), " ").trim().take(120),
            detectedCaliber = hasCal,
            detectedCategory = hasCat,
            detectedRounds = qty != null
        )
    }

    private fun stripUpcs(text: String): String = UPC_RE.replace(text, " ")

    private fun detectCaliber(text: String): Pair<String, Boolean> {
        val t = text.lowercase()
        return when {
            Regex("""\b300\s*(?:aac|blk|blackout)\b""").containsMatchIn(t) -> ".300 BLK" to true
            Regex("""\b6\.5\s*(?:creedmoor|cm)\b""").containsMatchIn(t) -> "6.5 Creedmoor" to true
            Regex("""\b7\.62\s*x\s*39\b""").containsMatchIn(t) -> "7.62x39" to true
            Regex("""\b(?:7\.62\s*x\s*51|\.308\b|\b308\s*win)""").containsMatchIn(t) -> ".308 / 7.62x51" to true
            Regex("""\b(?:5\.56|223\s*rem|\.223|m193|m855)\b""").containsMatchIn(t) -> "5.56 / .223" to true
            Regex("""\b(?:12\s*-?\s*(?:ga|gauge))\b""").containsMatchIn(t) -> "12 ga" to true
            Regex("""\b(?:20\s*-?\s*(?:ga|gauge))\b""").containsMatchIn(t) -> "20 ga" to true
            Regex("""\b(?:22\s*(?:wmr|mag|magnum))\b""").containsMatchIn(t) -> ".22 WMR" to true
            Regex("""\b(?:17\s*hmr)\b""").containsMatchIn(t) -> ".17 HMR" to true
            Regex("""\b(?:22\s*lr|22lr|22\s*long\s*rifle)\b""").containsMatchIn(t) -> ".22 LR" to true
            Regex("""\b(?:380\s*(?:acp|auto)?|\.380)\b""").containsMatchIn(t) -> ".380 ACP" to true
            Regex("""\b(?:357\s*(?:mag|magnum)?|\.357)\b""").containsMatchIn(t) -> ".357 Mag" to true
            Regex("""\b(?:38\s*(?:spl|special)|\.38\s*(?:spl|special))\b""").containsMatchIn(t) -> ".38 Special" to true
            Regex("""\b(?:45\s*(?:acp|auto)|\.45\s*(?:acp|auto)?)\b""").containsMatchIn(t) -> ".45 ACP" to true
            Regex("""\b(?:40\s*(?:s&w|sw)|\.40\s*(?:s&w|sw)?)\b""").containsMatchIn(t) -> ".40 S&W" to true
            Regex("""\b10\s*mm\b""").containsMatchIn(t) -> "10mm" to true
            Regex("""\b(?:9\s*mm|9\s*x\s*19|luger|parabellum)\b""").containsMatchIn(t) -> "9mm" to true
            else -> "9mm" to false
        }
    }

    private fun detectCategory(text: String, caliber: String): Pair<AmmoCategory, Boolean> {
        val t = text.lowercase()
        val fps = FPS_RE.find(t)?.groupValues?.get(1)?.toIntOrNull()
        val grain = GRAIN_RE.find(t)?.groupValues?.get(1)?.replace(Regex("\\s+"), "")?.toIntOrNull()

        return when {
            // Defense loads (check before FMJ/subsonic since e.g. 147gr HST is Defense)
            Regex("""\b(?:jhp|gdhp|hst|gold\s*dot|critical\s*duty|critical\s*defense|flexlock|xtp|hollow[\s-]*point|self[- ]?defense|personal\s*defense|00\s*buck|#00\s*buck|buckshot)\b""")
                .containsMatchIn(t) -> AmmoCategory.DEFENSE to true

            // Subsonic / suppressor / quiet loads
            Regex("""\b(?:subsonic|suppressor|quiet)\b""").containsMatchIn(t) ||
                (caliber == "9mm" && grain != null && grain >= 147 && (fps == null || fps <= 1050)) ||
                (caliber == ".300 BLK" && grain != null && grain >= 190) ->
                AmmoCategory.SUBSONIC to true

            // Precision / Match
            Regex("""\b(?:match|bthp|otm|gold\s*medal|smk|sierra\s*matchking)\b""").containsMatchIn(t) ->
                AmmoCategory.MATCH to true

            // Shotgun target / clay loads
            Regex("""(?:#?\s*7\.5|#\s*8\b|#\s*9\b|\bclay|\btrap|\bskeet|\btop\s*gun|\btarget\s*load)""").containsMatchIn(t) ->
                AmmoCategory.TARGET to true

            // Hunting
            Regex("""\b(?:hunting|soft\s*point|\bsp\b|slug|rifled\s*slug|gameking|core[- ]?lokt|bonded\s*sp|sst|tsx)\b""").containsMatchIn(t) ->
                AmmoCategory.HUNTING to true

            // Practice / range / FMJ
            Regex("""\b(?:fmj|fmjbt|tmj|m193|m855|range\s*dynamics|shooting\s*dynamics|umc|blaze?r|full\s*metal\s*jacket|range|practice|plinking)\b""").containsMatchIn(t) ->
                AmmoCategory.PRACTICE to true

            else -> AmmoCategory.PRACTICE to false
        }
    }

    private fun detectRoundCount(text: String): Int? {
        // Guard against OCR merging a Qty column between a pack size and "Rounds"
        // (e.g., "... 1000  2 Rounds Free Shipping" -> 1000 rounds/box, NOT 2!)
        PACK_THEN_QTY_ROUNDS_RE.find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()?.let { n ->
            return n
        }
        // Explicit "Quantity: 4000" / "Qty: 4,000" when value represents total rounds (>= 10)
        LABEL_QTY_RE.find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()?.let { n ->
            if (n in 10..50_000) return n
        }
        EXPLICIT_QTY_RE.find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()?.let { n ->
            if (n in 1..50_000) return n
        }
        // Look for a standalone valid box/case count (e.g., "50" on an end flap) that isn't grain or fps
        val scrubbed = FPS_RE.replace(GRAIN_RE.replace(text, " "), " ")
        for (match in Regex("""\b(\d{2,5}(?:,\d{3})?)\b""").findAll(scrubbed)) {
            val n = match.groupValues[1].replace(",", "").toIntOrNull() ?: continue
            if (n in VALID_PACK_SIZES && n != 115 && n != 124 && n != 135 && n != 147 && n != 230) {
                return n
            }
        }
        return null
    }

    private fun normalizeOcrGrains(text: String): String =
        GRAIN_RE.replace(text) { match ->
            val digits = match.groupValues[1].replace(Regex("\\s+"), "")
            "${digits}gr"
        }

    private fun buildShortNote(text: String): String? {
        val cleaned = normalizeOcrGrains(stripUpcs(text))
            .replace(MULTIPLIER_RE, "")
            .replace(PRICE_RE, "")
            .replace(BOX_BOILERPLATE_RE, " ")
            .replace(Regex("""^[1-9]\s+"""), "")
            .replace(Regex("""\b\d{3,4}\s*fps\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('-', '•', '|', ',')
        return cleaned.take(64).takeIf { it.isNotBlank() }
    }
}
