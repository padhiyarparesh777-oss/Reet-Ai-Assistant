package com.reet.reetu2.monitor

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.reet.reetu2.data.ReetDatabase

/**
 * Persistence for Reet System Guardian. Lives in the existing app SQLite database
 * (separate tables, never touched by [ReetDatabase.clearAllData]) so diagnostic
 * history is protected from "Clear all data" and survives restarts.
 */
class GuardianStore(private val database: ReetDatabase) {

    private val db: SQLiteDatabase get() = database.writableDatabase

    fun insertEvent(event: GuardianEvent): Long {
        val values = ContentValues().apply {
            put("error_id", event.errorId)
            put("timestamp", event.timestamp)
            put("last_seen", event.lastSeen)
            put("severity", event.severity.name)
            put("component", event.component.name)
            put("message", event.message)
            put("detail", event.detail)
            put("exception_type", event.exceptionType)
            put("stack_trace", event.stackTrace)
            put("app_version", event.appVersion)
            put("android_version", event.androidVersion)
            put("device_model", event.deviceModel)
            put("agent", event.agent)
            put("provider", event.provider)
            put("model", event.model)
            put("voice_engine", event.voiceEngine)
            if (event.httpCode != null) put("http_code", event.httpCode.toInt()) else putNull("http_code")
            put("thread_name", event.threadName)
            put("fingerprint", event.fingerprint)
            put("recent_events", event.recentEvents)
            put("analysis_state", event.analysisState.name)
            put("analysis_attempts", event.analysisAttempts)
            put("analysis_next_attempt_at", event.analysisNextAttemptAt)
            put("occurrences", event.occurrences)
        }
        return db.insert("guardian_events", null, values)
    }

