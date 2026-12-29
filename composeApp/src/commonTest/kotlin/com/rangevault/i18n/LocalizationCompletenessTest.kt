package com.rangevault.i18n

import com.rangevault.i18n.generated.StringsRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalizationCompletenessTest {

    private val placeholderRegex = Regex("""\{(\d+)\}""")

    @Test
    fun all12LocalesHaveCompleteKeysAndMatchingPlaceholders() {
        val tables = StringsRegistry.allTables
        assertEquals(
            AppLocale.entries.toSet(),
            tables.keys,
            "StringsRegistry.allTables must include all 12 AppLocale entries."
        )

        val enTable = tables.getValue(AppLocale.EN)
        assertTrue(enTable.size >= 900, "Expected at least 900 EN keys, got ${enTable.size}")

        for (locale in AppLocale.entries) {
            val locTable = tables.getValue(locale)
            val missing = enTable.keys - locTable.keys
            val extra = locTable.keys - enTable.keys
            assertTrue(missing.isEmpty(), "[${locale.code}] missing keys: ${missing.take(5)}")
            assertTrue(extra.isEmpty(), "[${locale.code}] extra keys: ${extra.take(5)}")

            for ((key, enVal) in enTable) {
                val locVal = locTable.getValue(key)
                assertTrue(locVal.isNotBlank(), "[${locale.code}] blank translation for '$key'")
                val enPh = placeholderRegex.findAll(enVal).map { it.groupValues[1] }.toSet()
                val locPh = placeholderRegex.findAll(locVal).map { it.groupValues[1] }.toSet()
                assertEquals(
                    enPh,
                    locPh,
                    "[${locale.code}] placeholder mismatch for '$key': expected $enPh, got $locPh"
                )
            }
        }
    }
}
