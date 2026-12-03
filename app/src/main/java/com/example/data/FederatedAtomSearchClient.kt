package com.example.data

import android.util.Log
import android.util.Xml
import com.example.model.FederatedFeedEntry
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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
        val legislationEntries: List<FederatedFeedEntry>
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
        corsProxyUrl: String
    ): FederatedSweepBundle = coroutineScope {
        val tnaDeferred = if (config.sourceToggles.bailiiAndTna) {
            async(Dispatchers.IO) {
                val queries = framing.allFourQueries.take(4)
                val allHits = queries.map { q ->
                    async { fetchTnaFeedForQuery(q, corsProxyUrl) }
                }.awaitAll().flatten()
                allHits
                    .distinctBy { it.url.ifBlank { it.title.lowercase() } }
                    .take(10)
            }
        } else {
            async { emptyList() }
        }

        val legDeferred = if (config.sourceToggles.legislationGovUk) {
            async(Dispatchers.IO) {
                val keywords = framing.statuteTitleKeywords
                    .ifEmpty { framing.legalDoctrinesAndIssues.take(2) }
                    .take(3)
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

        FederatedSweepBundle(
            tnaEntries = tnaDeferred.await(),
            legislationEntries = legDeferred.await()
        )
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
            maxEntries = 5
        )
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

    private fun executeGet(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "EWLegalResearchWorkstation/1.0 (Android)")
                .header("Accept", "application/atom+xml, application/xml, text/xml")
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
