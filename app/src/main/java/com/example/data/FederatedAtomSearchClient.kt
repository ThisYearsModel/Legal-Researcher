package com.example.data

import android.util.Log
import android.util.Xml
import com.example.model.FederatedFeedEntry
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.LocalCaseLawRecord
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "FederatedAtomClient"

class FederatedAtomSearchClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    data class FederatedSweepBundle(
        val tnaEntries: List<FederatedFeedEntry>,
        val legislationEntries: List<FederatedFeedEntry>,
        val citedAuthoritiesInTna: List<String> = emptyList(),
        val bailiiWebGroundingEntries: List<FederatedFeedEntry> = emptyList(),
        val tavilyQueriesExecuted: List<String> = emptyList(),
        val localCorpusEntries: List<FederatedFeedEntry> = emptyList(),
        val govUkTribunalEntries: List<FederatedFeedEntry> = emptyList(),
        val judiciaryEntries: List<FederatedFeedEntry> = emptyList(),
        val eurLexEntries: List<FederatedFeedEntry> = emptyList(),
        val skippedExternalGroundingForLocalSavings: Boolean = false
    )

    fun extractLocalSearchHints(query: String): IssueFraming {
        val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "what", "when", "where", "which",
            "who", "whom", "whose", "into", "onto", "upon", "have", "has", "had", "were", "was",
            "are", "will", "would", "could", "should", "can", "may", "might", "about", "after",
            "before", "under", "over", "between", "against", "without", "within", "there", "their",
            "them", "they", "then", "than", "also", "only", "just", "very", "some", "such", "other",
            "local", "never", "days", "later", "years", "wrote", "added", "assuming", "assume", "mine",
            "rights", "liabilities", "consequences", "whether", "claim", "separately", "posted"
        )
        val actRegex = Regex("""\b([A-Z][A-Za-z()'&\s-]{3,45}?\s+Act\s+\d{4})\b""")
        val actKeywords = actRegex.findAll(query)
            .map { it.groupValues[1].replace(Regex("""\s+Act\s+\d{4}$""", RegexOption.IGNORE_CASE), "").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
            .toList()

        val tokens = query
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 4 && !stopWords.contains(it.lowercase()) }
            .distinct()

        val q1 = tokens.take(5).joinToString(" ").ifBlank { query.take(60) }
        val q2 = tokens.drop(3).take(5).joinToString(" ")
        val queries = listOf(q1, q2).filter { it.isNotBlank() }
        val statKeywords = actKeywords.ifEmpty { tokens.take(2) }

        return IssueFraming(
            chronologicalMaterialFacts = emptyList(),
            legalDoctrinesAndIssues = emptyList(),
            causesOfActionAndProtections = emptyList(),
            limitationAlerts = emptyList(),
            statutorySearchQueries = queries,
            commonLawSearchQueries = emptyList(),
            statuteTitleKeywords = statKeywords
        )
    }

    suspend fun runSweeps1And2(
        framing: IssueFraming,
        config: WorkspaceConfig,
        corsProxyUrl: String,
        tavilyApiKey: String = "",
        localCorpusRepo: LocalCaseLawRepository? = null,
        prioritiseLocalCorpus: Boolean = true
    ): FederatedSweepBundle = coroutineScope {
        // STEP 0 FIRST (0 API tokens): Query Local Open Research Corpora & Offline Case-Law Vault BEFORE live web APIs
        val localEntries = if (prioritiseLocalCorpus && localCorpusRepo != null && config.sourceToggles.bailiiAndTna) {
            runCatching {
                localCorpusRepo.searchLocalCorpus(
                    queries = framing.allFourQueries.ifEmpty { framing.statuteTitleKeywords },
                    maxResults = 6
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val hasStrongLocalCoverage = prioritiseLocalCorpus && localEntries.size >= 3
        val hasFullLocalCoverage = prioritiseLocalCorpus && localEntries.size >= 5
        val primaryQuery = framing.allFourQueries.firstOrNull().orEmpty()

        val tnaDeferred = if (config.sourceToggles.bailiiAndTna) {
            async(Dispatchers.IO) {
                val queryLimit = when {
                    hasFullLocalCoverage -> 1
                    hasStrongLocalCoverage -> 2
                    else -> 4
                }
                val queries = framing.allFourQueries.take(queryLimit)
                val allHits = queries.map { q ->
                    async { fetchTnaFeedForQuery(q, corsProxyUrl) }
                }.awaitAll().flatten()
                allHits
                    .distinctBy { it.url.ifBlank { it.title.lowercase() } }
                    .take(if (hasStrongLocalCoverage) 5 else 10)
            }
        } else {
            async { emptyList() }
        }

        val govUkDeferred = if (config.sourceToggles.bailiiAndTna && !hasFullLocalCoverage && primaryQuery.isNotBlank()) {
            async(Dispatchers.IO) { fetchGovUkTribunalDecisions(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val judiciaryDeferred = if (config.sourceToggles.bailiiAndTna && !hasFullLocalCoverage && primaryQuery.isNotBlank()) {
            async(Dispatchers.IO) { fetchJudiciaryUkDecisions(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val eurLexDeferred = if (config.sourceToggles.bailiiAndTna && !hasFullLocalCoverage) {
            async(Dispatchers.IO) {
                fetchEurLexRetainedEuIfRelevant(framing, config.jurisdictionScope, corsProxyUrl)
            }
        } else {
            async { emptyList() }
        }

        val legDeferred = if (config.sourceToggles.legislationGovUk) {
            async(Dispatchers.IO) {
                val keywords = framing.statuteTitleKeywords
                    .ifEmpty { framing.legalDoctrinesAndIssues.take(2) }
                    .take(if (hasStrongLocalCoverage) 2 else 3)
                val allHits = keywords.map { kw ->
                    async {
                        fetchLegislationFeedForKeyword(
                            keyword = kw,
                            welshFocus = config.jurisdictionScope == JurisdictionScope.DEVOLVED_WELSH,
                            corsProxyUrl = corsProxyUrl
                        )
                    }
                }.awaitAll().flatten()
                allHits
                    .distinctBy { it.url.ifBlank { it.title.lowercase() } }
                    .take(10)
            }
        } else {
            async { emptyList() }
        }

        val sortedTna = tnaDeferred.await()
            .sortedByDescending { it.publishedOrUpdated }
        val govUkEntries = govUkDeferred.await()
        val judiciaryEntries = judiciaryDeferred.await()
        val eurLexEntries = eurLexDeferred.await()
        val legEntries = legDeferred.await()

        val citedInTna = if (config.sourceToggles.bailiiAndTna && sortedTna.isNotEmpty() && !hasFullLocalCoverage) {
            sortedTna.take(2).map { entry ->
                async(Dispatchers.IO) {
                    fetchCitedCasesFromTnaJudgment(entry, corsProxyUrl)
                }
            }.awaitAll().flatten().distinct().take(10)
        } else {
            emptyList()
        }

        // Auto-cache newly fetched live rulings into local FTS4 SQLite vault for future 0-token reuse
        if (localCorpusRepo != null && (sortedTna.isNotEmpty() || govUkEntries.isNotEmpty() || judiciaryEntries.isNotEmpty())) {
            runCatching {
                autoCacheLiveEntries(
                    localRepo = localCorpusRepo,
                    tnaEntries = sortedTna,
                    govUkEntries = govUkEntries,
                    judiciaryEntries = judiciaryEntries,
                    corsProxyUrl = corsProxyUrl
                )
            }
        }

        // Token & Quota Saving: skip paid/quota external Tavily grounding when local open corpora already provide strong coverage
        val (bailiiWebHits, tavilyQueries) = if (tavilyApiKey.isNotBlank() && !hasStrongLocalCoverage) {
            runTavilyBailiiAndCommentarySearch(
                framing = framing,
                config = config,
                citedInTna = citedInTna,
                tavilyApiKey = tavilyApiKey.trim()
            )
        } else {
            emptyList<FederatedFeedEntry>() to emptyList()
        }

        FederatedSweepBundle(
            tnaEntries = sortedTna,
            legislationEntries = legEntries,
            citedAuthoritiesInTna = citedInTna,
            bailiiWebGroundingEntries = bailiiWebHits,
            tavilyQueriesExecuted = tavilyQueries,
            localCorpusEntries = localEntries,
            govUkTribunalEntries = govUkEntries,
            judiciaryEntries = judiciaryEntries,
            eurLexEntries = eurLexEntries,
            skippedExternalGroundingForLocalSavings = hasStrongLocalCoverage
        )
    }

    private suspend fun autoCacheLiveEntries(
        localRepo: LocalCaseLawRepository,
        tnaEntries: List<FederatedFeedEntry>,
        govUkEntries: List<FederatedFeedEntry>,
        judiciaryEntries: List<FederatedFeedEntry>,
        corsProxyUrl: String
    ) = withContext(Dispatchers.IO) {
        val records = mutableListOf<LocalCaseLawRecord>()
        tnaEntries.take(6).forEachIndexed { idx, entry ->
            var richBody = entry.summary
            var cited = ""
            if (idx < 2 && entry.url.startsWith("https://caselaw.nationalarchives.gov.uk/", ignoreCase = true)) {
                val base = entry.url.trim().trimEnd('/')
                val xmlUrl = if (base.endsWith("/data.xml", ignoreCase = true)) base else "$base/data.xml"
                val xml = executeGet(applyProxyIfConfigured(xmlUrl, corsProxyUrl), "application/xml, text/xml")
                if (!xml.isNullOrBlank()) {
                    richBody = cleanHtmlTags(xml).take(9_500)
                    cited = extractCitedCasesFromTnaXml(xml, entry.title).joinToString("; ")
                }
            }
            records += LocalCaseLawRecord(
                docKey = "",
                corpusName = "Auto-Cached TNA Rulings",
                title = entry.title,
                citation = "",
                court = entry.courtOrLegislationType,
                decisionYear = 0,
                publishedDate = entry.publishedOrUpdated,
                url = entry.url,
                summary = entry.summary.ifBlank { richBody.take(360) },
                fullTextExcerpt = richBody,
                citedCases = cited,
                isUserCorpus = false
            )
        }
        govUkEntries.take(6).forEach { entry ->
            records += LocalCaseLawRecord(
                docKey = "",
                corpusName = "Auto-Cached GOV.UK Tribunals",
                title = entry.title,
                citation = "",
                court = entry.courtOrLegislationType,
                decisionYear = 0,
                publishedDate = entry.publishedOrUpdated,
                url = entry.url,
                summary = entry.summary,
                fullTextExcerpt = "${entry.title}. ${entry.summary}",
                citedCases = "",
                isUserCorpus = false
            )
        }
        judiciaryEntries.take(4).forEach { entry ->
            records += LocalCaseLawRecord(
                docKey = "",
                corpusName = "Auto-Cached Judiciary.uk",
                title = entry.title,
                citation = "",
                court = entry.courtOrLegislationType,
                decisionYear = 0,
                publishedDate = entry.publishedOrUpdated,
                url = entry.url,
                summary = entry.summary,
                fullTextExcerpt = "${entry.title}. ${entry.summary}",
                citedCases = "",
                isUserCorpus = false
            )
        }
        if (records.isNotEmpty()) {
            localRepo.upsertRecords(records, isUserCorpus = false)
        }
    }

    suspend fun syncLiveBatchToLocalCorpus(
        localRepo: LocalCaseLawRepository,
        corsProxyUrl: String,
        sourceType: String
    ): Int = withContext(Dispatchers.IO) {
        val records = mutableListOf<LocalCaseLawRecord>()
        when (sourceType.lowercase()) {
            "tna" -> {
                val xmlFeed = executeGet(
                    applyProxyIfConfigured("https://caselaw.nationalarchives.gov.uk/atom.xml", corsProxyUrl)
                ).orEmpty()
                val entries = parseAtomXml(xmlFeed, "TNA Find Case Law (2001–Present)", "Judgment", 25)
                entries.forEachIndexed { idx, entry ->
                    var bodyText = entry.summary
                    var cited = ""
                    if (idx < 8 && entry.url.startsWith("https://caselaw.nationalarchives.gov.uk/", true)) {
                        val base = entry.url.trim().trimEnd('/')
                        val xmlUrl = if (base.endsWith("/data.xml", true)) base else "$base/data.xml"
                        val docXml = executeGet(applyProxyIfConfigured(xmlUrl, corsProxyUrl), "application/xml, text/xml")
                        if (!docXml.isNullOrBlank()) {
                            bodyText = cleanHtmlTags(docXml).take(9_500)
                            cited = extractCitedCasesFromTnaXml(docXml, entry.title).joinToString("; ")
                        }
                    }
                    records += LocalCaseLawRecord(
                        docKey = "",
                        corpusName = "TNA Latest Judgments (Offline Mirror)",
                        title = entry.title,
                        citation = "",
                        court = entry.courtOrLegislationType,
                        decisionYear = 0,
                        publishedDate = entry.publishedOrUpdated,
                        url = entry.url,
                        summary = entry.summary.ifBlank { bodyText.take(360) },
                        fullTextExcerpt = bodyText.ifBlank { entry.title },
                        citedCases = cited,
                        isUserCorpus = true
                    )
                }
            }
            "govuk" -> {
                val docTypes = listOf(
                    "employment_tribunal_decision" to "Employment Tribunal (GOV.UK)",
                    "tax_tribunal_decision" to "Tax & Chancery Tribunal (GOV.UK)",
                    "utaac_decision" to "Upper Tribunal (Administrative Appeals)"
                )
                for ((docType, label) in docTypes) {
                    val url = "https://www.gov.uk/api/search.json?filter_content_store_document_type=$docType&count=15&order=-public_timestamp"
                    val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json").orEmpty()
                    parseGovUkSearchJson(raw, label).forEach { e ->
                        records += LocalCaseLawRecord(
                            docKey = "",
                            corpusName = "GOV.UK Tribunals Decisions",
                            title = e.title,
                            citation = "",
                            court = e.courtOrLegislationType,
                            decisionYear = 0,
                            publishedDate = e.publishedOrUpdated,
                            url = e.url,
                            summary = e.summary,
                            fullTextExcerpt = "${e.title}. ${e.summary}",
                            citedCases = "",
                            isUserCorpus = true
                        )
                    }
                }
            }
            "judiciary" -> {
                val raw = executeGet(
                    applyProxyIfConfigured("https://www.judiciary.uk/wp-json/wp/v2/posts?per_page=20", corsProxyUrl),
                    "application/json"
                ).orEmpty()
                parseJudiciaryWpJson(raw).forEach { e ->
                    records += LocalCaseLawRecord(
                        docKey = "",
                        corpusName = "Courts & Tribunals Judiciary (UK)",
                        title = e.title,
                        citation = "",
                        court = e.courtOrLegislationType,
                        decisionYear = 0,
                        publishedDate = e.publishedOrUpdated,
                        url = e.url,
                        summary = e.summary,
                        fullTextExcerpt = "${e.title}. ${e.summary}",
                        citedCases = "",
                        isUserCorpus = true
                    )
                }
            }
        }
        if (records.isEmpty()) 0 else localRepo.upsertRecords(records, isUserCorpus = true)
    }

    private suspend fun fetchGovUkTribunalDecisions(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> = coroutineScope {
        val cleaned = query.trim().take(80)
        if (cleaned.isEmpty()) return@coroutineScope emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val targets = listOf(
            "employment_tribunal_decision" to "Employment Tribunal (GOV.UK)",
            "tax_tribunal_decision" to "Tax & Chancery Tribunal (GOV.UK)",
            "utaac_decision" to "Upper Tribunal (Administrative Appeals)"
        )
        targets.map { (docType, label) ->
            async(Dispatchers.IO) {
                val url = "https://www.gov.uk/api/search.json?q=$enc&filter_content_store_document_type=$docType&count=3"
                val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json")
                    ?: return@async emptyList()
                parseGovUkSearchJson(raw, label)
            }
        }.awaitAll().flatten()
            .distinctBy { it.url.ifBlank { it.title.lowercase() } }
            .take(6)
    }

    internal fun parseGovUkSearchJson(jsonBody: String, courtLabel: String): List<FederatedFeedEntry> {
        if (jsonBody.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("results") ?: return@runCatching emptyList()
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = if (item.isNull("title")) "" else item.optString("title", "").trim()
                val rawLink = if (item.isNull("link")) "" else item.optString("link", "").trim()
                val desc = if (item.isNull("description")) "" else item.optString("description", "")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(320)
                val ts = if (item.isNull("public_timestamp")) "" else item.optString("public_timestamp", "").take(10)
                val fullUrl = when {
                    rawLink.startsWith("http", ignoreCase = true) -> rawLink
                    rawLink.startsWith("/") -> "https://www.gov.uk$rawLink"
                    else -> ""
                }
                if (title.isNotBlank()) {
                    out += FederatedFeedEntry(
                        sweepSource = "GOV.UK Official Tribunals API",
                        title = title,
                        url = fullUrl,
                        courtOrLegislationType = courtLabel,
                        publishedOrUpdated = ts,
                        summary = desc
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun fetchJudiciaryUkDecisions(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = query.trim().take(70)
        if (cleaned.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val url = "https://www.judiciary.uk/wp-json/wp/v2/posts?search=$enc&per_page=4"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json") ?: return emptyList()
        return parseJudiciaryWpJson(raw)
    }

    internal fun parseJudiciaryWpJson(jsonBody: String): List<FederatedFeedEntry> {
        val trimmed = jsonBody.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        return runCatching {
            val arr = JSONArray(trimmed)
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawTitle = obj.optJSONObject("title")?.optString("rendered", "").orEmpty()
                val title = cleanHtmlTags(rawTitle)
                val link = if (obj.isNull("link")) "" else obj.optString("link", "").trim()
                val date = if (obj.isNull("date")) "" else obj.optString("date", "").take(10)
                val rawExcerpt = obj.optJSONObject("excerpt")?.optString("rendered", "").orEmpty()
                val summary = cleanHtmlTags(rawExcerpt).take(320)
                if (title.isNotBlank() && link.isNotBlank()) {
                    out += FederatedFeedEntry(
                        sweepSource = "Courts & Tribunals Judiciary",
                        title = title,
                        url = link,
                        courtOrLegislationType = "Judiciary.uk Judgment / Practice Note",
                        publishedOrUpdated = date,
                        summary = summary
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun fetchEurLexRetainedEuIfRelevant(
        framing: IssueFraming,
        scope: JurisdictionScope,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        if (scope != JurisdictionScope.INCLUDE_PERSUASIVE) return emptyList()
        val combinedText = (framing.allFourQueries + framing.legalDoctrinesAndIssues).joinToString(" ").lowercase()
        val euTerms = listOf("gdpr", "regulation", "directive", "cjeu", "ecj", "retained", "assimilated", "rome", "brussels", "data protection", "european")
        if (euTerms.none { it in combinedText }) return emptyList()
        val kw = framing.allFourQueries.firstOrNull()
            ?.replace(Regex("[^A-Za-z0-9\\s]"), " ")
            ?.split(Regex("\\s+"))
            ?.firstOrNull { it.length >= 4 }
            ?.lowercase()
            ?: return emptyList()

        val sparql = """
            PREFIX cdm: <http://publications.europa.eu/ontology/cdm#>
            SELECT ?work ?title ?date WHERE {
              ?work cdm:work_date_document ?date .
              ?exp cdm:expression_belongs_to_work ?work .
              ?exp cdm:expression_uses_language <http://publications.europa.eu/resource/authority/language/ENG> .
              ?exp cdm:expression_title ?title .
              FILTER(CONTAINS(LCASE(STR(?title)), "$kw"))
            }
            ORDER BY DESC(?date)
            LIMIT 4
        """.trimIndent()
        val url = "https://publications.europa.eu/webapi/rdf/sparql?query=${URLEncoder.encode(sparql, "UTF-8")}&format=application%2Fsparql-results%2Bjson"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/sparql-results+json, application/json")
            ?: return emptyList()
        return parseEurLexSparqlJson(raw)
    }

    internal fun parseEurLexSparqlJson(jsonBody: String): List<FederatedFeedEntry> {
        if (jsonBody.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(jsonBody)
            val bindings = root.optJSONObject("results")?.optJSONArray("bindings") ?: return@runCatching emptyList()
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until bindings.length()) {
                val b = bindings.optJSONObject(i) ?: continue
                val workUri = b.optJSONObject("work")?.optString("value", "").orEmpty().trim()
                val title = b.optJSONObject("title")?.optString("value", "").orEmpty().trim()
                val date = b.optJSONObject("date")?.optString("value", "").orEmpty().take(10)
                if (title.isNotBlank() && workUri.isNotBlank()) {
                    out += FederatedFeedEntry(
                        sweepSource = "EUR-Lex SPARQL (Tier 5 Persuasive / Retained EU)",
                        title = title.take(220),
                        url = workUri,
                        courtOrLegislationType = "EU / CJEU (Persuasive / REULA 2023)",
                        publishedOrUpdated = date,
                        summary = "Retained / pre-2021 EU source (assess under Retained EU Law (Revocation and Reform) Act 2023)."
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private suspend fun runTavilyBailiiAndCommentarySearch(
        framing: IssueFraming,
        config: WorkspaceConfig,
        citedInTna: List<String>,
        tavilyApiKey: String
    ): Pair<List<FederatedFeedEntry>, List<String>> = coroutineScope {
        val primaryTopic = framing.allFourQueries.firstOrNull().orEmpty().take(100)
        val queriesExecuted = mutableListOf<String>()

        val bailiiQuery = buildString {
            if (citedInTna.isNotEmpty()) {
                append(citedInTna.take(2).joinToString(" OR "))
                if (primaryTopic.isNotBlank()) append(" ")
            }
            append(primaryTopic)
        }.trim().take(240)

        val bailiiDeferred = if (config.sourceToggles.bailiiAndTna && bailiiQuery.isNotBlank()) {
            queriesExecuted += "site:bailii.org $bailiiQuery"
            async(Dispatchers.IO) {
                executeTavilySearch(
                    apiKey = tavilyApiKey,
                    query = bailiiQuery,
                    includeDomains = listOf("bailii.org"),
                    sweepSource = "BAILII (Tavily Free Grounding)",
                    maxResults = 6
                )
            }
        } else {
            async { emptyList() }
        }

        val commentaryQuery = framing.legalDoctrinesAndIssues.take(2)
            .joinToString(" ")
            .ifBlank { primaryTopic }
            .let { "$it English Welsh case law commentary" }
            .trim()
            .take(220)

        val commentaryDeferred = if (config.sourceToggles.openAccessCommentary && commentaryQuery.isNotBlank()) {
            queriesExecuted += "UK Commentary: $commentaryQuery"
            async(Dispatchers.IO) {
                executeTavilySearch(
                    apiKey = tavilyApiKey,
                    query = commentaryQuery,
                    includeDomains = listOf(
                        "bailii.org",
                        "caselaw.nationalarchives.gov.uk",
                        "legislation.gov.uk",
                        "ukscblog.com",
                        "lawcom.gov.uk"
                    ),
                    sweepSource = "UK Web Grounding (Tavily Free)",
                    maxResults = 5
                )
            }
        } else {
            async { emptyList() }
        }

        val combined = (bailiiDeferred.await() + commentaryDeferred.await())
            .distinctBy { it.url.ifBlank { it.title.lowercase() } }
            .take(10)
        combined to queriesExecuted
    }

    private fun executeTavilySearch(
        apiKey: String,
        query: String,
        includeDomains: List<String>,
        sweepSource: String,
        maxResults: Int
    ): List<FederatedFeedEntry> {
        return try {
            val payload = JSONObject().apply {
                put("query", query)
                put("search_depth", "basic")
                put("max_results", maxResults)
                put("include_answer", false)
                put("include_raw_content", false)
                put("include_domains", JSONArray(includeDomains))
            }
            val request = Request.Builder()
                .url("https://api.tavily.com/search")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.w(TAG, "Tavily search HTTP ${response.code}: ${raw.take(140)}")
                    emptyList()
                } else {
                    parseTavilyResponseJson(raw, sweepSource)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tavily search failed: ${e.message}")
            emptyList()
        }
    }

    internal fun parseTavilyResponseJson(
        jsonBody: String,
        sweepSource: String
    ): List<FederatedFeedEntry> {
        if (jsonBody.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("results") ?: return@runCatching emptyList()
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = if (obj.isNull("url")) "" else obj.optString("url", "").trim()
                val title = if (obj.isNull("title")) "" else obj.optString("title", "").trim()
                val content = if (obj.isNull("content")) "" else obj.optString("content", "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(360)
                if (url.isNotBlank() && (title.isNotBlank() || content.isNotBlank())) {
                    val courtType = when {
                        url.contains("bailii.org", ignoreCase = true) -> "BAILII Judgment / Resource"
                        url.contains("caselaw.nationalarchives.gov.uk", ignoreCase = true) -> "TNA Case Law"
                        url.contains("legislation.gov.uk", ignoreCase = true) -> "UK Legislation"
                        else -> "UK Legal Commentary"
                    }
                    out += FederatedFeedEntry(
                        sweepSource = sweepSource,
                        title = title.ifBlank { url },
                        url = url,
                        courtOrLegislationType = courtType,
                        publishedOrUpdated = "",
                        summary = content
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun fetchTnaFeedForQuery(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val targetUrl = "https://caselaw.nationalarchives.gov.uk/atom.xml?query=$encoded"
        val xmlBody = executeGet(applyProxyIfConfigured(targetUrl, corsProxyUrl)) ?: return emptyList()
        return parseAtomXml(
            xml = xmlBody,
            sweepSource = "TNA Find Case Law (2001–Present)",
            defaultType = "Judgment",
            maxEntries = 8
        )
    }

    private fun fetchCitedCasesFromTnaJudgment(
        entry: FederatedFeedEntry,
        corsProxyUrl: String
    ): List<String> {
        val base = entry.url.trim().trimEnd('/')
        if (!base.startsWith("https://caselaw.nationalarchives.gov.uk/", ignoreCase = true)) {
            return emptyList()
        }
        val xmlUrl = if (base.endsWith("/data.xml", ignoreCase = true)) base else "$base/data.xml"
        val xmlBody = executeGet(
            url = applyProxyIfConfigured(xmlUrl, corsProxyUrl),
            acceptHeader = "application/xml, text/xml"
        ) ?: return emptyList()
        return extractCitedCasesFromTnaXml(xmlBody, entry.title)
    }

    internal fun extractCitedCasesFromTnaXml(xml: String, sourceTitle: String): List<String> {
        if (xml.isBlank()) return emptyList()
        val found = linkedSetOf<String>()
        val sourceNorm = sourceTitle.lowercase()

        // 1. LegalDocumentML <ref uk:canonical="..." uk:type="case">Case Name</ref>
        val refRegex = Regex(
            """<ref\b[^>]*?(?:uk:type=["']case["'][^>]*?uk:canonical=["']([^"']+)["']|uk:canonical=["']([^"']+)["'][^>]*?uk:type=["']case["'])[^>]*>(.*?)</ref>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (m in refRegex.findAll(xml)) {
            val canonical = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim()
            val text = cleanHtmlTags(m.groupValues[3]).take(90)
            val label = when {
                text.isNotBlank() && canonical.isNotBlank() && !text.contains(canonical, ignoreCase = true) ->
                    "$text $canonical"
                text.isNotBlank() -> text
                else -> canonical
            }.trim()
            if (label.isNotBlank() && !sourceNorm.contains(canonical.lowercase())) {
                found += label
            }
            if (found.size >= 10) return found.toList()
        }

        // 2. Fallback regex on judgment body text for cited "Party v Party [YYYY] ... / (YYYY) ..."
        val plain = cleanHtmlTags(xml)
        val caseCiteRegex = Regex(
            """([A-Z][A-Za-z0-9'().,&-]{1,40}(?:\s+[A-Za-z0-9'().,&-]{1,25}){0,4}\s+v\s+[A-Z][A-Za-z0-9'().,&-]{1,40}(?:\s+[A-Za-z0-9'().,&-]{1,25}){0,4}\s+(?:\[\d{4}]\s+(?:\d+\s+)?[A-Z][A-Za-z0-9./\s]{1,18}\s+\d+|\(\d{4}\)\s+\d+\s+[A-Z][A-Za-z.\s]{1,14}\s+\d+))"""
        )
        for (m in caseCiteRegex.findAll(plain)) {
            val cite = m.groupValues[1].replace(Regex("\\s+"), " ").trim()
            if (cite.length in 12..110 && !sourceNorm.contains(cite.take(24).lowercase())) {
                found += cite
            }
            if (found.size >= 10) break
        }
        return found.toList()
    }

    private fun fetchLegislationFeedForKeyword(
        keyword: String,
        welshFocus: Boolean,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = keyword.trim()
        if (cleaned.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(cleaned, "UTF-8")

        val endpoints = if (welshFocus) {
            listOf(
                "https://www.legislation.gov.uk/asc/data.feed?title=$encoded" to "Senedd Cymru Act (asc)",
                "https://www.legislation.gov.uk/anaw/data.feed?title=$encoded" to "National Assembly for Wales Act (anaw)",
                "https://www.legislation.gov.uk/all/data.feed?title=$encoded" to "UK / Welsh Legislation"
            )
        } else {
            listOf(
                "https://www.legislation.gov.uk/all/data.feed?title=$encoded" to "UK Legislation"
            )
        }

        val combined = mutableListOf<FederatedFeedEntry>()
        for ((url, fallbackType) in endpoints) {
            val xmlBody = executeGet(applyProxyIfConfigured(url, corsProxyUrl))
            if (!xmlBody.isNullOrBlank()) {
                combined += parseAtomXml(
                    xml = xmlBody,
                    sweepSource = "legislation.gov.uk",
                    defaultType = fallbackType,
                    maxEntries = 4
                )
            }
        }
        return combined
    }

    private fun applyProxyIfConfigured(targetUrl: String, corsProxyUrl: String): String {
        val proxy = corsProxyUrl.trim()
        if (proxy.isEmpty()) return targetUrl
        if (!proxy.startsWith("https://", ignoreCase = true) &&
            !proxy.startsWith("http://", ignoreCase = true)
        ) {
            return targetUrl
        }
        val encodedTarget = URLEncoder.encode(targetUrl, "UTF-8")
        return when {
            proxy.contains("{url}") -> proxy.replace("{url}", encodedTarget)
            proxy.endsWith("=") || proxy.endsWith("?") -> "$proxy$encodedTarget"
            proxy.endsWith("/") -> "$proxy$targetUrl"
            else -> "$proxy?url=$encodedTarget"
        }
    }

    private fun executeGet(
        url: String,
        acceptHeader: String = "application/atom+xml, application/xml, text/xml"
    ): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "EWLegalResearchWorkstation/1.0 (Android)")
                .header("Accept", acceptHeader)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Feed GET $url returned HTTP ${response.code}")
                    null
                } else {
                    response.body?.string()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Feed GET failed for $url: ${e.message}")
            null
        }
    }

    internal fun parseAtomXml(
        xml: String,
        sweepSource: String,
        defaultType: String,
        maxEntries: Int
    ): List<FederatedFeedEntry> {
        val entries = mutableListOf<FederatedFeedEntry>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var insideEntry = false
            var insideAuthor = false
            var title = ""
            var link = ""
            var published = ""
            var updated = ""
            var summary = ""
            var authorName = ""
            var docMainType = ""

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tagName = parser.name.orEmpty().lowercase()
                        when (tagName) {
                            "entry" -> {
                                insideEntry = true
                                title = ""
                                link = ""
                                published = ""
                                updated = ""
                                summary = ""
                                authorName = ""
                                docMainType = ""
                            }
                            "author" -> if (insideEntry) insideAuthor = true
                            "title" -> if (insideEntry) title = safeNextText(parser)
                            "summary", "content" -> if (insideEntry && summary.isBlank()) {
                                summary = cleanHtmlTags(safeNextText(parser)).take(350)
                            }
                            "published" -> if (insideEntry) published = safeNextText(parser)
                            "updated" -> if (insideEntry) updated = safeNextText(parser)
                            "name" -> if (insideEntry && insideAuthor) authorName = safeNextText(parser)
                            "link" -> if (insideEntry) {
                                val rel = parser.getAttributeValue(null, "rel").orEmpty()
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                if (href.isNotBlank() && (rel == "alternate" || rel.isBlank() || link.isBlank())) {
                                    if (!href.endsWith("/data.xml") && !href.endsWith("/data.feed")) {
                                        link = href
                                    }
                                }
                            }
                            "ukm:documentmaintype" -> if (insideEntry) {
                                docMainType = parser.getAttributeValue(null, "Value").orEmpty()
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tagName = parser.name.orEmpty().lowercase()
                        when (tagName) {
                            "author" -> insideAuthor = false
                            "entry" -> {
                                insideEntry = false
                                if (title.isNotBlank()) {
                                    val resolvedType = when {
                                        docMainType.isNotBlank() -> mapLegislationMainType(docMainType)
                                        authorName.isNotBlank() -> authorName
                                        else -> defaultType
                                    }
                                    entries += FederatedFeedEntry(
                                        sweepSource = sweepSource,
                                        title = title.trim(),
                                        url = link.trim(),
                                        courtOrLegislationType = resolvedType,
                                        publishedOrUpdated = published.ifBlank { updated }.take(10),
                                        summary = summary.trim()
                                    )
                                    if (entries.size >= maxEntries) {
                                        return entries
                                    }
                                }
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Atom XML parse error ($sweepSource): ${e.message}")
        }
        return entries
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().orEmpty().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun cleanHtmlTags(input: String): String =
        input.replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun mapLegislationMainType(code: String): String = when (code) {
        "UnitedKingdomPublicGeneralAct" -> "UK Act of Parliament"
        "WelshParliamentAct" -> "Senedd Cymru Act (asc)"
        "WelshNationalAssemblyAct" -> "National Assembly for Wales Act (anaw)"
        "UnitedKingdomStatutoryInstrument" -> "UK Statutory Instrument"
        "WelshStatutoryInstrument" -> "Welsh Statutory Instrument"
        else -> code
    }
}
