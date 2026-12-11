package com.rangevault.csv

import com.rangevault.domain.RoundCountCalculator
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import com.rangevault.model.SessionType

enum class CsvTargetField(val label: String, val required: Boolean = false) {
    DATE("Date (YYYY-MM-DD)", required = true),
    SESSION_TYPE("Session Type", required = true),
    FIREARM("Firearm Name"),
    ROUNDS_FIRED("Rounds Fired"),
    AMMO_GRAIN("Ammo Grain"),
    AMMO_TYPE("Ammo Type"),
    AMMO_BRAND("Ammo Brand"),
    LOCATION("Location"),
    INSTRUCTOR_OR_ORG("Instructor / Org"),
    DURATION_MINUTES("Duration (min)"),
    DRILL_NAME("Drill Name"),
    DISTANCE_YDS("Distance (yds)"),
    PAR_TIME_SEC("Par Time (s)"),
    FIRST_SHOT_SEC("First Shot (s)"),
    BEST_TIME_SEC("Best Time (s)"),
    DRILL_NOTES("Drill Score / Notes"),
    NOTES("Session Notes"),
    IGNORE("Ignore Column")
}

data class ParsedCsvTable(
    val headers: List<String>,
    val rows: List<List<String>>
)

data class MissingFirearmCandidate(
    val name: String,
    val proposedId: String,
    val sessionCount: Int,
    val totalRounds: Int
)

data class ImportPreviewSession(
    val session: Session,
    val sourceRowNumbers: List<Int>,
    val isDuplicate: Boolean,
    val unmatchedFirearmNames: List<String>,
    val warnings: List<String>
)

data class ImportPreviewResult(
    val sessions: List<ImportPreviewSession>,
    val missingFirearms: List<MissingFirearmCandidate>,
    val duplicateCount: Int,
    val newSessionCount: Int,
    val totalNewRounds: Int,
    val rowErrors: List<String>
)

data class WriteBatchChunk(
    val firearmsToCreate: List<Firearm>,
    val sessionsToCreate: List<Session>,
    val roundIncrements: Map<String, Int>,
    val estimatedOperations: Int
)

/**
 * Full client-side RFC-4180 CSV parser, column mapper, multi-row session grouper,
 * importHash deduplicator, batch chunker (max 450 ops), and CSV exporter.
 */
object CsvEngine {

    const val MAX_FIRESTORE_BATCH_OPS = 450

    val TEMPLATE_HEADERS = listOf(
        "date",
        "session_type",
        "firearm",
        "rounds_fired",
        "ammo_grain",
        "ammo_type",
        "ammo_brand",
        "location",
        "instructor_or_org",
        "duration_minutes",
        "drill_name",
        "distance_yds",
        "par_time_sec",
        "best_time_sec",
        "notes"
    )

    fun generateTemplateCsv(): String {
        val sampleRows = listOf(
            listOf(
                "2026-12-01", "LIVE_FIRE", "Staccato HD P4", "150", "124", "FMJ",
                "Federal American Eagle", "Indoor Tactical Range", "", "60",
                "16-Yard Slow Fire Group", "16", "", "", "10-shot group 2.5 in; crisp trigger press"
            ),
            listOf(
                "2026-12-01", "LIVE_FIRE", "Staccato HD P4", "0", "124", "FMJ",
                "Federal American Eagle", "Indoor Tactical Range", "", "60",
                "7-Yard 2-Shot Reload Drill", "7", "3.5", "3.12", "All A-zone hits"
            ),
            listOf(
                "2026-12-01", "LIVE_FIRE", "HK VP9", "100", "115", "FMJ",
                "CCI Blazer Brass", "Indoor Tactical Range", "", "60",
                "Bill Drill", "7", "2.5", "2.28", "Good recoil tracking"
            ),
            listOf(
                "2026-12-04", "DRY_FIRE", "Sig Sauer P365", "0", "", "",
                "", "Home", "", "20",
                "AIWB Draw to First Sight Picture", "7", "1.5", "1.22", "Focus on clean garment clear"
            )
        )
        return buildString {
            appendLine(formatRow(TEMPLATE_HEADERS))
            sampleRows.forEach { appendLine(formatRow(it)) }
        }
    }

