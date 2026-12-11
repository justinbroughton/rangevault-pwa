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

    @Test
    fun csvImportAllowsAllFieldsExceptDateAndSessionTypeToBeNullOrBlank() {
        val csv = """
            date,session_type,firearm,rounds_fired,ammo_grain,ammo_type,ammo_brand,location,instructor_or_org,duration_minutes,drill_name,distance_yds,par_time_sec,best_time_sec,notes
            2026-12-01,DRY_FIRE,,,,,,,,,,,,,
            2026-12-02,CLASS,null,null,null,null,null,null,null,null,null,null,null,null,null
            2026-12-03,LIVE_FIRE,,100,,,,,,,,,,,
            2026-12-04,,Staccato HD P4,50,,,,,,,,,,,
        """.trimIndent()

        val parsed = CsvEngine.parseCsv(csv)
        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = CsvEngine.autoMapHeaders(parsed.headers),
            existingFirearms = emptyList(),
            existingImportHashes = emptySet(),
            createMissingFirearms = false
        )

        // First 3 rows succeed with zero missing firearms; 4th row fails due to missing session_type
        assertEquals(3, preview.sessions.size)
        assertEquals(0, preview.missingFirearms.size)
        assertEquals(1, preview.rowErrors.size)
        assertTrue(preview.rowErrors[0].contains("session_type"))

        val s1 = preview.sessions[0].session
        assertEquals(SessionType.DRY_FIRE, s1.sessionType)
        assertEquals(0, s1.totalRounds)
        assertTrue(s1.firearmIds.isEmpty())
        assertTrue(s1.firearmEntries.isEmpty())
        assertEquals(null, s1.location)
        assertEquals(null, s1.notes)

        val s2 = preview.sessions[1].session
        assertEquals(SessionType.CLASS, s2.sessionType)
        assertEquals(null, s2.location)
        assertEquals(null, s2.instructorOrOrg)
        assertEquals(null, s2.notes)

        val s3 = preview.sessions[2].session
        assertEquals(SessionType.LIVE_FIRE, s3.sessionType)
        assertEquals(100, s3.totalRounds)
        assertTrue(s3.firearmIds.isEmpty())

        // WriteBatch chunk commits all 3 sessions without attempting to increment any nonexistent firearm doc
        val chunks = CsvEngine.buildWriteBatchChunks(preview, createMissingFirearms = false)
        assertEquals(1, chunks.size)
        assertEquals(3, chunks[0].sessionsToCreate.size)
        assertTrue(chunks[0].roundIncrements.isEmpty())
    }

    @Test
    fun csvImportSplitsCommaSeparatedFirearmsAndDistributesRounds() {
        val csv = """
            date,session_type,firearm,rounds_fired,location
            2026-12-05,LIVE_FIRE,"Staccato HD P4, HK VP9",200,Indoor Range
            2026-12-06,LIVE_FIRE,"Staccato HD P4, HK VP9","150, 50",Outdoor Range
            2026-12-07,DRY_FIRE,"Staccato HD P4, Sig Sauer P365",0,Home
        """.trimIndent()

        val existingFirearms = listOf(
            Firearm(id = "staccato-hd-p4", name = "Staccato HD P4"),
            Firearm(id = "hk-vp9", name = "HK VP9")
        )

        val parsed = CsvEngine.parseCsv(csv)
        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = CsvEngine.autoMapHeaders(parsed.headers),
            existingFirearms = existingFirearms,
            existingImportHashes = emptySet(),
            createMissingFirearms = true
        )

        assertEquals(0, preview.rowErrors.size)
        assertEquals(3, preview.sessions.size)

        // Row 1: 200 split evenly -> 100 each
        val s1 = preview.sessions[0].session
        assertEquals(200, s1.totalRounds)
        assertEquals(listOf("staccato-hd-p4", "hk-vp9"), s1.firearmIds)
        assertEquals(100, s1.firearmEntries[0].roundsFired)
        assertEquals(100, s1.firearmEntries[1].roundsFired)

        // Row 2: explicit "150, 50" -> 150 and 50
        val s2 = preview.sessions[1].session
        assertEquals(200, s2.totalRounds)
        assertEquals(150, s2.firearmEntries[0].roundsFired)
        assertEquals(50, s2.firearmEntries[1].roundsFired)

        // Row 3: dry fire with 2 pistols -> 0 rounds each, Sig Sauer P365 detected as missing firearm
        val s3 = preview.sessions[2].session
        assertEquals(0, s3.totalRounds)
        assertEquals(listOf("staccato-hd-p4", "sig-sauer-p365"), s3.firearmIds)
        assertEquals(1, preview.missingFirearms.size)
        assertEquals("Sig Sauer P365", preview.missingFirearms[0].name)

        // WriteBatch increments match totals accurately: Staccato = 250, HK VP9 = 150
        val chunks = CsvEngine.buildWriteBatchChunks(preview, createMissingFirearms = true)
        assertEquals(250, chunks[0].roundIncrements["staccato-hd-p4"])
        assertEquals(150, chunks[0].roundIncrements["hk-vp9"])
    }

    @Test
    fun sameDayDifferentLocationsAreNotFlaggedAsDuplicates() {
        val csv = """
            date,session_type,firearm,rounds_fired,location
            2026-09-04,LIVE_FIRE,HK VP9,200,Reed's Indoor Range
            2026-09-04,LIVE_FIRE,HK VP9,200,San Leandro Range
        """.trimIndent()

        val parsed = CsvEngine.parseCsv(csv)
        val preview = CsvEngine.buildImportPreview(
            table = parsed,
            columnMapping = CsvEngine.autoMapHeaders(parsed.headers),
            existingFirearms = listOf(Firearm(id = "hk-vp9", name = "HK VP9")),
            existingImportHashes = emptySet(),
            createMissingFirearms = false
        )

        assertEquals(2, preview.newSessionCount)
        assertEquals(0, preview.duplicateCount)
        assertEquals(400, preview.totalNewRounds)
    }
}
