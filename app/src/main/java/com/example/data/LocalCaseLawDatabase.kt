package com.example.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.example.ai.optCleanString
import com.example.ai.ResilientDns
import com.example.model.CorpusImportResult
import com.example.model.FederatedFeedEntry
import com.example.model.LocalCaseLawRecord
import com.example.model.LocalCorpusBucket
import com.example.model.LocalCorpusStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

private const val TAG = "LocalCaseLawDB"
private const val DB_NAME = "ew_local_case_law.db"
private const val DB_VERSION = 2

class LocalCaseLawSqliteHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS case_law_docs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                doc_key TEXT UNIQUE NOT NULL,
                corpus_name TEXT NOT NULL,
                title TEXT NOT NULL,
                citation TEXT NOT NULL,
                court TEXT NOT NULL,
                decision_year INTEGER NOT NULL DEFAULT 0,
                published_date TEXT NOT NULL,
                url TEXT NOT NULL,
                summary TEXT NOT NULL,
                full_text_excerpt TEXT NOT NULL,
                cited_cases TEXT NOT NULL,
                is_user_corpus INTEGER NOT NULL DEFAULT 0,
                added_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_case_law_corpus ON case_law_docs(corpus_name)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_case_law_user_year ON case_law_docs(is_user_corpus DESC, decision_year DESC)"
        )
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS case_law_fts USING fts4(
                title,
                citation,
                court,
                summary,
                full_text_excerpt,
                cited_cases,
                tokenize=unicode61
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("DROP TABLE IF EXISTS case_law_fts")
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS case_law_fts USING fts4(
                    title,
                    citation,
                    court,
                    summary,
                    full_text_excerpt,
                    cited_cases,
                    tokenize=unicode61
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO case_law_fts(docid, title, citation, court, summary, full_text_excerpt, cited_cases)
                SELECT id, title, citation, court, summary, full_text_excerpt, cited_cases FROM case_law_docs
                """.trimIndent()
            )
        } else {
            db.execSQL("DROP TABLE IF EXISTS case_law_fts")
            db.execSQL("DROP TABLE IF EXISTS case_law_docs")
            onCreate(db)
        }
    }
}

class LocalCaseLawRepository private constructor(private val appContext: Context) {

    private val helper = LocalCaseLawSqliteHelper(appContext)
    private val httpClient = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .build()

    private val _stats = MutableStateFlow(LocalCorpusStats())
    val stats: StateFlow<LocalCorpusStats> = _stats.asStateFlow()

    init {
        refreshStatsSync()
    }

    private fun refreshStatsSync() {
        runCatching {
            val db = helper.readableDatabase
            val buckets = mutableListOf<LocalCorpusBucket>()
            var total = 0
            var userCount = 0
            var autoCount = 0
            db.rawQuery(
                """
                SELECT corpus_name, MAX(is_user_corpus) AS user_flag, COUNT(*) AS cnt
                FROM case_law_docs
                GROUP BY corpus_name
                ORDER BY user_flag DESC, cnt DESC, corpus_name ASC
                """.trimIndent(),
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0) ?: "Unknown"
                    val isUser = cursor.getInt(1) == 1
                    val count = cursor.getInt(2)
                    buckets += LocalCorpusBucket(name, count, isUser)
                    total += count
                    if (isUser) userCount += count else autoCount += count
                }
            }
            _stats.value = LocalCorpusStats(
                totalCount = total,
                userCorpusCount = userCount,
                autoCachedCount = autoCount,
                buckets = buckets
            )
        }
    }

    suspend fun refreshStats() = withContext(Dispatchers.IO) {
        refreshStatsSync()
    }

    suspend fun upsertRecords(
        records: List<LocalCaseLawRecord>,
        isUserCorpus: Boolean
    ): Int = withContext(Dispatchers.IO) {
        if (records.isEmpty()) return@withContext 0
        val db = helper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (rec in records) {
                val cleanTitle = rec.title.trim().take(260)
                val cleanExcerpt = rec.fullTextExcerpt.trim().take(10_000)
                val cleanSummary = rec.summary.trim().take(480)
                if (cleanTitle.isBlank() && cleanExcerpt.isBlank()) continue
                val key = rec.docKey.ifBlank {
                    sha256Short("${rec.corpusName}|${rec.url}|$cleanTitle|${rec.citation}")
                }
                val resolvedTitle = cleanTitle.ifBlank {
                    cleanExcerpt.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: "Untitled Case"
                }
                val resolvedYear = rec.decisionYear.takeIf { it > 0 }
                    ?: extractYear("$resolvedTitle ${rec.citation} ${rec.publishedDate}")

                var existingId: Long? = null
                db.rawQuery(
                    "SELECT id FROM case_law_docs WHERE doc_key = ? LIMIT 1",
                    arrayOf(key)
                ).use { c ->
                    if (c.moveToFirst()) {
                        existingId = c.getLong(0)
                    }
                }

                val values = ContentValues().apply {
                    put("doc_key", key)
                    put("corpus_name", rec.corpusName.ifBlank { "Open Research Corpus" })
                    put("title", resolvedTitle)
                    put("citation", rec.citation.trim().take(240))
                    put("court", rec.court.trim().take(120))
                    put("decision_year", resolvedYear)
                    put("published_date", rec.publishedDate.trim().take(32))
                    put("url", rec.url.trim().take(400))
                    put("summary", cleanSummary)
                    put("full_text_excerpt", cleanExcerpt)
                    put("cited_cases", rec.citedCases.trim().take(600))
                    put("is_user_corpus", if (isUserCorpus) 1 else 0)
                    put("added_at_millis", rec.addedAtMillis)
                }

                val rowId: Long = if (existingId != null) {
                    db.update("case_law_docs", values, "id = ?", arrayOf(existingId.toString()))
                    db.delete("case_law_fts", "docid = ?", arrayOf(existingId.toString()))
                    existingId!!
                } else {
                    db.insert("case_law_docs", null, values)
                }

                if (rowId > 0L) {
                    val ftsValues = ContentValues().apply {
                        put("docid", rowId)
                        put("title", resolvedTitle)
                        put("citation", rec.citation.trim().take(240))
                        put("court", rec.court.trim().take(120))
                        put("summary", cleanSummary)
                        put("full_text_excerpt", cleanExcerpt)
                        put("cited_cases", rec.citedCases.trim().take(600))
                    }
                    db.insert("case_law_fts", null, ftsValues)
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshStatsSync()
        inserted
    }

    suspend fun searchLocalCorpus(
        queries: List<String>,
        maxResults: Int = 6
    ): List<FederatedFeedEntry> = withContext(Dispatchers.IO) {
        val tokens = extractSearchTokens(queries)
        if (tokens.isEmpty()) return@withContext emptyList()

        val db = helper.readableDatabase
        val hits = linkedMapOf<String, FederatedFeedEntry>()

        // 1. Try precision FTS4 AND-first on top 3 keywords, then broad FTS4 OR match
        val narrowExpr = tokens.take(3).joinToString(" ") { "$it*" }
        val broadExpr = tokens.take(8).joinToString(" OR ") { "$it*" }

        fun runFtsQuery(matchExpr: String) {
            if (matchExpr.isBlank() || hits.size >= maxResults) return
            runCatching {
                db.rawQuery(
                    """
                    SELECT d.doc_key, d.corpus_name, d.title, d.citation, d.court,
                           d.decision_year, d.published_date, d.url, d.summary,
                           d.full_text_excerpt, d.cited_cases, d.is_user_corpus
                    FROM case_law_fts f
                    JOIN case_law_docs d ON d.id = f.docid
                    WHERE case_law_fts MATCH ?
                    ORDER BY d.is_user_corpus DESC, d.decision_year DESC, d.added_at_millis DESC
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf(matchExpr, (maxResults * 2).toString())
                ).use { cursor ->
                    while (cursor.moveToNext() && hits.size < maxResults) {
                        val docKey = cursor.getString(0) ?: continue
                        if (hits.containsKey(docKey)) continue
                        val corpusName = cursor.getString(1).orEmpty()
                        val title = cursor.getString(2).orEmpty()
                        val citation = cursor.getString(3).orEmpty()
                        val court = cursor.getString(4).orEmpty()
                        val year = cursor.getInt(5)
                        val published = cursor.getString(6).orEmpty()
                        val url = cursor.getString(7).orEmpty()
                        val summary = cursor.getString(8).orEmpty()
                        val excerpt = cursor.getString(9).orEmpty()
                        val cited = cursor.getString(10).orEmpty()
                        val isUser = cursor.getInt(11) == 1

                        val displayTitle = if (citation.isNotBlank() && !title.contains(citation, ignoreCase = true)) {
                            "$title ($citation)"
                        } else {
                            title
                        }
                        val snippet = buildFocusedSnippet(
                            summary = summary,
                            fullText = excerpt,
                            citedCases = cited,
                            tokens = tokens
                        )
                        hits[docKey] = FederatedFeedEntry(
                            sweepSource = if (isUser) "Local Open Corpus ($corpusName)" else "Local Cached Case Law ($corpusName)",
                            title = displayTitle,
                            url = url,
                            courtOrLegislationType = court.ifBlank { if (isUser) "Open Research Corpus" else "Judgment" },
                            publishedOrUpdated = published.ifBlank { if (year > 0) year.toString() else "" },
                            summary = snippet
                        )
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "FTS4 search failed for '$matchExpr': ${err.message}")
            }
        }

        if (tokens.size >= 2) {
            runFtsQuery(narrowExpr)
        }
        runFtsQuery(broadExpr)

        hits.values.toList()
    }

    suspend fun findReverseCitations(
        targetCitationOrName: String,
        maxResults: Int = 6
    ): List<FederatedFeedEntry> = withContext(Dispatchers.IO) {
        val cleaned = targetCitationOrName.trim()
        if (cleaned.length < 4) return@withContext emptyList()
        val likeNeedle = "%${cleaned.lowercase()}%"
        val db = helper.readableDatabase
        val hits = linkedMapOf<String, FederatedFeedEntry>()
        runCatching {
            db.rawQuery(
                """
                SELECT doc_key, corpus_name, title, citation, court, decision_year,
                       published_date, url, summary, full_text_excerpt, cited_cases, is_user_corpus
                FROM case_law_docs
                WHERE (LOWER(cited_cases) LIKE ? OR LOWER(full_text_excerpt) LIKE ?)
                  AND LOWER(title) NOT LIKE ?
                ORDER BY is_user_corpus DESC, decision_year DESC
                LIMIT ?
                """.trimIndent(),
                arrayOf(likeNeedle, likeNeedle, "%${cleaned.take(24).lowercase()}%", maxResults.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val docKey = cursor.getString(0) ?: continue
                    val corpusName = cursor.getString(1).orEmpty()
                    val title = cursor.getString(2).orEmpty()
                    val citation = cursor.getString(3).orEmpty()
                    val court = cursor.getString(4).orEmpty()
                    val year = cursor.getInt(5)
                    val published = cursor.getString(6).orEmpty()
                    val url = cursor.getString(7).orEmpty()
                    val summary = cursor.getString(8).orEmpty()
                    val excerpt = cursor.getString(9).orEmpty()
                    val cited = cursor.getString(10).orEmpty()
                    val isUser = cursor.getInt(11) == 1
                    val displayTitle = if (citation.isNotBlank() && !title.contains(citation, ignoreCase = true)) {
                        "$title ($citation)"
                    } else {
                        title
                    }
                    val contextSnippet = extractSentenceAroundNeedle(excerpt, cleaned)
                        ?: summary.ifBlank { "Cites $cleaned${if (cited.isNotBlank()) " · Cited authorities: $cited" else ""}" }
                    hits[docKey] = FederatedFeedEntry(
                        sweepSource = if (isUser) "Local Open Corpus ($corpusName)" else "Local Cached Case Law ($corpusName)",
                        title = displayTitle,
                        url = url,
                        courtOrLegislationType = court.ifBlank { "Offline Judgment" },
                        publishedOrUpdated = published.ifBlank { if (year > 0) year.toString() else "" },
                        summary = contextSnippet.take(320)
                    )
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Reverse-citation lookup failed: ${err.message}")
        }
        hits.values.toList()
    }

    private fun extractSentenceAroundNeedle(text: String, needle: String): String? {
        val idx = text.indexOf(needle, ignoreCase = true)
        if (idx < 0) return null
        val start = (idx - 110).coerceAtLeast(0)
        val end = (idx + needle.length + 170).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return "$prefix${text.substring(start, end).replace(Regex("\\s+"), " ").trim()}$suffix"
    }

    suspend fun clearCorpus(corpusName: String? = null) = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            if (corpusName.isNullOrBlank()) {
                db.delete("case_law_fts", null, null)
                db.delete("case_law_docs", null, null)
            } else {
                val ids = mutableListOf<String>()
                db.rawQuery(
                    "SELECT id FROM case_law_docs WHERE corpus_name = ?",
                    arrayOf(corpusName)
                ).use { c ->
                    while (c.moveToNext()) {
                        ids += c.getLong(0).toString()
                    }
                }
                for (id in ids) {
                    db.delete("case_law_fts", "docid = ?", arrayOf(id))
                }
                db.delete("case_law_docs", "corpus_name = ?", arrayOf(corpusName))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshStatsSync()
    }

    suspend fun importFromUrl(
        corpusName: String,
        url: String,
        maxRecords: Int = 8_000
    ): CorpusImportResult = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) {
            "Corpus URL must start with http:// or https://"
        }
        val request = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "EWLegalResearchWorkstation/1.0 (Android)")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Download failed (HTTP ${response.code}) from $cleanUrl")
            }
            val body = response.body ?: throw IllegalStateException("Empty download response from $cleanUrl")
            val fileName = cleanUrl.substringBefore('?').substringAfterLast('/', "corpus.jsonl")
            body.byteStream().use { stream ->
                importFromStreamInternal(
                    corpusName = corpusName,
                    fileName = fileName,
                    inputStream = stream,
                    maxRecords = maxRecords
                )
            }
        }
    }

    suspend fun importFromStream(
        corpusName: String,
        fileName: String,
        inputStream: InputStream,
        maxRecords: Int = 20_000
    ): CorpusImportResult = withContext(Dispatchers.IO) {
        importFromStreamInternal(corpusName, fileName, inputStream, maxRecords)
    }

    private suspend fun importFromStreamInternal(
        corpusName: String,
        fileName: String,
        inputStream: InputStream,
        maxRecords: Int
    ): CorpusImportResult {
        val cleanCorpusName = corpusName.trim().ifBlank {
            fileName.substringBeforeLast('.').ifBlank { "Open Research Corpus" }
        }
        val lower = fileName.lowercase()

        return when {
            lower.endsWith(".zip") -> importZipStream(cleanCorpusName, inputStream, maxRecords)
            lower.endsWith(".db") || lower.endsWith(".sqlite") || lower.endsWith(".sqlite3") ->
                importExternalSqliteStream(cleanCorpusName, inputStream, maxRecords)
            lower.endsWith(".xml") -> {
                val xmlText = inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                val rec = parseXmlDocumentToRecord(cleanCorpusName, fileName, xmlText)
                if (rec != null) {
                    val added = upsertRecords(listOf(rec), isUserCorpus = true)
                    CorpusImportResult(cleanCorpusName, added, if (added == 0) 1 else 0)
                } else {
                    CorpusImportResult(cleanCorpusName, 0, 1)
                }
            }
            lower.endsWith(".jsonl") || lower.endsWith(".ndjson") ->
                importJsonLinesStream(cleanCorpusName, inputStream, maxRecords)
            lower.endsWith(".json") ->
                importJsonAutoDetectStream(cleanCorpusName, fileName, inputStream, maxRecords)
            else -> {
                // Peek first non-whitespace byte: JSONL/JSON vs plain text judgment
                val bytes = inputStream.readBytes()
                val text = bytes.toString(StandardCharsets.UTF_8).trim()
                when {
                    text.startsWith("{") && text.contains("\n{") ->
                        importJsonLinesStream(cleanCorpusName, ByteArrayInputStream(bytes), maxRecords)
                    text.startsWith("{") || text.startsWith("[") ->
                        importJsonAutoDetectStream(cleanCorpusName, fileName, ByteArrayInputStream(bytes), maxRecords)
                    text.startsWith("<") -> {
                        val rec = parseXmlDocumentToRecord(cleanCorpusName, fileName, text)
                        val added = if (rec != null) upsertRecords(listOf(rec), isUserCorpus = true) else 0
                        CorpusImportResult(cleanCorpusName, added, if (added == 0) 1 else 0)
                    }
                    text.isNotBlank() -> {
                        val rec = parsePlainTextRecord(cleanCorpusName, fileName, text)
                        val added = upsertRecords(listOf(rec), isUserCorpus = true)
                        CorpusImportResult(cleanCorpusName, added, 0)
                    }
                    else -> CorpusImportResult(cleanCorpusName, 0, 1)
                }
            }
        }
    }

    private suspend fun importZipStream(
        corpusName: String,
        inputStream: InputStream,
        maxRecords: Int
    ): CorpusImportResult {
        var totalImported = 0
        var totalSkipped = 0
        var truncated = false
        ZipInputStream(inputStream).use { zis ->
            while (totalImported < maxRecords) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) continue
                val entryName = entry.name.lowercase()
                val remaining = maxRecords - totalImported
                val nonClosingStream = object : InputStream() {
                    override fun read(): Int = zis.read()
                    override fun read(b: ByteArray, off: Int, len: Int): Int = zis.read(b, off, len)
                }
                val res = when {
                    entryName.endsWith(".jsonl") || entryName.endsWith(".ndjson") ->
                        importJsonLinesStream(corpusName, nonClosingStream, remaining)
                    entryName.endsWith(".json") ->
                        importJsonAutoDetectStream(corpusName, entry.name, nonClosingStream, remaining)
                    entryName.endsWith(".xml") -> {
                        val xmlText = nonClosingStream.bufferedReader(StandardCharsets.UTF_8).readText()
                        val rec = parseXmlDocumentToRecord(corpusName, entry.name, xmlText)
                        val added = if (rec != null) upsertRecords(listOf(rec), isUserCorpus = true) else 0
                        CorpusImportResult(corpusName, added, if (added == 0) 1 else 0)
                    }
                    entryName.endsWith(".txt") -> {
                        val txt = nonClosingStream.bufferedReader(StandardCharsets.UTF_8).readText()
                        if (txt.isNotBlank()) {
                            val added = upsertRecords(listOf(parsePlainTextRecord(corpusName, entry.name, txt)), isUserCorpus = true)
                            CorpusImportResult(corpusName, added, 0)
                        } else {
                            CorpusImportResult(corpusName, 0, 1)
                        }
                    }
                    else -> CorpusImportResult(corpusName, 0, 0)
                }
                totalImported += res.importedCount
                totalSkipped += res.skippedCount
                if (res.truncatedByLimit || totalImported >= maxRecords) {
                    truncated = true
                }
                zis.closeEntry()
            }
        }
        return CorpusImportResult(corpusName, totalImported, totalSkipped, truncated)
    }

    private suspend fun importExternalSqliteStream(
        corpusName: String,
        inputStream: InputStream,
        maxRecords: Int
    ): CorpusImportResult {
        val tempFile = File.createTempFile("corpus_import_", ".db", appContext.cacheDir)
        try {
            tempFile.outputStream().use { out -> inputStream.copyTo(out) }
            val extDb = SQLiteDatabase.openDatabase(tempFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            var imported = 0
            var skipped = 0
            try {
                val tables = mutableListOf<String>()
                extDb.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '%_fts%'",
                    null
                ).use { c ->
                    while (c.moveToNext()) {
                        c.getString(0)?.let { tables += it }
                    }
                }
                val batch = mutableListOf<LocalCaseLawRecord>()
                for (table in tables) {
                    if (imported >= maxRecords) break
                    extDb.rawQuery("SELECT * FROM \"$table\" LIMIT $maxRecords", null).use { rowCursor ->
                        val colIndex = rowCursor.columnNames.withIndex().associate { (idx, col) -> col.lowercase() to idx }
                        fun col(vararg names: String): String {
                            for (n in names) {
                                val i = colIndex[n.lowercase()]
                                if (i != null && !rowCursor.isNull(i)) {
                                    val v = rowCursor.getString(i).orEmpty().trim()
                                    if (v.isNotBlank()) return v
                                }
                            }
                            return ""
                        }
                        while (rowCursor.moveToNext() && imported + batch.size < maxRecords) {
                            val text = col("full_text_excerpt", "text", "raw_text", "body", "content", "judgment_text", "reasons")
                            val title = col("title", "case_name", "casename", "name", "case_id", "id")
                            if (text.isBlank() && title.isBlank()) {
                                skipped++
                                continue
                            }
                            val citation = col("citation", "oscola_citation", "oscolacitation", "neutral_citation")
                            val court = col("court", "court_name", "courtname")
                            val date = col("published_date", "date", "judgment_date", "created_timestamp", "decision_year")
                            val url = col("url", "uri", "link")
                            val summary = col("summary", "headnote", "ratio", "ratio_decidendi")
                            val cited = col("cited_cases", "precedent_references")
                            batch += buildRecordFromTextFields(
                                corpusName = corpusName,
                                fallbackTitle = title.ifBlank { "$corpusName #$imported" },
                                title = title,
                                citation = citation,
                                court = court,
                                date = date,
                                url = url,
                                summary = summary,
                                bodyText = text,
                                citedCases = cited,
                                isUserCorpus = true
                            )
                            if (batch.size >= 250) {
                                imported += upsertRecords(batch, isUserCorpus = true)
                                batch.clear()
                            }
                        }
                    }
                }
                if (batch.isNotEmpty()) {
                    imported += upsertRecords(batch, isUserCorpus = true)
                }
            } finally {
                extDb.close()
            }
            return CorpusImportResult(corpusName, imported, skipped, imported >= maxRecords)
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun importJsonLinesStream(
        corpusName: String,
        inputStream: InputStream,
        maxRecords: Int
    ): CorpusImportResult {
        var imported = 0
        var skipped = 0
        var truncated = false
        val batch = mutableListOf<LocalCaseLawRecord>()
        val reader = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8))
        var line = reader.readLine()
        while (line != null) {
            val trimmed = line.trim()
            if (trimmed.startsWith("{")) {
                val obj = runCatching { JSONObject(trimmed) }.getOrNull()
                val rec = obj?.let { jsonObjectToRecord(corpusName, it) }
                if (rec != null) {
                    batch += rec
                    if (batch.size >= 250) {
                        imported += upsertRecords(batch, isUserCorpus = true)
                        batch.clear()
                    }
                    if (imported + batch.size >= maxRecords) {
                        truncated = true
                        break
                    }
                } else {
                    skipped++
                }
            }
            line = reader.readLine()
        }
        if (batch.isNotEmpty()) {
            imported += upsertRecords(batch, isUserCorpus = true)
        }
        return CorpusImportResult(corpusName, imported, skipped, truncated)
    }

    private suspend fun importJsonAutoDetectStream(
        corpusName: String,
        fileName: String,
        inputStream: InputStream,
        maxRecords: Int
    ): CorpusImportResult {
        val raw = inputStream.bufferedReader(StandardCharsets.UTF_8).readText().trim()
        if (raw.isBlank()) return CorpusImportResult(corpusName, 0, 1)

        // Check if actually multi-line JSONL inside a .json file (common in Hugging Face exports!)
        if (raw.startsWith("{") && raw.contains("\n{")) {
            val secondBraceLine = raw.lineSequence().drop(1).firstOrNull { it.trim().startsWith("{") }
            if (secondBraceLine != null) {
                return importJsonLinesStream(corpusName, ByteArrayInputStream(raw.toByteArray(StandardCharsets.UTF_8)), maxRecords)
            }
        }

        val parsed = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
        val array = when (parsed) {
            is JSONArray -> parsed
            is JSONObject -> parsed.optJSONArray("cases")
                ?: parsed.optJSONArray("records")
                ?: parsed.optJSONArray("data")
                ?: parsed.optJSONArray("documents")
                ?: parsed.optJSONArray("rows")
                ?: JSONArray().put(parsed)
            else -> null
        } ?: return CorpusImportResult(corpusName, 0, 1)

        var imported = 0
        var skipped = 0
        val batch = mutableListOf<LocalCaseLawRecord>()
        val limit = minOf(array.length(), maxRecords)
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i)
            val rec = obj?.let { jsonObjectToRecord(corpusName, it) }
            if (rec != null) {
                batch += rec
                if (batch.size >= 250) {
                    imported += upsertRecords(batch, isUserCorpus = true)
                    batch.clear()
                }
            } else {
                skipped++
            }
        }
        if (batch.isNotEmpty()) {
            imported += upsertRecords(batch, isUserCorpus = true)
        }
        return CorpusImportResult(corpusName, imported, skipped, array.length() > maxRecords)
    }

    internal fun jsonObjectToRecord(corpusName: String, obj: JSONObject): LocalCaseLawRecord? {
        val sectionsObj = obj.optJSONObject("sections")
        val textParts = listOf(
            obj.optCleanString("text"),
            obj.optCleanString("raw_text"),
            obj.optCleanString("body"),
            obj.optCleanString("content"),
            obj.optCleanString("judgment_text"),
            obj.optCleanString("reasons"),
            sectionsObj?.optCleanString("facts").orEmpty(),
            sectionsObj?.optCleanString("claims").orEmpty(),
            sectionsObj?.optCleanString("reasons").orEmpty()
        ).filter { it.isNotBlank() }

        val rawBody = textParts.joinToString("\n\n").trim()
        val explicitTitle = listOf(
            obj.optCleanString("title"),
            obj.optCleanString("caseName"),
            obj.optCleanString("case_name"),
            obj.optCleanString("name"),
            obj.optCleanString("case_id"),
            obj.optCleanString("id")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        if (rawBody.isBlank() && explicitTitle.isBlank()) return null

        val citation = listOf(
            obj.optCleanString("citation"),
            obj.optCleanString("oscolaCitation"),
            obj.optCleanString("neutral_citation"),
            obj.optCleanString("neutralCitation")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val court = listOf(
            obj.optCleanString("court"),
            obj.optCleanString("courtName"),
            obj.optCleanString("court_name")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val date = listOf(
            obj.optCleanString("published_date"),
            obj.optCleanString("judgment_date"),
            obj.optCleanString("date"),
            obj.optCleanString("created_timestamp"),
            obj.optCleanString("decisionYear")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val url = listOf(
            obj.optCleanString("url"),
            obj.optCleanString("uri"),
            obj.optCleanString("link")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val summary = listOf(
            obj.optCleanString("summary"),
            obj.optCleanString("headnote"),
            obj.optCleanString("ratioDecidendi"),
            obj.optCleanString("ratio"),
            obj.optCleanString("case_outcome"),
            obj.optCleanString("outcome")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val citedArr = obj.optJSONArray("precedent_references") ?: obj.optJSONArray("citedCases")
        val citedCases = if (citedArr != null) {
            (0 until minOf(citedArr.length(), 10))
                .mapNotNull { citedArr.optString(it, "").trim().takeIf { s -> s.isNotBlank() } }
                .joinToString("; ")
        } else {
            obj.optCleanString("cited_cases")
        }

        return buildRecordFromTextFields(
            corpusName = corpusName,
            fallbackTitle = explicitTitle,
            title = explicitTitle,
            citation = citation,
            court = court,
            date = date,
            url = url,
            summary = summary,
            bodyText = rawBody,
            citedCases = citedCases,
            isUserCorpus = true
        )
    }

    internal fun parseXmlDocumentToRecord(
        corpusName: String,
        fileName: String,
        xml: String
    ): LocalCaseLawRecord? {
        if (xml.isBlank()) return null
        val titleMatch = Regex("""<FRBRname[^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(xml)
            ?: Regex("""<docTitle[^>]*>(.*?)</docTitle>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(xml)
            ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(xml)
        val citeMatch = Regex("""<uk:cite[^>]*>(.*?)</uk:cite>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(xml)
        val courtMatch = Regex("""<uk:court[^>]*>(.*?)</uk:court>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(xml)
        val dateMatch = Regex("""<FRBRdate[^>]*date=["'](\d{4}-\d{2}-\d{2})["']""", RegexOption.IGNORE_CASE).find(xml)
        val uriMatch = Regex("""<FRBRuri[^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(xml)

        val plainText = xml.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
        if (plainText.isBlank()) return null

        val title = titleMatch?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), " ")?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: fileName.substringAfterLast('/').substringBeforeLast('.')

        return buildRecordFromTextFields(
            corpusName = corpusName,
            fallbackTitle = title,
            title = title,
            citation = citeMatch?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty(),
            court = courtMatch?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty(),
            date = dateMatch?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            url = uriMatch?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            summary = plainText.take(360),
            bodyText = plainText,
            citedCases = "",
            isUserCorpus = true
        )
    }

    private fun parsePlainTextRecord(
        corpusName: String,
        fileName: String,
        text: String
    ): LocalCaseLawRecord {
        val cleanName = fileName.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Imported Case" }
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(160).orEmpty()
        return buildRecordFromTextFields(
            corpusName = corpusName,
            fallbackTitle = cleanName,
            title = firstLine.ifBlank { cleanName },
            citation = "",
            court = "",
            date = "",
            url = "",
            summary = text.replace(Regex("\\s+"), " ").trim().take(360),
            bodyText = text,
            citedCases = "",
            isUserCorpus = true
        )
    }

    private fun buildRecordFromTextFields(
        corpusName: String,
        fallbackTitle: String,
        title: String,
        citation: String,
        court: String,
        date: String,
        url: String,
        summary: String,
        bodyText: String,
        citedCases: String,
        isUserCorpus: Boolean
    ): LocalCaseLawRecord {
        val normalizedBody = bodyText.replace(Regex("\\s+"), " ").trim()
        val inferredTitle = title.ifBlank {
            fallbackTitle.ifBlank {
                normalizedBody.take(110).substringBefore("[").trim().ifBlank { "UK Judgment" }
            }
        }
        val inferredCitation = citation.ifBlank {
            Regex("""\[\d{4}]\s+(?:UKSC|UKHL|EWCA\s+(?:Civ|Crim)|EWHC|UKUT|UKEAT|UKPC|CSIH|CSOH)\s+\d+(?:\s*\([^)]+\))?""")
                .find("$inferredTitle ${normalizedBody.take(500)}")?.value.orEmpty()
        }
        val inferredCourt = court.ifBlank {
            inferCourtFromText("$inferredTitle $inferredCitation $url")
        }
        val year = extractYear("$date $inferredCitation $inferredTitle ${normalizedBody.take(400)}")
        val resolvedSummary = summary.ifBlank { normalizedBody.take(380) }

        return LocalCaseLawRecord(
            docKey = sha256Short("$corpusName|$url|$inferredTitle|$inferredCitation"),
            corpusName = corpusName,
            title = inferredTitle,
            citation = inferredCitation,
            court = inferredCourt,
            decisionYear = year,
            publishedDate = date.take(10),
            url = url,
            summary = resolvedSummary,
            fullTextExcerpt = normalizedBody.take(10_000),
            citedCases = citedCases,
            isUserCorpus = isUserCorpus
        )
    }

    private fun extractSearchTokens(queries: List<String>): List<String> {
        val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "what", "when", "where", "which",
            "who", "whom", "whose", "into", "onto", "upon", "have", "has", "had", "were", "was",
            "are", "will", "would", "could", "should", "can", "may", "might", "about", "after",
            "before", "under", "over", "between", "against", "without", "within", "there", "their",
            "them", "they", "then", "than", "also", "only", "just", "very", "some", "such", "other",
            "english", "welsh", "wales", "england", "case", "cases", "law", "legal", "court"
        )
        return queries
            .joinToString(" ")
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 && it !in stopWords }
            .distinct()
    }

    private fun buildFocusedSnippet(
        summary: String,
        fullText: String,
        citedCases: String,
        tokens: List<String>
    ): String {
        val source = fullText.ifBlank { summary }
        if (source.isBlank()) return ""
        val lower = source.lowercase()
        val firstMatchIdx = tokens
            .mapNotNull { tok -> lower.indexOf(tok).takeIf { it >= 0 } }
            .minOrNull()
        val window = if (firstMatchIdx != null && source.length > 300) {
            val start = (firstMatchIdx - 80).coerceAtLeast(0)
            val end = (start + 320).coerceAtMost(source.length)
            val prefix = if (start > 0) "…" else ""
            val suffix = if (end < source.length) "…" else ""
            "$prefix${source.substring(start, end).trim()}$suffix"
        } else {
            summary.ifBlank { source.take(320) }
        }
        return if (citedCases.isNotBlank()) {
            "$window [Cites: ${citedCases.take(140)}]"
        } else {
            window
        }
    }

    private fun extractYear(text: String): Int {
        val match = Regex("""\b(1[6-9]\d{2}|20\d{2})\b""").find(text)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun inferCourtFromText(text: String): String {
        val upper = text.uppercase()
        return when {
            "UKSC" in upper -> "UK Supreme Court"
            "UKHL" in upper -> "House of Lords"
            "EWCA" in upper -> "Court of Appeal"
            "EWHC" in upper -> "High Court"
            "UKUT" in upper -> "Upper Tribunal"
            "UKEAT" in upper || "EAT" in upper -> "Employment Appeal Tribunal"
            "UKET" in upper || "EMPLOYMENT-TRIBUNAL" in upper -> "Employment Tribunal"
            "UKPC" in upper -> "Privy Council"
            else -> ""
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    companion object {
        @Volatile
        private var INSTANCE: LocalCaseLawRepository? = null

        fun getInstance(context: Context): LocalCaseLawRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LocalCaseLawRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