    /**
     * Parses RFC-4180 CSV text handling UTF-8 BOM, CRLF/LF, quoted fields, escaped quotes, and embedded newlines.
     */
    fun parseCsv(rawText: String): ParsedCsvTable {
        val text = rawText.removePrefix("\uFEFF")
        if (text.isBlank()) return ParsedCsvTable(emptyList(), emptyList())

        val allRows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString().trim())
                        field.clear()
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(field.toString().trim())
                        field.clear()
                        if (currentRow.any { it.isNotEmpty() }) {
                            allRows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(field.toString().trim())
                        field.clear()
                        if (currentRow.any { it.isNotEmpty() }) {
                            allRows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString().trim())
            if (currentRow.any { it.isNotEmpty() }) {
                allRows.add(currentRow.toList())
            }
        }

        if (allRows.isEmpty()) return ParsedCsvTable(emptyList(), emptyList())
        val headers = allRows.first()
        val dataRows = allRows.drop(1)
        return ParsedCsvTable(headers = headers, rows = dataRows)
    }

    /**
     * Auto-maps arbitrary spreadsheet column headers to RangeVault schema fields.
     */
    fun autoMapHeaders(headers: List<String>): Map<Int, CsvTargetField> {
        return headers.mapIndexed { index, header ->
            val h = header.trim().lowercase().replace(Regex("[\\s\\-]+"), "_")
            val mapped = when {
                h in setOf("date", "session_date", "visit_date", "day") -> CsvTargetField.DATE
                h in setOf("session_type", "type", "category", "visit_type") -> CsvTargetField.SESSION_TYPE
                h in setOf("firearm", "pistol", "gun", "firearm_name", "weapon") -> CsvTargetField.FIREARM
                h in setOf("rounds_fired", "rounds", "round_count", "shots", "qty") -> CsvTargetField.ROUNDS_FIRED
                h in setOf("ammo_grain", "grain", "gr", "bullet_weight") -> CsvTargetField.AMMO_GRAIN
                h in setOf("ammo_type", "bullet_type", "projectile") -> CsvTargetField.AMMO_TYPE
                h in setOf("ammo_brand", "ammo", "brand", "manufacturer_ammo") -> CsvTargetField.AMMO_BRAND
                h in setOf("location", "range", "venue", "site") -> CsvTargetField.LOCATION
                h in setOf("instructor_or_org", "instructor", "org", "organization", "school", "club") -> CsvTargetField.INSTRUCTOR_OR_ORG
                h in setOf("duration_minutes", "duration", "minutes", "time_minutes") -> CsvTargetField.DURATION_MINUTES
                h in setOf("drill_name", "drill", "stage", "exercise") -> CsvTargetField.DRILL_NAME
                h in setOf("distance_yds", "distance", "yards", "yds") -> CsvTargetField.DISTANCE_YDS
                h in setOf("par_time_sec", "par_time", "par") -> CsvTargetField.PAR_TIME_SEC
                h in setOf("first_shot_sec", "first_shot", "draw_time", "draw") -> CsvTargetField.FIRST_SHOT_SEC
                h in setOf("best_time_sec", "best_time", "time", "string_time", "split_time") -> CsvTargetField.BEST_TIME_SEC
                h in setOf("drill_notes", "score_or_notes", "drill_score", "score") -> CsvTargetField.DRILL_NOTES
                h in setOf("notes", "session_notes", "takeaways", "comments") -> CsvTargetField.NOTES
                else -> CsvTargetField.IGNORE
            }
            index to mapped
        }.toMap()
    }

    /**
     * Groups consecutive CSV rows sharing (date, session_type, location) into unified Session objects,
     * matches existing firearms case-insensitively, identifies missing firearm candidates, and flags
     * duplicates by comparing deterministic SHA-256 importHash against existing sessions.
     */
    fun buildImportPreview(
        table: ParsedCsvTable,
        columnMapping: Map<Int, CsvTargetField>,
        existingFirearms: List<Firearm>,
        existingImportHashes: Set<String>,
        createMissingFirearms: Boolean
    ): ImportPreviewResult {
        val firearmByLowerName = existingFirearms.associateBy { it.name.trim().lowercase() }
        val rowErrors = mutableListOf<String>()

        data class RawParsedRow(
            val rowNum: Int,
            val date: String,
            val sessionType: SessionType,
            val firearmNames: List<String>,
            val roundsPerFirearm: List<Int>,
            val totalRowRounds: Int,
            val ammoGrain: Int?,
            val ammoType: String?,
            val ammoBrand: String?,
            val location: String?,
            val instructorOrOrg: String?,
            val durationMinutes: Int?,
            val drillName: String?,
            val distanceYds: Int?,
            val parTimeSec: Double?,
            val firstShotSec: Double?,
            val bestTimeSec: Double?,
            val drillNotes: String?,
            val notes: String?
        )

        val fieldToCol = mutableMapOf<CsvTargetField, Int>()
        columnMapping.forEach { (colIdx, target) ->
            if (target != CsvTargetField.IGNORE && !fieldToCol.containsKey(target)) {
                fieldToCol[target] = colIdx
            }
        }

        fun List<String>.cell(field: CsvTargetField): String {
            val idx = fieldToCol[field] ?: return ""
            return getOrNull(idx)?.trim() ?: ""
        }

        fun List<String>.optionalCell(field: CsvTargetField): String? {
            val v = cell(field)
            return if (v.isBlank() || v.equals("null", ignoreCase = true)) null else v
        }

        val parsedRows = mutableListOf<RawParsedRow>()
        val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        table.rows.forEachIndexed { idx, row ->
            val rowNumber = idx + 2 // 1-based accounting for header
            val date = normalizeDate(row.cell(CsvTargetField.DATE))
            val rawSessionType = row.cell(CsvTargetField.SESSION_TYPE)

            if (!isoDateRegex.matches(date)) {
                rowErrors.add("Row $rowNumber: Invalid or missing date '${row.cell(CsvTargetField.DATE)}' (expected YYYY-MM-DD).")
                return@forEachIndexed
            }
            val sessionType = SessionType.fromFlexibleStringOrNull(rawSessionType)
            if (sessionType == null) {
                rowErrors.add("Row $rowNumber: Invalid or missing session_type '$rawSessionType' (expected LIVE_FIRE, DRY_FIRE, CLASS, or MATCH).")
                return@forEachIndexed
            }

            val firearmNames = parseCommaSeparatedFirearms(row.optionalCell(CsvTargetField.FIREARM))
            val roundsRaw = row.optionalCell(CsvTargetField.ROUNDS_FIRED)
            val (roundsPerFirearm, totalRowRounds) = parseRoundsForFirearms(
                roundsRaw = roundsRaw,
                firearmCount = firearmNames.size,
                isDryFire = sessionType == SessionType.DRY_FIRE
            )

            parsedRows.add(
                RawParsedRow(
                    rowNum = rowNumber,
                    date = date,
                    sessionType = sessionType,
                    firearmNames = firearmNames,
                    roundsPerFirearm = roundsPerFirearm,
                    totalRowRounds = totalRowRounds,
                    ammoGrain = row.optionalCell(CsvTargetField.AMMO_GRAIN)?.replace(Regex("[^0-9]"), "")?.toIntOrNull(),
                    ammoType = row.optionalCell(CsvTargetField.AMMO_TYPE),
                    ammoBrand = row.optionalCell(CsvTargetField.AMMO_BRAND),
                    location = row.optionalCell(CsvTargetField.LOCATION),
                    instructorOrOrg = row.optionalCell(CsvTargetField.INSTRUCTOR_OR_ORG),
                    durationMinutes = row.optionalCell(CsvTargetField.DURATION_MINUTES)?.toIntOrNull()?.coerceAtLeast(0),
                    drillName = row.optionalCell(CsvTargetField.DRILL_NAME),
                    distanceYds = row.optionalCell(CsvTargetField.DISTANCE_YDS)?.toIntOrNull()?.coerceAtLeast(0),
                    parTimeSec = row.optionalCell(CsvTargetField.PAR_TIME_SEC)?.toDoubleOrNull(),
                    firstShotSec = row.optionalCell(CsvTargetField.FIRST_SHOT_SEC)?.toDoubleOrNull(),
                    bestTimeSec = row.optionalCell(CsvTargetField.BEST_TIME_SEC)?.toDoubleOrNull(),
                    drillNotes = row.optionalCell(CsvTargetField.DRILL_NOTES),
                    notes = row.optionalCell(CsvTargetField.NOTES)
                )
            )
        }

        // Group CONSECUTIVE rows sharing (date, sessionType, normalized location)
        val consecutiveGroups = mutableListOf<MutableList<RawParsedRow>>()
        for (row in parsedRows) {
            val prevGroup = consecutiveGroups.lastOrNull()
            val prev = prevGroup?.firstOrNull()
            val sameGroup = prev != null &&
                prev.date == row.date &&
                prev.sessionType == row.sessionType &&
                (prev.location?.lowercase() ?: "") == (row.location?.lowercase() ?: "")
            if (sameGroup) {
                prevGroup.add(row)
            } else {
                consecutiveGroups.add(mutableListOf(row))
            }
        }

        val missingTracker = linkedMapOf<String, Triple<String, Int, Int>>() // lower -> (displayName, sessions, rounds)
        val previewSessions = mutableListOf<ImportPreviewSession>()
        val seenHashesInFile = mutableSetOf<String>()

        for ((groupIndex, group) in consecutiveGroups.withIndex()) {
            val first = group.first()
            val unmatched = mutableListOf<String>()
            val warnings = mutableListOf<String>()

            // Merge entries per firearm within the same grouped session
            val entriesByFirearmLower = linkedMapOf<String, FirearmEntry>()
            val sessionNotesParts = LinkedHashSet<String>()
            var unspecifiedRounds = 0

            for (row in group) {
                val drill = row.drillName?.let {
                    DrillEntry(
                        name = it,
                        distanceYds = row.distanceYds,
                        parTimeSec = row.parTimeSec,
                        firstShotSec = row.firstShotSec,
                        bestTimeSec = row.bestTimeSec,
                        scoreOrNotes = row.drillNotes
                    )
                }

                if (row.firearmNames.isNotEmpty()) {
                    row.firearmNames.forEachIndexed { fIdx, rawFirearm ->
                        val lowerName = rawFirearm.lowercase()
                        val existing = firearmByLowerName[lowerName]
                        val resolvedId = existing?.id ?: RoundCountCalculator.slugify(rawFirearm)
                        val resolvedName = existing?.name ?: rawFirearm
                        val entryRounds = row.roundsPerFirearm.getOrElse(fIdx) { 0 }
                        val entryDrills = if (fIdx == 0) listOfNotNull(drill) else emptyList()

                        if (existing == null) {
                            if (resolvedName !in unmatched) unmatched.add(resolvedName)
                        }

                        val prevEntry = entriesByFirearmLower[lowerName]
                        if (prevEntry == null) {
                            entriesByFirearmLower[lowerName] = FirearmEntry(
                                firearmId = resolvedId,
                                firearmNameSnapshot = resolvedName,
                                roundsFired = entryRounds,
                                ammoBrand = row.ammoBrand,
                                ammoGrain = row.ammoGrain,
                                ammoType = row.ammoType,
                                drills = entryDrills
                            )
                        } else {
                            entriesByFirearmLower[lowerName] = prevEntry.copy(
                                roundsFired = prevEntry.roundsFired + entryRounds,
                                ammoBrand = prevEntry.ammoBrand ?: row.ammoBrand,
                                ammoGrain = prevEntry.ammoGrain ?: row.ammoGrain,
                                ammoType = prevEntry.ammoType ?: row.ammoType,
                                drills = prevEntry.drills + entryDrills
                            )
                        }
                    }
                } else {
                    val hasEntryDetail = drill != null || row.ammoBrand != null || row.ammoGrain != null || row.ammoType != null
                    if (hasEntryDetail) {
                        val key = ""
                        val prevEntry = entriesByFirearmLower[key]
                        if (prevEntry == null) {
                            entriesByFirearmLower[key] = FirearmEntry(
                                firearmId = "",
                                firearmNameSnapshot = "Unspecified",
                                roundsFired = row.totalRowRounds,
                                ammoBrand = row.ammoBrand,
                                ammoGrain = row.ammoGrain,
                                ammoType = row.ammoType,
                                drills = listOfNotNull(drill)
                            )
                        } else {
                            entriesByFirearmLower[key] = prevEntry.copy(
                                roundsFired = prevEntry.roundsFired + row.totalRowRounds,
                                ammoBrand = prevEntry.ammoBrand ?: row.ammoBrand,
                                ammoGrain = prevEntry.ammoGrain ?: row.ammoGrain,
                                ammoType = prevEntry.ammoType ?: row.ammoType,
                                drills = prevEntry.drills + listOfNotNull(drill)
                            )
                        }
                    } else {
                        unspecifiedRounds += row.totalRowRounds
                    }
                }

                row.notes?.let { sessionNotesParts.add(it) }
            }

            val entries = entriesByFirearmLower.values.toList()
            val totalRounds = if (first.sessionType == SessionType.DRY_FIRE) 0 else entries.sumOf { it.roundsFired } + unspecifiedRounds
            val importHash = RoundCountCalculator.computeImportHash(
                sessionDate = first.date,
                sessionType = first.sessionType,
                firearmNames = entries.filter { it.firearmId.isNotBlank() }.map { it.firearmNameSnapshot },
                totalRounds = totalRounds,
                location = first.location
            )
            val isDuplicate = importHash in existingImportHashes || !seenHashesInFile.add(importHash)

            if (!isDuplicate) {
                for (entry in entries) {
                    if (entry.firearmId.isBlank()) continue
                    val lower = entry.firearmNameSnapshot.lowercase()
                    if (firearmByLowerName[lower] == null) {
                        val cur = missingTracker[lower]
                        missingTracker[lower] = if (cur == null) {
                            Triple(entry.firearmNameSnapshot, 1, entry.roundsFired)
                        } else {
                            Triple(cur.first, cur.second + 1, cur.third + entry.roundsFired)
                        }
                    }
                }
            }

            if (unmatched.isNotEmpty() && !createMissingFirearms) {
                warnings.add("Unmatched firearm(s): ${unmatched.joinToString(", ")} (enable auto-create or add first)")
            }

            val session = Session(
                id = "import-${first.date}-${groupIndex}-${importHash.take(8)}",
                sessionDate = first.date,
                sessionType = first.sessionType,
                location = first.location,
                instructorOrOrg = group.firstNotNullOfOrNull { it.instructorOrOrg },
                durationMinutes = group.firstNotNullOfOrNull { it.durationMinutes },
                totalRounds = totalRounds,
                firearmIds = entries.map { it.firearmId }.filter { it.isNotBlank() }.distinct(),
                firearmEntries = entries,
                photos = emptyList(),
                notes = sessionNotesParts.joinToString("\n").takeIf { it.isNotBlank() },
                importHash = importHash
            )

            previewSessions.add(
                ImportPreviewSession(
                    session = session,
                    sourceRowNumbers = group.map { it.rowNum },
                    isDuplicate = isDuplicate,
                    unmatchedFirearmNames = unmatched,
                    warnings = warnings
                )
            )
        }

        val missingCandidates = missingTracker.values.map { (name, count, rounds) ->
            MissingFirearmCandidate(
                name = name,
                proposedId = RoundCountCalculator.slugify(name),
                sessionCount = count,
                totalRounds = rounds
            )
        }

        val nonDuplicates = previewSessions.filter { !it.isDuplicate }
        return ImportPreviewResult(
            sessions = previewSessions,
            missingFirearms = missingCandidates,
            duplicateCount = previewSessions.count { it.isDuplicate },
            newSessionCount = nonDuplicates.size,
            totalNewRounds = nonDuplicates.sumOf { it.session.totalRounds },
            rowErrors = rowErrors
        )
    }

    /**
     * Splits an import into Firestore WriteBatch-safe chunks (max 450 operations per batch),
     * combining firearm profile creation, session document creation, and FieldValue.increment deltas.
     */
    fun buildWriteBatchChunks(
        preview: ImportPreviewResult,
        createMissingFirearms: Boolean,
        maxOpsPerBatch: Int = MAX_FIRESTORE_BATCH_OPS
    ): List<WriteBatchChunk> {
        val eligibleSessions = preview.sessions
            .filter { !it.isDuplicate && (createMissingFirearms || it.unmatchedFirearmNames.isEmpty()) }
            .map { it.session }

        val firearmsToCreate = if (createMissingFirearms) {
            preview.missingFirearms.map { candidate ->
                Firearm(
                    id = candidate.proposedId,
                    name = candidate.name,
                    caliber = "9mm",
                    baselineRounds = 0,
                    lifetimeRounds = 0,
                    roundsSinceCleaning = 0,
                    cleaningIntervalRounds = 500,
                    isActive = true
                )
            }
        } else {
            emptyList()
        }

        if (eligibleSessions.isEmpty() && firearmsToCreate.isEmpty()) return emptyList()

        val chunks = mutableListOf<WriteBatchChunk>()
        var pendingFirearms = firearmsToCreate.toMutableList()
        var currentSessions = mutableListOf<Session>()
        var currentIncrements = mutableMapOf<String, Int>()
        var currentFirearms = mutableListOf<Firearm>()

        // Put newly created firearms into the first chunk(s) before sessions reference them
        while (pendingFirearms.isNotEmpty() && pendingFirearms.size >= maxOpsPerBatch) {
            val batchFirearms = pendingFirearms.take(maxOpsPerBatch)
            pendingFirearms = pendingFirearms.drop(maxOpsPerBatch).toMutableList()
            chunks.add(
                WriteBatchChunk(
                    firearmsToCreate = batchFirearms,
                    sessionsToCreate = emptyList(),
                    roundIncrements = emptyMap(),
                    estimatedOperations = batchFirearms.size
                )
            )
        }
        currentFirearms.addAll(pendingFirearms)
        pendingFirearms.clear()

        for (session in eligibleSessions) {
            val sessionDeltas = RoundCountCalculator.calculateSessionRoundDeltas(null, session)
            val newIncrementKeys = sessionDeltas.keys.count { it !in currentIncrements }
            val projectedOps = currentFirearms.size + currentSessions.size + 1 + currentIncrements.size + newIncrementKeys

            if (projectedOps > maxOpsPerBatch && (currentSessions.isNotEmpty() || currentFirearms.isNotEmpty())) {
                chunks.add(
                    WriteBatchChunk(
                        firearmsToCreate = currentFirearms.toList(),
                        sessionsToCreate = currentSessions.toList(),
                        roundIncrements = currentIncrements.toMap(),
                        estimatedOperations = currentFirearms.size + currentSessions.size + currentIncrements.size
                    )
                )
                currentFirearms = mutableListOf()
                currentSessions = mutableListOf()
                currentIncrements = mutableMapOf()
            }

            currentSessions.add(session)
            for ((fid, delta) in sessionDeltas) {
                currentIncrements[fid] = (currentIncrements[fid] ?: 0) + delta
            }
        }

        if (currentFirearms.isNotEmpty() || currentSessions.isNotEmpty()) {
            chunks.add(
                WriteBatchChunk(
                    firearmsToCreate = currentFirearms.toList(),
                    sessionsToCreate = currentSessions.toList(),
                    roundIncrements = currentIncrements.toMap(),
                    estimatedOperations = currentFirearms.size + currentSessions.size + currentIncrements.size
                )
            )
        }

        return chunks
    }

    /**
     * Exports all sessions to a flattened RFC-4180 CSV file matching the import template schema.
     */
    fun exportSessionsToCsv(sessions: List<Session>): String {
        val sb = StringBuilder()
        sb.appendLine(formatRow(TEMPLATE_HEADERS))

        val sorted = sessions.sortedByDescending { it.sessionDate }
        for (session in sorted) {
            if (session.firearmEntries.isEmpty()) {
                sb.appendLine(
                    formatRow(
                        listOf(
                            session.sessionDate,
                            session.sessionType.name,
                            "",
                            session.totalRounds.toString(),
                            "", "", "",
                            session.location.orEmpty(),
                            session.instructorOrOrg.orEmpty(),
                            session.durationMinutes?.toString().orEmpty(),
                            "", "", "", "",
                            session.notes.orEmpty()
                        )
                    )
                )
                continue
            }

            for (entry in session.firearmEntries) {
                if (entry.drills.isEmpty()) {
                    sb.appendLine(
                        formatRow(
                            listOf(
                                session.sessionDate,
                                session.sessionType.name,
                                entry.firearmNameSnapshot,
                                entry.roundsFired.toString(),
                                entry.ammoGrain?.toString().orEmpty(),
                                entry.ammoType.orEmpty(),
                                entry.ammoBrand.orEmpty(),
                                session.location.orEmpty(),
                                session.instructorOrOrg.orEmpty(),
                                session.durationMinutes?.toString().orEmpty(),
                                "", "", "", "",
                                session.notes.orEmpty()
                            )
                        )
                    )
                } else {
                    entry.drills.forEachIndexed { drillIdx, drill ->
                        sb.appendLine(
                            formatRow(
                                listOf(
                                    session.sessionDate,
                                    session.sessionType.name,
                                    entry.firearmNameSnapshot,
                                    if (drillIdx == 0) entry.roundsFired.toString() else "0",
                                    entry.ammoGrain?.toString().orEmpty(),
                                    entry.ammoType.orEmpty(),
                                    entry.ammoBrand.orEmpty(),
                                    session.location.orEmpty(),
                                    session.instructorOrOrg.orEmpty(),
                                    session.durationMinutes?.toString().orEmpty(),
                                    drill.name,
                                    drill.distanceYds?.toString().orEmpty(),
                                    drill.parTimeSec?.toString().orEmpty(),
                                    drill.bestTimeSec?.toString().orEmpty(),
                                    if (drillIdx == 0) session.notes.orEmpty() else drill.scoreOrNotes.orEmpty()
                                )
                            )
                        )
                    }
                }
            }
        }
        return sb.toString()
    }

    /**
     * Splits a comma-separated firearm cell (e.g. "Staccato HD P4, HK VP9") into distinct trimmed names,
     * ignoring blanks and literal "null" values.
     */
    private fun parseCommaSeparatedFirearms(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val seenLower = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (part in raw.split(',')) {
            val cleaned = part.trim()
            if (cleaned.isEmpty() || cleaned.equals("null", ignoreCase = true)) continue
            if (seenLower.add(cleaned.lowercase())) {
                result.add(cleaned)
            }
        }
        return result
    }

    /**
     * Parses rounds_fired for a row that may list multiple comma-separated firearms:
     * - DRY_FIRE always yields 0 rounds.
     * - If rounds_fired contains matching comma-separated counts (e.g. "150, 100" for 2 pistols), assigns 1-to-1.
     * - Otherwise parses a single integer and splits it evenly across the pistols so totalRounds stays exact.
     */
    private fun parseRoundsForFirearms(
        roundsRaw: String?,
        firearmCount: Int,
        isDryFire: Boolean
    ): Pair<List<Int>, Int> {
        if (isDryFire || roundsRaw.isNullOrBlank()) {
            return List(firearmCount) { 0 } to 0
        }

        if (firearmCount > 1 && roundsRaw.contains(',')) {
            val parts = roundsRaw.split(',').mapNotNull { it.trim().toIntOrNull()?.coerceAtLeast(0) }
            if (parts.size == firearmCount) {
                return parts to parts.sum()
            }
        }

        val total = roundsRaw.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (firearmCount <= 0) {
            return emptyList<Int>() to total
        }
        if (firearmCount == 1) {
            return listOf(total) to total
        }

        val base = total / firearmCount
        val remainder = total % firearmCount
        val split = List(firearmCount) { idx -> base + if (idx < remainder) 1 else 0 }
        return split to total
    }

    /**
     * Normalizes common date inputs (YYYY-MM-DD, MM/DD/YYYY) into ISO YYYY-MM-DD.
     */
    fun normalizeDate(raw: String): String {
        val trimmed = raw.trim()
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) return trimmed
        val slash = Regex("^(\\d{1,2})/(\\d{1,2})/(\\d{4})$").matchEntire(trimmed)
        if (slash != null) {
            val m = slash.groupValues[1].padStart(2, '0')
            val d = slash.groupValues[2].padStart(2, '0')
            val y = slash.groupValues[3]
            return "$y-$m-$d"
        }
        return trimmed
    }

    /**
     * Escapes a CSV row per RFC-4180 and neutralizes CSV formula injection (=, +, -, @ prefixes)
     * when exporting untrusted freeform fields.
     */
    private fun formatRow(values: List<String>): String {
        return values.joinToString(",") { raw ->
            val safe = sanitizeCsvFormula(raw)
            if (safe.contains(',') || safe.contains('"') || safe.contains('\n') || safe.contains('\r')) {
                "\"${safe.replace("\"", "\"\"")}\""
            } else {
                safe
            }
        }
    }

    private fun sanitizeCsvFormula(value: String): String {
        if (value.isEmpty()) return value
        // Allow numeric negative numbers or ISO dates; guard spreadsheet formula prefixes
        val first = value[0]
        val isDangerousFormula = (first == '=' || first == '@' || first == '\t') ||
            ((first == '+' || first == '-') && value.toDoubleOrNull() == null)
        return if (isDangerousFormula) "'$value" else value
    }
}
