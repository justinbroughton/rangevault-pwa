package com.rangevault.domain

import com.rangevault.model.AmmoCategory
import com.rangevault.platform.PlatformBridge
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class AmmoAiParseRequest(
    val text: String,
    val mode: String,
    val todayIso: String,
    val clientIsPro: Boolean
)

@Serializable
data class AmmoAiItemDto(
    val caliber: String = "9mm",
    val category: String = "PRACTICE",
    val roundsPerBox: Int = 50,
    val boxCount: Int = 1,
    val totalPaid: Double? = null,
    val note: String? = null
)

@Serializable
data class AmmoAiParseResponse(
    val source: String = "RECEIPT",
    val purchaseDate: String? = null,
    val items: List<AmmoAiItemDto> = emptyList(),
    val remainingFreeScans: Int = 0,
    val freeLimit: Int = FREE_AI_AMMO_SCAN_LIMIT,
    val aiScansUsed: Int = 0,
    val isPro: Boolean = false
)

@Serializable
data class AmmoAiReportRequest(
    val text: String,
    val parsedSummary: String,
    val note: String = ""
)

sealed class AmmoAiOutcome {
    data class Success(
        val result: ParsedAmmoResult,
        val remainingFreeScans: Int,
        val aiScansUsed: Int,
        val isPro: Boolean
    ) : AmmoAiOutcome()

    data object ProRequired : AmmoAiOutcome()
    data object AuthRequired : AmmoAiOutcome()
    data object DailyLimitReached : AmmoAiOutcome()
    data class Error(val message: String) : AmmoAiOutcome()
}

/**
 * Pure KMP PII redactor + client wrapper for the optional Gemini Flash-Lite Cloud Function.
 * Strips contact/shipping/payment sections, emails, phones, card numbers, and long tracking IDs
 * on-device before a single byte leaves the phone or browser.
 */
