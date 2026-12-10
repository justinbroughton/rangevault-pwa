package com.rangevault.csv

import com.rangevault.model.Firearm
import com.rangevault.model.SessionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CsvEngineTest {

    @Test
    fun parseCsvHandlesQuotedCommasEscapedQuotesAndBom() {
        val csv = "\uFEFFdate,firearm,notes\r\n2026-12-01,\"Staccato HD P4\",\"10-shot group, \"\"tight\"\"\"\r\n"
        val parsed = CsvEngine.parseCsv(csv)
        assertEquals(listOf("date", "firearm", "notes"), parsed.headers)
        assertEquals(1, parsed.rows.size)
        assertEquals("Staccato HD P4", parsed.rows[0][1])
        assertEquals("10-shot group, \"tight\"", parsed.rows[0][2])
    }

    @Test
    fun groupsConsecutiveRowsIntoUnifiedSessionAndDeduplicatesViaImportHash() {
        val template = CsvEngine.generateTemplateCsv()
        val parsed = CsvEngine.parseCsv(template)
        val mapping = CsvEngine.autoMapHeaders(parsed.headers)

        val existingFirearms = listOf(
            Firearm(id = "staccato-hd-p4", name = "Staccato HD P4"),
            Firearm(id = "hk-vp9", name = "HK VP9")
        )

        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = mapping,
            existingFirearms = existingFirearms,
            existingImportHashes = emptySet(),
            createMissingFirearms = true
        )

        // Template has 4 rows: first 3 share (2026-12-01, LIVE_FIRE, Indoor Tactical Range) -> 1 unified session,
        // 4th row is (2026-12-04, DRY_FIRE, Home) -> 2nd session.
        assertEquals(2, preview.sessions.size)
        assertEquals(2, preview.newSessionCount)
        assertEquals(0, preview.duplicateCount)
        assertEquals(250, preview.totalNewRounds)

        val firstSession = preview.sessions[0].session
        assertEquals(2, firstSession.firearmEntries.size)
        assertEquals(2, firstSession.firearmEntries[0].drills.size)
        assertEquals(150, firstSession.firearmEntries[0].roundsFired)
        assertEquals(100, firstSession.firearmEntries[1].roundsFired)
        assertEquals(250, firstSession.totalRounds)

        // Sig Sauer P365 wasn't in existingFirearms -> should appear as missing candidate
        assertEquals(1, preview.missingFirearms.size)
        assertEquals("Sig Sauer P365", preview.missingFirearms[0].name)

        // Re-importing with existing hashes skips both sessions
        val existingHashes = preview.sessions.mapNotNull { it.session.importHash }.toSet()
        val reimportPreview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = mapping,
            existingFirearms = existingFirearms,
            existingImportHashes = existingHashes,
            createMissingFirearms = true
        )
        assertEquals(0, reimportPreview.newSessionCount)
        assertEquals(2, reimportPreview.duplicateCount)
        assertTrue(reimportPreview.sessions.all { it.isDuplicate })
    }

    @Test
    fun writeBatchChunkingRespectsMax450Operations() {
        val header = CsvEngine.TEMPLATE_HEADERS.joinToString(",")
        val rows = (1..500).joinToString("\n") { idx ->
            val month = ((idx - 1) / 28) % 12 + 1
            val day = (idx - 1) % 28 + 1
            val year = 2020 + ((idx - 1) / 336)
            val date = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
            "$date,LIVE_FIRE,Staccato HD P4,50,124,FMJ,Federal,Range $idx,,,,,,,Session $idx"
        }
        val parsed = CsvEngine.parseCsv("$header\n$rows")
        val mapping = CsvEngine.autoMapHeaders(parsed.headers)
        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = mapping,
            existingFirearms = listOf(Firearm(id = "staccato-hd-p4", name = "Staccato HD P4")),
            existingImportHashes = emptySet(),
            createMissingFirearms = false
        )

        val chunks = CsvEngine.buildWriteBatchChunks(preview, createMissingFirearms = false)
        assertTrue(chunks.size >= 2, "Expected 500 sessions to split across >= 2 Firestore WriteBatch chunks")
        assertTrue(chunks.all { it.estimatedOperations <= CsvEngine.MAX_FIRESTORE_BATCH_OPS })
        assertEquals(500, chunks.sumOf { it.sessionsToCreate.size })
        assertEquals(25000, chunks.sumOf { it.roundIncrements["staccato-hd-p4"] ?: 0 })
    }

    @Test
    fun csvExportNeutralizesSpreadsheetFormulaInjection() {
        val parsed = CsvEngine.parseCsv(
            "date,session_type,firearm,rounds_fired,notes\n2026-12-09,LIVE_FIRE,HK VP9,50,\"=CMD('calc')\""
        )
        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = CsvEngine.autoMapHeaders(parsed.headers),
            existingFirearms = listOf(Firearm(id = "hk-vp9", name = "HK VP9")),
            existingImportHashes = emptySet(),
            createMissingFirearms = false
        )
        val exported = CsvEngine.exportSessionsToCsv(preview.sessions.map { it.session })
        assertFalse(exported.contains(",=CMD"))
        assertTrue(exported.contains("'=CMD"))
    }
}