    /** Increments the occurrence counter for the latest event with [fingerprint]. */
    fun bumpLatestByFingerprint(fingerprint: String, nowMs: Long) {
        if (fingerprint.isBlank()) return
        val latestId = db.rawQuery(
            "SELECT id FROM guardian_events WHERE fingerprint = ? ORDER BY timestamp DESC LIMIT 1",
            arrayOf(fingerprint),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return
        db.execSQL(
            "UPDATE guardian_events SET occurrences = occurrences + 1, last_seen = ? WHERE id = ?",
            arrayOf(nowMs, latestId),
        )
        db.execSQL(
            "UPDATE guardian_bugs SET occurrences = occurrences + 1, last_seen = ?, updated_at = ? WHERE fingerprint = ?",
            arrayOf<Any>(nowMs, nowMs, fingerprint),
        )
    }

    fun updateEventAnalysis(
        id: Long,
        state: GuardianAnalysisState,
        attempts: Int,
        nextAttemptAt: Long,
    ) {
        val values = ContentValues().apply {
            put("analysis_state", state.name)
            put("analysis_attempts", attempts)
            put("analysis_next_attempt_at", nextAttemptAt)
        }
        db.update("guardian_events", values, "id = ?", arrayOf(id.toString()))
    }

    fun pendingAnalysisEvents(nowMs: Long, limit: Int): List<GuardianEvent> =
        db.rawQuery(
            """
            SELECT * FROM guardian_events
            WHERE analysis_state = 'PENDING'
              AND (analysis_next_attempt_at = 0 OR analysis_next_attempt_at <= ?)
            ORDER BY timestamp ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(nowMs.toString(), limit.toString()),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toGuardianEvent()) }
        }

    /** Newest first for the dashboard live log. */
    fun eventsNewestFirst(limit: Int = 2_000): List<GuardianEvent> =
        db.rawQuery(
            "SELECT * FROM guardian_events ORDER BY timestamp DESC, id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toGuardianEvent()) }
        }

    fun bugsNewestFirst(limit: Int = 500): List<GuardianBug> =
        db.rawQuery(
            "SELECT * FROM guardian_bugs ORDER BY last_seen DESC, id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toGuardianBug()) }
        }

    /**
     * Inserts an AI notebook entry or updates the existing one with the same fingerprint
     * while keeping its human-reviewed status and creation time.
     */
    fun upsertBug(bug: GuardianBug): Long {
        val existing = db.rawQuery(
            "SELECT id, occurrences, status FROM guardian_bugs WHERE fingerprint = ? LIMIT 1",
            arrayOf(bug.fingerprint),
        ).use { c ->
            if (c.moveToFirst()) Triple(c.getLong(0), c.getInt(1), c.getString(2)) else null
        }
        val values = ContentValues().apply {
            put("error_id", bug.errorId)
            put("event_id", bug.eventId)
            put("fingerprint", bug.fingerprint)
            put("title", bug.title)
            put("timestamp", bug.timestamp)
            put("last_seen", bug.lastSeen)
            put("occurrences", bug.occurrences)
            put("severity", bug.severity.name)
            put("component", bug.component.name)
            put("description", bug.description)
            put("probable_root_cause", bug.probableRootCause)
            put("technical_explanation", bug.technicalExplanation)
            put("suggested_fix", bug.suggestedFix)
            put("file_or_class", bug.fileOrClass)
            put("confidence", bug.confidence)
            put("reproduction_steps", bug.reproductionSteps)
            put("status", bug.status.name)
            put("model_label", bug.modelLabel)
            put("agent", bug.agent)
            put("provider", bug.provider)
            put("voice_engine", bug.voiceEngine)
            if (bug.httpCode != null) put("http_code", bug.httpCode.toInt()) else putNull("http_code")
            put("exception_type", bug.exceptionType)
            put("stack_trace", bug.stackTrace)
            put("recent_events", bug.recentEvents)
            put("analyzed_at", bug.analyzedAt)
            put("updated_at", bug.updatedAt)
        }
        if (existing == null) {
            val inserted = db.insert("guardian_bugs", null, values)
            // Trim notebook to the configured cap, preferring to keep unresolved entries.
            db.execSQL(
                """
                DELETE FROM guardian_bugs WHERE id IN (
                    SELECT id FROM guardian_bugs
                    ORDER BY CASE WHEN status = 'UNRESOLVED' THEN 0 ELSE 1 END, last_seen DESC
                    LIMIT -1 OFFSET ${GuardianPolicy.MAX_BUGS_STORED}
                )
                """.trimIndent(),
            )
            return inserted
        }
        val (id, previousOccurrences, previousStatus) = existing
        values.put("occurrences", maxOf(bug.occurrences, previousOccurrences))
        values.put("status", previousStatus.ifBlank { bug.status.name })
        db.update("guardian_bugs", values, "id = ?", arrayOf(id.toString()))
        return id
    }

    fun updateBugStatus(id: Long, status: GuardianBugStatus, nowMs: Long): Boolean {
        val values = ContentValues().apply {
            put("status", status.name)
            put("updated_at", nowMs)
        }
        return db.update("guardian_bugs", values, "id = ?", arrayOf(id.toString())) > 0
    }

    fun deleteBug(id: Long) {
        db.delete("guardian_bugs", "id = ?", arrayOf(id.toString()))
    }

    fun prune(nowMs: Long, retentionDays: Int, maxEvents: Int) {
        val cutoff = nowMs - retentionDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        db.delete("guardian_events", "timestamp < ? AND severity NOT IN ('ERROR','CRITICAL')", arrayOf(cutoff.toString()))
        // Keep recent errors/criticals until they age twice as long so unresolved bugs keep evidence.
        db.delete("guardian_events", "timestamp < ?", arrayOf((cutoff - retentionDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L).toString()))
        val keep = maxEvents.coerceAtLeast(100)
        db.execSQL(
            "DELETE FROM guardian_events WHERE id NOT IN (SELECT id FROM guardian_events ORDER BY timestamp DESC, id DESC LIMIT $keep)",
        )
        db.execSQL(
            "DELETE FROM guardian_events WHERE analysis_state = 'DONE' AND timestamp < ?",
            arrayOf(cutoff.toString()),
        )
        db.execSQL(
            "DELETE FROM guardian_bugs WHERE status != 'UNRESOLVED' AND last_seen < ?",
            arrayOf(cutoff.toString()),
        )
        db.execSQL(
            """
            DELETE FROM guardian_bugs WHERE id IN (
                SELECT id FROM guardian_bugs
                ORDER BY CASE WHEN status = 'UNRESOLVED' THEN 0 ELSE 1 END, last_seen DESC
                LIMIT -1 OFFSET ${GuardianPolicy.MAX_BUGS_STORED}
            )
            """.trimIndent(),
        )
    }

    fun stats(): GuardianStats {
        var total = 0
        var errors = 0
        var critical = 0
        var warnings = 0
        var info = 0
        db.rawQuery(
            """
            SELECT
                COUNT(*),
                COALESCE(SUM(CASE WHEN severity IN ('ERROR','CRITICAL') THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN severity = 'CRITICAL' THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN severity = 'WARNING' THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN severity = 'INFO' THEN 1 ELSE 0 END), 0)
            FROM guardian_events
            """.trimIndent(),
            null,
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0)
                errors = c.getInt(1)
                critical = c.getInt(2)
                warnings = c.getInt(3)
                info = c.getInt(4)
            }
        }
        var bugsTotal = 0
        var bugsFixed = 0
        var bugsUnresolved = 0
        db.rawQuery(
            """
            SELECT
                COUNT(*),
                COALESCE(SUM(CASE WHEN status IN ('FIXED','VERIFIED') THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN status = 'UNRESOLVED' THEN 1 ELSE 0 END), 0)
            FROM guardian_bugs
            """.trimIndent(),
            null,
        ).use { c ->
            if (c.moveToFirst()) {
                bugsTotal = c.getInt(0)
                bugsFixed = c.getInt(1)
                bugsUnresolved = c.getInt(2)
            }
        }
        return GuardianStats(
            totalEvents = total,
            totalErrors = errors,
            criticalErrors = critical,
            warnings = warnings,
            infoEvents = info,
            bugsTotal = bugsTotal,
            bugsFixed = bugsFixed,
            bugsUnresolved = bugsUnresolved,
        )
    }

    /**
     * Removes ANR records produced by the legacy main-thread self-tick watchdog.
     * Those were captured after an OEM background freeze ended, so their stack trace
     * only ever contained the watchdog frame itself and caused misleading AI analyses.
     */
    fun purgeLegacySelfWatchdogAnr(): Int {
        val selector = "component = 'ANR' AND stack_trace LIKE ?"
        val args = arrayOf("%SystemGuardian\$watchdogRunnable%")
        val events = db.delete("guardian_events", selector, args)
        val bugs = db.delete("guardian_bugs", selector, args)
        return events + bugs
    }

    fun clearAll() {
        db.delete("guardian_events", null, null)
        db.delete("guardian_bugs", null, null)
    }

    companion object {
        /** Creates Guardian tables on fresh installs and upgrades; call from ReetDatabase. */
        fun ensureTables(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS guardian_events (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    error_id TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    last_seen INTEGER NOT NULL,
                    severity TEXT NOT NULL,
                    component TEXT NOT NULL,
                    message TEXT NOT NULL,
                    detail TEXT NOT NULL DEFAULT '',
                    exception_type TEXT NOT NULL DEFAULT '',
                    stack_trace TEXT NOT NULL DEFAULT '',
                    app_version TEXT NOT NULL DEFAULT '',
                    android_version TEXT NOT NULL DEFAULT '',
                    device_model TEXT NOT NULL DEFAULT '',
                    agent TEXT NOT NULL DEFAULT '',
                    provider TEXT NOT NULL DEFAULT '',
                    model TEXT NOT NULL DEFAULT '',
                    voice_engine TEXT NOT NULL DEFAULT '',
                    http_code INTEGER,
                    thread_name TEXT NOT NULL DEFAULT '',
                    fingerprint TEXT NOT NULL DEFAULT '',
                    recent_events TEXT NOT NULL DEFAULT '',
                    analysis_state TEXT NOT NULL DEFAULT 'NONE',
                    analysis_attempts INTEGER NOT NULL DEFAULT 0,
                    analysis_next_attempt_at INTEGER NOT NULL DEFAULT 0,
                    occurrences INTEGER NOT NULL DEFAULT 1
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS guardian_bugs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    error_id TEXT NOT NULL,
                    event_id INTEGER NOT NULL DEFAULT 0,
                    fingerprint TEXT NOT NULL DEFAULT '',
                    title TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    last_seen INTEGER NOT NULL,
                    occurrences INTEGER NOT NULL DEFAULT 1,
                    severity TEXT NOT NULL,
                    component TEXT NOT NULL,
                    description TEXT NOT NULL DEFAULT '',
                    probable_root_cause TEXT NOT NULL DEFAULT '',
                    technical_explanation TEXT NOT NULL DEFAULT '',
                    suggested_fix TEXT NOT NULL DEFAULT '',
                    file_or_class TEXT NOT NULL DEFAULT '',
                    confidence INTEGER NOT NULL DEFAULT 0,
                    reproduction_steps TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'UNRESOLVED',
                    model_label TEXT NOT NULL DEFAULT '',
                    agent TEXT NOT NULL DEFAULT '',
                    provider TEXT NOT NULL DEFAULT '',
                    voice_engine TEXT NOT NULL DEFAULT '',
                    http_code INTEGER,
                    exception_type TEXT NOT NULL DEFAULT '',
                    stack_trace TEXT NOT NULL DEFAULT '',
                    recent_events TEXT NOT NULL DEFAULT '',
                    analyzed_at INTEGER NOT NULL DEFAULT 0,
                    updated_at INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_guardian_events_timestamp ON guardian_events(timestamp DESC)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_guardian_events_fingerprint ON guardian_events(fingerprint)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_guardian_events_pending ON guardian_events(analysis_state, analysis_next_attempt_at)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_guardian_bugs_fingerprint ON guardian_bugs(fingerprint)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_guardian_bugs_status ON guardian_bugs(status)")
        }
    }
}

private fun Cursor.toGuardianEvent(): GuardianEvent = GuardianEvent(
    id = getLong(getColumnIndexOrThrow("id")),
    errorId = getString(getColumnIndexOrThrow("error_id")).orEmpty(),
    timestamp = getLong(getColumnIndexOrThrow("timestamp")),
    lastSeen = getLong(getColumnIndexOrThrow("last_seen")),
    severity = GuardianSeverity.fromStored(getString(getColumnIndexOrThrow("severity"))),
    component = GuardianComponent.fromStored(getString(getColumnIndexOrThrow("component"))),
    message = getString(getColumnIndexOrThrow("message")).orEmpty(),
    detail = getString(getColumnIndexOrThrow("detail")).orEmpty(),
    exceptionType = getString(getColumnIndexOrThrow("exception_type")).orEmpty(),
    stackTrace = getString(getColumnIndexOrThrow("stack_trace")).orEmpty(),
    appVersion = getString(getColumnIndexOrThrow("app_version")).orEmpty(),
    androidVersion = getString(getColumnIndexOrThrow("android_version")).orEmpty(),
    deviceModel = getString(getColumnIndexOrThrow("device_model")).orEmpty(),
    agent = getString(getColumnIndexOrThrow("agent")).orEmpty(),
    provider = getString(getColumnIndexOrThrow("provider")).orEmpty(),
    model = getString(getColumnIndexOrThrow("model")).orEmpty(),
    voiceEngine = getString(getColumnIndexOrThrow("voice_engine")).orEmpty(),
    httpCode = getColumnIndexOrThrow("http_code").let { idx ->
        if (isNull(idx)) null else getInt(idx)
    },
    threadName = getString(getColumnIndexOrThrow("thread_name")).orEmpty(),
    fingerprint = getString(getColumnIndexOrThrow("fingerprint")).orEmpty(),
    recentEvents = getString(getColumnIndexOrThrow("recent_events")).orEmpty(),
    analysisState = GuardianAnalysisState.fromStored(getString(getColumnIndexOrThrow("analysis_state"))),
    analysisAttempts = getInt(getColumnIndexOrThrow("analysis_attempts")),
    analysisNextAttemptAt = getLong(getColumnIndexOrThrow("analysis_next_attempt_at")),
    occurrences = getInt(getColumnIndexOrThrow("occurrences")).coerceAtLeast(1),
)

private fun Cursor.toGuardianBug(): GuardianBug = GuardianBug(
    id = getLong(getColumnIndexOrThrow("id")),
    errorId = getString(getColumnIndexOrThrow("error_id")).orEmpty(),
    eventId = getLong(getColumnIndexOrThrow("event_id")),
    fingerprint = getString(getColumnIndexOrThrow("fingerprint")).orEmpty(),
    title = getString(getColumnIndexOrThrow("title")).orEmpty(),
    timestamp = getLong(getColumnIndexOrThrow("timestamp")),
    lastSeen = getLong(getColumnIndexOrThrow("last_seen")),
    occurrences = getInt(getColumnIndexOrThrow("occurrences")).coerceAtLeast(1),
    severity = GuardianSeverity.fromStored(getString(getColumnIndexOrThrow("severity"))),
    component = GuardianComponent.fromStored(getString(getColumnIndexOrThrow("component"))),
    description = getString(getColumnIndexOrThrow("description")).orEmpty(),
    probableRootCause = getString(getColumnIndexOrThrow("probable_root_cause")).orEmpty(),
    technicalExplanation = getString(getColumnIndexOrThrow("technical_explanation")).orEmpty(),
    suggestedFix = getString(getColumnIndexOrThrow("suggested_fix")).orEmpty(),
    fileOrClass = getString(getColumnIndexOrThrow("file_or_class")).orEmpty(),
    confidence = getInt(getColumnIndexOrThrow("confidence")),
    reproductionSteps = getString(getColumnIndexOrThrow("reproduction_steps")).orEmpty(),
    status = GuardianBugStatus.fromStored(getString(getColumnIndexOrThrow("status"))),
    modelLabel = getString(getColumnIndexOrThrow("model_label")).orEmpty(),
    agent = getString(getColumnIndexOrThrow("agent")).orEmpty(),
    provider = getString(getColumnIndexOrThrow("provider")).orEmpty(),
    voiceEngine = getString(getColumnIndexOrThrow("voice_engine")).orEmpty(),
    httpCode = getColumnIndexOrThrow("http_code").let { idx ->
        if (isNull(idx)) null else getInt(idx)
    },
    exceptionType = getString(getColumnIndexOrThrow("exception_type")).orEmpty(),
    stackTrace = getString(getColumnIndexOrThrow("stack_trace")).orEmpty(),
    recentEvents = getString(getColumnIndexOrThrow("recent_events")).orEmpty(),
    analyzedAt = getLong(getColumnIndexOrThrow("analyzed_at")),
    updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
)