object AmmoAiClient {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val SECTION_DROP_RE = Regex(
        """^(?:contact|bill\s+to|ship\s+to|shipping\s+address|billing\s+address|customer\s+information|terms\s+and\s+policies)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SECTION_KEEP_RE = Regex(
        """^(?:order\s+summary|order\s+items|order\s+date|qty\s+code|items\s+in\s+this\s+shipment|subtotal|shipping|taxes?|total|paid)\b""",
        RegexOption.IGNORE_CASE
    )
    private val PAYMENT_LINE_RE = Regex(
        """^(?:payment|mastercard|visa|amex|american\s+express|discover|paypal|apple\s+pay|google\s+pay)\b""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_RE = Regex("""\b[\w.+-]+@[\w-]+\.[\w.-]+\b""")
    private val PHONE_RE = Regex("""(?:\+?1[-.\s]?)?\(?\d{3}\)?[-.\s]\d{3}[-.\s]\d{4}\b""")
    private val LONG_DIGIT_RE = Regex("""\b\d{10,22}\b""")
    private val CARD_LAST4_RE = Regex("""(?:·|ending\s+in)\s*\d{4}\b""", RegexOption.IGNORE_CASE)
    private val DATE_RE = Regex(
        """\b(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\s+\d{1,2},?\s+\d{4}\b""",
        RegexOption.IGNORE_CASE
    )

    fun redactForAiParse(raw: String, maxChars: Int = 8000): String {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        val out = mutableListOf<String>()
        var inDropSection = false

        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (SECTION_DROP_RE.containsMatchIn(line)) {
                inDropSection = true
                continue
            }
            if (inDropSection) {
                if (SECTION_KEEP_RE.containsMatchIn(line)) {
                    inDropSection = false
                } else {
                    val dateMatch = DATE_RE.find(line)
                    if (dateMatch != null && Regex("""paid|confirmed|order\s+date""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                        out += dateMatch.value
                    }
                    continue
                }
            }
            if (PAYMENT_LINE_RE.containsMatchIn(line)) {
                DATE_RE.find(line)?.let { out += "Paid ${it.value}" }
                continue
            }

            val cleaned = line
                .replace(EMAIL_RE, "[email]")
                .replace(PHONE_RE, "[phone]")
                .replace(CARD_LAST4_RE, "[card]")
                .replace(LONG_DIGIT_RE, "[id]")
                .trim()
            if (cleaned.isNotEmpty()) out += cleaned
        }

        return out.joinToString("\n").take(maxChars)
    }

    fun decodeResponse(rawJson: String, fallbackMode: AmmoScanSource): AmmoAiOutcome {
        val dto = runCatching { json.decodeFromString<AmmoAiParseResponse>(rawJson) }
            .getOrElse { return AmmoAiOutcome.Error("Invalid AI response.") }
        val source = if (dto.source == "BOX_LABEL") AmmoScanSource.BOX_LABEL else fallbackMode
        val items = dto.items.map { item ->
            ParsedAmmoItem(
                caliber = AmmoInventoryEngine.normalizeCaliber(item.caliber),
                category = AmmoCategory.fromKey(item.category),
                roundsPerBox = item.roundsPerBox.coerceIn(1, 50_000),
                boxCount = item.boxCount.coerceIn(1, 999),
                totalPaid = item.totalPaid?.takeIf { it > 0.0 && it.isFinite() },
                note = item.note?.trim()?.take(80)?.takeIf { it.isNotEmpty() },
                detectedCaliber = true,
                detectedCategory = true,
                detectedRounds = true
            )
        }
        return AmmoAiOutcome.Success(
            result = ParsedAmmoResult(
                source = source,
                items = items,
                detectedDate = dto.purchaseDate?.takeIf { Regex("""^\d{4}-\d{2}-\d{2}$""").matches(it) }
            ),
            remainingFreeScans = dto.remainingFreeScans.coerceAtLeast(0),
            aiScansUsed = dto.aiScansUsed.coerceAtLeast(0),
            isPro = dto.isPro
        )
    }

    fun parseWithAi(
        rawText: String,
        mode: AmmoScanSource,
        todayIso: String,
        clientIsPro: Boolean,
        onResult: (AmmoAiOutcome) -> Unit
    ) {
        val redacted = redactForAiParse(rawText)
        if (redacted.isBlank()) {
            onResult(AmmoAiOutcome.Error("No readable text to parse."))
            return
        }
        val reqJson = json.encodeToString(
            AmmoAiParseRequest(
                text = redacted,
                mode = if (mode == AmmoScanSource.BOX_LABEL) "BOX_LABEL" else "RECEIPT",
                todayIso = todayIso,
                clientIsPro = clientIsPro
            )
        )
        PlatformBridge.callParseAmmoAi(
            requestJson = reqJson,
            onSuccess = { body -> onResult(decodeResponse(body, mode)) },
            onError = { code, message ->
                val cleanMsg = message.trim().let { raw ->
                    if (
                        raw.startsWith("{") ||
                        raw.contains("ai_upstream_error", ignoreCase = true) ||
                        raw.contains("ai_unavailable", ignoreCase = true) ||
                        raw.contains("Gemini API error", ignoreCase = true)
                    ) {
                        ""
                    } else {
                        raw.take(160)
                    }
                }
                val outcome = when (code) {
                    401 -> AmmoAiOutcome.AuthRequired
                    402 -> AmmoAiOutcome.ProRequired
                    429 -> AmmoAiOutcome.DailyLimitReached
                    else -> AmmoAiOutcome.Error(cleanMsg)
                }
                onResult(outcome)
            }
        )
    }

    fun reportWrongScan(
        rawText: String,
        parsedSummary: String,
        onDone: (Boolean) -> Unit
    ) {
        val reqJson = json.encodeToString(
            AmmoAiReportRequest(
                text = redactForAiParse(rawText, maxChars = 4000),
                parsedSummary = parsedSummary.take(1000)
            )
        )
        PlatformBridge.callReportAmmoParse(
            requestJson = reqJson,
            onSuccess = { onDone(true) },
            onError = { onDone(false) }
        )
    }
}
