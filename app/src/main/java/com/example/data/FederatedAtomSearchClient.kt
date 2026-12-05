package com.example.data

import android.util.Log
import android.util.Xml
import com.example.ai.ResilientDns
import com.example.model.CitatorCitingAuthority
import com.example.model.CitatorSignalStatus
import com.example.model.CitatorVerificationResult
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
        .dns(ResilientDns)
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
        val hmrcEntries: List<FederatedFeedEntry> = emptyList(),
        val hansardEntries: List<FederatedFeedEntry> = emptyList(),
        val gazetteEntries: List<FederatedFeedEntry> = emptyList(),
        val pointInTimeDateUsed: String = "",
        val skippedExternalGroundingForLocalSavings: Boolean = false,
        val localDedupSkippedCount: Int = 0
    ) {
        fun allEntries(): List<FederatedFeedEntry> =
            localCorpusEntries +
                tnaEntries +
                govUkTribunalEntries +
                judiciaryEntries +
                eurLexEntries +
                hmrcEntries +
                hansardEntries +
                gazetteEntries +
                legislationEntries +
                bailiiWebGroundingEntries
    }

    private data class LegalSynonymRule(
        val triggers: List<String>,
        val doctrine: String,
        val causeOrProtection: String = "",
        val statutoryQuery: String,
        val commonLawQuery: String = "",
        val statuteKeywords: List<String> = emptyList(),
        val limitationAlert: String = ""
    )

    private fun matchesLegalTrigger(lowerText: String, trigger: String): Boolean {
        val isPrefix = trigger.endsWith("*")
        val clean = if (isPrefix) trigger.dropLast(1) else trigger
        val escaped = Regex.escape(clean)
        val pattern = if (isPrefix) "\\b$escaped" else "\\b$escaped\\b"
        return Regex(pattern).containsMatchIn(lowerText)
    }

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
        val explicitActKeywords = actRegex.findAll(query)
            .map { it.groupValues[1].replace(Regex("""\s+Act\s+\d{4}$""", RegexOption.IGNORE_CASE), "").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
            .toList()

        val lower = query.lowercase()
        val synonymRules = listOf(
            LegalSynonymRule(
                triggers = listOf("tenancy deposit", "rental deposit", "deposit protection", "landlord", "tenant", "tenancy", "rent", "evict*", "section 21", "s 21", "changed the locks", "locked out"),
                doctrine = "Residential tenancy & deposit protection",
                causeOrProtection = "Housing Act 2004 ss 213–215; Protection from Eviction Act 1977",
                statutoryQuery = "Housing Act 2004 tenancy deposit Protection from Eviction",
                commonLawQuery = "Street v Mountford residential tenancy unlawful eviction",
                statuteKeywords = listOf("Housing", "Protection from Eviction", "Tenant Fees")
            ),
            LegalSynonymRule(
                triggers = listOf("mould", "mold", "damp", "disrepair", "leak", "boiler", "unfit", "habitation"),
                doctrine = "Housing disrepair & fitness for human habitation",
                causeOrProtection = "Homes (Fitness for Human Habitation) Act 2018; Landlord and Tenant Act 1985 s 11",
                statutoryQuery = "Landlord and Tenant Act 1985 fitness human habitation",
                commonLawQuery = "Southwark LBC v Mills repairing covenant disrepair",
                statuteKeywords = listOf("Landlord and Tenant", "Homes (Fitness for Human Habitation)")
            ),
            LegalSynonymRule(
                triggers = listOf("fired", "sacked", "dismiss*", "redundant", "redundancy", "whistleblow*", "employment tribunal", "constructive dismissal", "resign*"),
                doctrine = "Unfair dismissal & workplace protections",
                causeOrProtection = "Employment Rights Act 1996 unfair dismissal / s 43A whistleblowing",
                statutoryQuery = "Employment Rights Act 1996 unfair dismissal whistleblowing",
                commonLawQuery = "Malik v BCCI constructive dismissal trust and confidence",
                statuteKeywords = listOf("Employment Rights"),
                limitationAlert = "Employment Tribunal: 3 months less 1 day (ACAS early conciliation required)"
            ),
            LegalSynonymRule(
                triggers = listOf("discriminat*", "harass*", "disability", "reasonable adjustment*", "pregnant", "maternity", "race discrimination", "racial", "sex discrimination", "age discrimination", "equal pay", "protected characteristic*", "equality act"),
                doctrine = "Equality & unlawful discrimination",
                causeOrProtection = "Equality Act 2010 direct/indirect discrimination & s 20 adjustments",
                statutoryQuery = "Equality Act 2010 discrimination reasonable adjustments",
                commonLawQuery = "Chief Constable of West Yorkshire v Khan Equality Act",
                statuteKeywords = listOf("Equality"),
                limitationAlert = "Equality Act claim: 3 months (ET) or 6 months (County Court)"
            ),
            LegalSynonymRule(
                triggers = listOf("contractor", "ir35", "freelance*", "personal service company", "substitution", "self-employed", "gig economy", "off-payroll"),
                doctrine = "Employment status & off-payroll IR35",
                causeOrProtection = "ITEPA 2003 Pt 2 Ch 8/10; Employment Rights Act 1996 s 230",
                statutoryQuery = "ITEPA 2003 off-payroll employment status substitution",
                commonLawQuery = "Autoclenz Ready Mixed Concrete Uber BV v Aslam",
                statuteKeywords = listOf("Income Tax (Earnings and Pensions)", "Employment Rights")
            ),
            LegalSynonymRule(
                triggers = listOf("faulty", "refund", "defective goods", "defective product", "defective item", "satisfactory quality", "fit for purpose", "not as described", "warranty", "consumer rights", "refused to repair", "repair or replacement"),
                doctrine = "Consumer goods & statutory implied quality",
                causeOrProtection = "Consumer Rights Act 2015 ss 9–11, 20–24, 49, 62",
                statutoryQuery = "Consumer Rights Act 2015 satisfactory quality refund",
                commonLawQuery = "Cavendish Square Holding Makdessi unfair contract terms",
                statuteKeywords = listOf("Consumer Rights")
            ),
            LegalSynonymRule(
                triggers = listOf("unsolicited", "silence", "invoice", "inertia selling", "offer*", "accept*", "postal rule", "revocation", "counter-offer"),
                doctrine = "Contract formation, acceptance by silence & inertia selling",
                causeOrProtection = "Consumer Contracts Regulations 2013; Consumer Rights Act 2015",
                statutoryQuery = "Consumer Contracts Regulations inertia selling unsolicited goods",
                commonLawQuery = "Felthouse v Bindley Brogden acceptance by conduct silence",
                statuteKeywords = listOf("Consumer Rights", "Consumer Contracts")
            ),
            LegalSynonymRule(
                triggers = listOf("indemnity", "liability cap", "exclusion clause", "limitation of liability", "penalty clause", "liquidated damages", "auto-renew*", "misrepresent*", "misleading", "false statement"),
                doctrine = "Contractual risk allocation, exclusion clauses & misrepresentation",
                causeOrProtection = "Unfair Contract Terms Act 1977; Misrepresentation Act 1967",
                statutoryQuery = "Unfair Contract Terms Act 1977 Misrepresentation Act 1967",
                commonLawQuery = "Triple Point Technology Makdessi penalty exclusion clause",
                statuteKeywords = listOf("Unfair Contract Terms", "Misrepresentation")
            ),
            LegalSynonymRule(
                triggers = listOf("negligen*", "dry rot", "surveyor", "valuer", "slipped", "tripped", "fell over", "trip hazard", "slip hazard", "personal injury", "injured", "duty of care", "medical negligence", "clinical negligence"),
                doctrine = "Negligence, occupiers' liability & duty of care",
                causeOrProtection = "Occupiers' Liability Act 1957; Latent Damage Act 1986",
                statutoryQuery = "Occupiers Liability Act 1957 Limitation Act 1980 latent damage",
                commonLawQuery = "Caparo Robinson v Chief Constable duty of care negligence",
                statuteKeywords = listOf("Occupiers' Liability", "Limitation"),
                limitationAlert = "Limitation Act 1980: 3 yrs personal injury (s 11); 6 yrs tort / 3 yrs latent knowledge (ss 2, 14A)"
            ),
            LegalSynonymRule(
                triggers = listOf("gdpr", "data breach", "personal data", "privacy", "ico", "leaked", "cctv", "surveillance", "dsar"),
                doctrine = "Data protection & misuse of private information",
                causeOrProtection = "UK GDPR; Data Protection Act 2018 s 168",
                statutoryQuery = "Data Protection Act 2018 UK GDPR compensation breach",
                commonLawQuery = "Lloyd v Google Vidal-Hall misuse of private information",
                statuteKeywords = listOf("Data Protection")
            ),
            LegalSynonymRule(
                triggers = listOf("defam*", "libel", "slander", "reputation", "defamatory review", "fake review", "online accusation"),
                doctrine = "Defamation & serious harm threshold",
                causeOrProtection = "Defamation Act 2013 ss 1–4",
                statutoryQuery = "Defamation Act 2013 serious harm honest opinion",
                commonLawQuery = "Lachaux v Independent Print serious harm defamation",
                statuteKeywords = listOf("Defamation"),
                limitationAlert = "Limitation Act 1980 s 4A: 1 year strict limitation for defamation"
            ),
            LegalSynonymRule(
                triggers = listOf("council", "local authority", "home office", "secretary of state", "judicial review", "planning permission", "planning appeal", "unlawful decision", "ultra vires"),
                doctrine = "Public law judicial review & procedural fairness",
                causeOrProtection = "Senior Courts Act 1981 s 31; Human Rights Act 1998",
                statutoryQuery = "Senior Courts Act 1981 judicial review Human Rights Act",
                commonLawQuery = "Wednesbury GCHQ Padfield judicial review illegality",
                statuteKeywords = listOf("Senior Courts", "Human Rights"),
                limitationAlert = "CPR r 54.5: Judicial review claim must be filed promptly and within 3 months (6 weeks planning)"
            ),
            LegalSynonymRule(
                triggers = listOf("noise", "smell", "boundary", "fence", "right of way", "easement", "trespass*", "neighbour", "neighbor", "overhang*"),
                doctrine = "Private nuisance, trespass & easements",
                causeOrProtection = "Law of Property Act 1925 s 62; common law nuisance",
                statutoryQuery = "Law of Property Act 1925 easement boundary nuisance",
                commonLawQuery = "Fearn v Tate Gallery Coventry v Lawrence private nuisance",
                statuteKeywords = listOf("Law of Property")
            ),
            LegalSynonymRule(
                triggers = listOf("last will", "under a will", "in the will", "made a will", "make a will", "wills", "probate", "deceased estate", "deceased's estate", "residuary estate", "net estate", "inherit*", "executor", "dependant", "disinherit*", "intestacy", "intestate", "testamentary"),
                doctrine = "Succession, wills & family provision",
                causeOrProtection = "Inheritance (Provision for Family and Dependants) Act 1975",
                statutoryQuery = "Inheritance Provision for Family and Dependants Act 1975",
                commonLawQuery = "Ilott v The Blue Cross testamentary freedom family provision",
                statuteKeywords = listOf("Inheritance (Provision for Family and Dependants)", "Wills"),
                limitationAlert = "1975 Act s 4: 6 months from grant of probate/representation"
            ),
            LegalSynonymRule(
                triggers = listOf("divorce", "matrimonial", "spouse", "maintenance", "custody", "child arrangements", "prenup*"),
                doctrine = "Matrimonial financial remedies & family law",
                causeOrProtection = "Matrimonial Causes Act 1973 s 25; Children Act 1989",
                statutoryQuery = "Matrimonial Causes Act 1973 financial remedy sharing",
                commonLawQuery = "White v White Miller Radmacher financial provision",
                statuteKeywords = listOf("Matrimonial Causes", "Children")
            ),
            LegalSynonymRule(
                triggers = listOf("bankrupt*", "insolven*", "winding up", "statutory demand", "liquidat*", "administrator", "creditor"),
                doctrine = "Insolvency & corporate rescue",
                causeOrProtection = "Insolvency Act 1986",
                statutoryQuery = "Insolvency Act 1986 statutory demand winding up",
                commonLawQuery = "Sequana BTI 2014 creditor duty insolvency",
                statuteKeywords = listOf("Insolvency")
            ),
            LegalSynonymRule(
                triggers = listOf("arrest*", "police", "assault", "self-defence", "self defence", "theft", "stolen", "fraud", "stop and search"),
                doctrine = "Criminal liability, police powers & defences",
                causeOrProtection = "PACE 1984; Offences Against the Person Act 1861; Theft Act 1968",
                statutoryQuery = "Police and Criminal Evidence Act 1984 Theft Act 1968",
                commonLawQuery = "Ivey v Genting R v Ghosh R v Ireland dishonesty assault",
                statuteKeywords = listOf("Police and Criminal Evidence", "Theft", "Fraud")
            ),
            LegalSynonymRule(
                triggers = listOf("wales", "welsh", "cardiff", "swansea", "senedd", "occupation contract", "renting homes"),
                doctrine = "Devolved Welsh housing & Senedd legislation",
                causeOrProtection = "Renting Homes (Wales) Act 2016",
                statutoryQuery = "Renting Homes Wales Act 2016 occupation contract",
                commonLawQuery = "Renting Homes Wales Act possession notice written statement",
                statuteKeywords = listOf("Renting Homes (Wales)")
            )
        )

        val matchedRules = synonymRules.filter { rule ->
            rule.triggers.any { trigger -> matchesLegalTrigger(lower, trigger) }
        }

        val tokens = query
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 4 && !stopWords.contains(it.lowercase()) }
            .distinct()

        val rawKeywordQ = tokens.take(5).joinToString(" ").ifBlank { query.take(60) }
        val statutoryQueries = (matchedRules.map { it.statutoryQuery } + listOf(rawKeywordQ))
            .filter { it.isNotBlank() }
            .distinct()
            .take(2)
        val commonLawQueries = (matchedRules.mapNotNull { it.commonLawQuery.takeIf(String::isNotBlank) } +
            listOfNotNull(tokens.drop(3).take(5).joinToString(" ").takeIf { it.isNotBlank() }))
            .distinct()
            .take(2)
        val statKeywords = (explicitActKeywords + matchedRules.flatMap { it.statuteKeywords })
            .distinct()
            .ifEmpty { tokens.take(2) }
            .take(4)

        return IssueFraming(
            chronologicalMaterialFacts = emptyList(),
            legalDoctrinesAndIssues = matchedRules.map { it.doctrine }.distinct().take(4),
            causesOfActionAndProtections = matchedRules.mapNotNull { it.causeOrProtection.takeIf(String::isNotBlank) }.distinct().take(4),
            limitationAlerts = matchedRules.mapNotNull { it.limitationAlert.takeIf(String::isNotBlank) }.distinct().take(3),
            statutorySearchQueries = statutoryQueries,
            commonLawSearchQueries = commonLawQueries,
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
        val initialLocalEntries = if (prioritiseLocalCorpus && localCorpusRepo != null && config.sourceToggles.bailiiAndTna) {
            runCatching {
                localCorpusRepo.searchLocalCorpus(
                    queries = framing.allFourQueries.ifEmpty { framing.statuteTitleKeywords },
                    maxResults = 6
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val primaryQuery = framing.allFourQueries.firstOrNull().orEmpty()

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

        val govUkDeferred = if (config.sourceToggles.bailiiAndTna && primaryQuery.isNotBlank()) {
            async(Dispatchers.IO) { fetchGovUkTribunalDecisions(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val judiciaryDeferred = if (config.sourceToggles.bailiiAndTna && primaryQuery.isNotBlank()) {
            async(Dispatchers.IO) { fetchJudiciaryUkDecisions(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val eurLexDeferred = if (config.sourceToggles.bailiiAndTna) {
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

        val combinedSearchContext = (
            framing.allFourQueries + framing.legalDoctrinesAndIssues + framing.statuteTitleKeywords
            ).joinToString(" ").lowercase()

        val hmrcDeferred = if (config.sourceToggles.ukOfficialDatabases && primaryQuery.isNotBlank() && shouldQueryHmrc(combinedSearchContext)) {
            async(Dispatchers.IO) { fetchHmrcManuals(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val hansardDeferred = if (config.sourceToggles.ukOfficialDatabases && primaryQuery.isNotBlank()) {
            async(Dispatchers.IO) {
                val actKeyword = framing.statuteTitleKeywords.firstOrNull()?.takeIf { it.contains(' ') && it.length >= 6 }
                val hansardQuery = actKeyword ?: primaryQuery
                val spoken = async { fetchHansardDebates(hansardQuery, corsProxyUrl) }
                val written = async { fetchWrittenStatements(hansardQuery, corsProxyUrl) }
                (spoken.await() + written.await())
                    .distinctBy { it.url.ifBlank { it.title.lowercase() } }
            }
        } else {
            async { emptyList() }
        }

        val gazetteDeferred = if (config.sourceToggles.ukOfficialDatabases && primaryQuery.isNotBlank() && shouldQueryGazette(combinedSearchContext)) {
            async(Dispatchers.IO) { fetchGazetteNotices(primaryQuery, corsProxyUrl) }
        } else {
            async { emptyList() }
        }

        val rawSortedTna = tnaDeferred.await()
            .sortedByDescending { it.publishedOrUpdated }
        val rawGovUkEntries = govUkDeferred.await()
        val rawJudiciaryEntries = judiciaryDeferred.await()
        val rawEurLexEntries = eurLexDeferred.await()
        val rawLegEntries = legDeferred.await()
        val validPitDate = config.pointInTimeDate.trim().takeIf { POINT_IN_TIME_DATE_REGEX.matches(it) }.orEmpty()
        val legEntries = if (validPitDate.isNotEmpty() && rawLegEntries.isNotEmpty()) {
            enrichLegislationAtPointInTime(rawLegEntries, validPitDate, corsProxyUrl)
        } else {
            rawLegEntries
        }
        val hmrcEntries = hmrcDeferred.await()
        val hansardEntries = hansardDeferred.await()
        val gazetteEntries = gazetteDeferred.await()

        // Deduplicate already-uncovered Local Corpus cases out of live sweeps BEFORE fetching extra XML or sending tokens to AI
        val (localEntriesAfterTna, sortedTna, tnaSkipped) = deduplicateAgainstLocalCorpus(initialLocalEntries, rawSortedTna)
        val (localEntriesAfterGov, govUkEntries, govSkipped) = deduplicateAgainstLocalCorpus(localEntriesAfterTna, rawGovUkEntries)
        val (localEntriesAfterJud, judiciaryEntries, judSkipped) = deduplicateAgainstLocalCorpus(localEntriesAfterGov, rawJudiciaryEntries)
        val (localEntriesAfterEur, eurLexEntries, eurSkipped) = deduplicateAgainstLocalCorpus(localEntriesAfterJud, rawEurLexEntries)

        // Only trace citations from NEW TNA judgments not already covered by the Local Corpus Vault
        val citedInTna = if (config.sourceToggles.bailiiAndTna && sortedTna.isNotEmpty()) {
            sortedTna.take(2).map { entry ->
                async(Dispatchers.IO) {
                    fetchCitedCasesFromTnaJudgment(entry, corsProxyUrl)
                }
            }.awaitAll().flatten().distinct().take(10)
        } else {
            emptyList()
        }

        // Auto-cache only newly uncovered live rulings into local FTS4 SQLite vault for future 0-token reuse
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

        // Always run Tavily when a key is provided so additional BAILII & commentary authorities are found alongside local hits
        val (rawBailiiWebHits, tavilyQueries) = if (tavilyApiKey.isNotBlank()) {
            runTavilyBailiiAndCommentarySearch(
                framing = framing,
                config = config,
                citedInTna = citedInTna,
                tavilyApiKey = tavilyApiKey.trim()
            )
        } else {
            emptyList<FederatedFeedEntry>() to emptyList()
        }
        val (finalLocalEntries, bailiiWebHits, tavilySkipped) = deduplicateAgainstLocalCorpus(localEntriesAfterEur, rawBailiiWebHits)

        FederatedSweepBundle(
            tnaEntries = sortedTna,
            legislationEntries = legEntries,
            citedAuthoritiesInTna = citedInTna,
            bailiiWebGroundingEntries = bailiiWebHits,
            tavilyQueriesExecuted = tavilyQueries,
            localCorpusEntries = finalLocalEntries,
            govUkTribunalEntries = govUkEntries,
            judiciaryEntries = judiciaryEntries,
            eurLexEntries = eurLexEntries,
            hmrcEntries = hmrcEntries,
            hansardEntries = hansardEntries,
            gazetteEntries = gazetteEntries,
            pointInTimeDateUsed = validPitDate,
            skippedExternalGroundingForLocalSavings = false,
            localDedupSkippedCount = tnaSkipped + govSkipped + judSkipped + eurSkipped + tavilySkipped
        )
    }

    internal data class LocalCorpusDedupResult(
        val enrichedLocalEntries: List<FederatedFeedEntry>,
        val uncoveredLiveEntries: List<FederatedFeedEntry>,
        val skippedDuplicateCount: Int
    )

    internal fun deduplicateAgainstLocalCorpus(
        localEntries: List<FederatedFeedEntry>,
        liveEntries: List<FederatedFeedEntry>
    ): LocalCorpusDedupResult {
        if (localEntries.isEmpty() || liveEntries.isEmpty()) {
            return LocalCorpusDedupResult(localEntries, liveEntries, 0)
        }
        val enrichedLocal = localEntries.toMutableList()
        val urlIndex = mutableMapOf<String, Int>()
        val neutralIndex = mutableMapOf<String, Int>()
        val titleIndex = mutableMapOf<String, Int>()

        enrichedLocal.forEachIndexed { idx, entry ->
            normalizedCaseUrlKey(entry.url)?.let { urlIndex.putIfAbsent(it, idx) }
            extractCaseNeutralKey(entry.title)?.let { neutralIndex.putIfAbsent(it, idx) }
            normalizedCaseTitleKey(entry.title)?.let { titleIndex.putIfAbsent(it, idx) }
        }

        val uncovered = mutableListOf<FederatedFeedEntry>()
        var skipped = 0
        for (live in liveEntries) {
            val matchIdx = normalizedCaseUrlKey(live.url)?.let { urlIndex[it] }
                ?: extractCaseNeutralKey(live.title)?.let { neutralIndex[it] }
                ?: normalizedCaseTitleKey(live.title)?.let { titleIndex[it] }
            if (matchIdx != null) {
                skipped++
                val existing = enrichedLocal[matchIdx]
                val upgradeUrl = live.url.startsWith("http", ignoreCase = true) &&
                    (existing.url.isBlank() || (
                        !existing.url.contains("caselaw.nationalarchives.gov.uk", ignoreCase = true) &&
                            live.url.contains("caselaw.nationalarchives.gov.uk", ignoreCase = true)
                        ))
                if (upgradeUrl) {
                    enrichedLocal[matchIdx] = existing.copy(url = live.url)
                    normalizedCaseUrlKey(live.url)?.let { urlIndex.putIfAbsent(it, matchIdx) }
                }
            } else {
                uncovered += live
            }
        }
        return LocalCorpusDedupResult(enrichedLocal, uncovered, skipped)
    }

    private fun normalizedCaseUrlKey(rawUrl: String): String? {
        val cleaned = rawUrl.trim().lowercase()
            .removeSuffix("/data.xml")
            .removeSuffix("/data.akn")
            .trimEnd('/')
        return cleaned.takeIf { it.startsWith("http") }
    }

    private fun extractCaseNeutralKey(title: String): String? =
        NEUTRAL_CITATION_FINDER.find(title.uppercase())?.value
            ?.replace(Regex("\\s+"), " ")
            ?.trim()

    private fun normalizedCaseTitleKey(title: String): String? {
        val stripped = title
            .replace(NEUTRAL_CITATION_FINDER, " ")
            .replace(LAW_REPORT_CITATION_FINDER, " ")
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
        return stripped.takeIf { it.length >= 6 }
    }

    private fun FederatedFeedEntry.toLocalRecord(
        corpusName: String,
        isUserCorpus: Boolean,
        citedCases: String = "",
        fullTextOverride: String? = null
    ): LocalCaseLawRecord {
        val body = fullTextOverride?.takeIf { it.isNotBlank() } ?: summary.ifBlank { title }
        return LocalCaseLawRecord(
            docKey = "",
            corpusName = corpusName,
            title = title,
            citation = "",
            court = courtOrLegislationType,
            decisionYear = 0,
            publishedDate = publishedOrUpdated,
            url = url,
            summary = summary.ifBlank { body.take(360) },
            fullTextExcerpt = if (fullTextOverride != null) body else "$title. $summary",
            citedCases = citedCases,
            isUserCorpus = isUserCorpus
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
            records += entry.toLocalRecord(
                corpusName = "Auto-Cached TNA Rulings",
                isUserCorpus = false,
                citedCases = cited,
                fullTextOverride = richBody
            )
        }
        govUkEntries.take(6).forEach { entry ->
            records += entry.toLocalRecord("Auto-Cached GOV.UK Tribunals", isUserCorpus = false)
        }
        judiciaryEntries.take(4).forEach { entry ->
            records += entry.toLocalRecord("Auto-Cached Judiciary.uk", isUserCorpus = false)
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
                    records += entry.toLocalRecord(
                        corpusName = "TNA Latest Judgments (Offline Mirror)",
                        isUserCorpus = true,
                        citedCases = cited,
                        fullTextOverride = bodyText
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
                        records += e.toLocalRecord("GOV.UK Tribunals Decisions", isUserCorpus = true)
                    }
                }
            }
            "judiciary" -> {
                val raw = executeGet(
                    applyProxyIfConfigured("https://www.judiciary.uk/wp-json/wp/v2/posts?per_page=20", corsProxyUrl),
                    "application/json"
                ).orEmpty()
                parseJudiciaryWpJson(raw).forEach { e ->
                    records += e.toLocalRecord("Courts & Tribunals Judiciary (UK)", isUserCorpus = true)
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

    private fun shouldQueryHmrc(lowerText: String): Boolean {
        val terms = listOf("tax", "hmrc", "ir35", "vat", "paye", "income", "capital gain", "inheritance", "stamp duty", "off-payroll", "itepa", "contractor", "self-employed", "employment status", "revenue")
        return terms.any { it in lowerText }
    }

    private fun shouldQueryGazette(lowerText: String): Boolean {
        val terms = listOf("insolvency", "bankrupt", "winding up", "winding-up", "liquidation", "liquidator", "administrator", "creditor", "statutory demand", "probate", "gazette", "dissolved", "receivership")
        return terms.any { it in lowerText }
    }

    private fun fetchHmrcManuals(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = query.trim().take(75)
        if (cleaned.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val url = "https://www.gov.uk/api/search.json?q=$enc&filter_format=hmrc_manual&filter_format=hmrc_manual_section&count=4"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json") ?: return emptyList()
        return parseGovUkSearchJson(raw, "HMRC Internal Manual (GOV.UK)").map {
            it.copy(sweepSource = "HMRC Internal Manuals API")
        }
    }

    private fun fetchHansardDebates(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = query.trim().take(70)
        if (cleaned.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val url = "https://hansard-api.parliament.uk/search/contributions/Spoken.json?queryParameters.searchTerm=$enc&queryParameters.take=5&queryParameters.orderBy=SittingDateDesc"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json") ?: return emptyList()
        return parseHansardJson(raw)
    }

    internal fun parseHansardJson(jsonBody: String): List<FederatedFeedEntry> {
        if (jsonBody.isBlank()) return emptyList()
        return runCatching {
            val trimmed = jsonBody.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("Results") ?: root.optJSONArray("results") ?: return@runCatching emptyList()
            }
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val debateTitle = item.optString("DebateSection", "").ifBlank { item.optString("Title", "") }.trim()
                val member = item.optString("MemberName", "").ifBlank { item.optString("AttributedTo", "") }.trim()
                val house = item.optString("House", "").trim()
                val date = item.optString("SittingDate", "").take(10)
                val rawText = item.optString("ContributionTextFull", "")
                    .ifBlank { item.optString("ContributionText", "") }
                    .ifBlank { item.optString("Value", "") }
                val cleanExcerpt = cleanHtmlTags(rawText).take(300)
                val extId = item.optString("DebateSectionExtId", "").trim()
                val rawUrl = item.optString("Url", "").trim()
                val resolvedUrl = when {
                    rawUrl.startsWith("http", ignoreCase = true) -> rawUrl
                    extId.isNotBlank() && date.length == 10 ->
                        "https://hansard.parliament.uk/${if (house.equals("Lords", true)) "Lords" else "Commons"}/$date/debates/$extId"
                    else -> "https://hansard.parliament.uk/"
                }
                val title = listOfNotNull(
                    debateTitle.takeIf { it.isNotBlank() },
                    member.takeIf { it.isNotBlank() }?.let { "($it)" }
                ).joinToString(" ").ifBlank { "Hansard Parliamentary Contribution" }
                if (cleanExcerpt.isNotBlank() || debateTitle.isNotBlank()) {
                    out += FederatedFeedEntry(
                        sweepSource = "UK Parliament Hansard (Spoken Debates)",
                        title = title,
                        url = resolvedUrl,
                        courtOrLegislationType = if (house.isNotBlank()) "Hansard · House of $house" else "UK Parliament Hansard",
                        publishedOrUpdated = date,
                        summary = cleanExcerpt
                    )
                }
            }
            out.take(5)
        }.getOrDefault(emptyList())
    }

    private fun fetchWrittenStatements(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = query.trim().take(70)
        if (cleaned.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val url = "https://questions-statements-api.parliament.uk/api/writtenstatements/statements?searchTerm=$enc&take=3"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/json") ?: return emptyList()
        return parseWrittenStatementsJson(raw)
    }

    internal fun parseWrittenStatementsJson(jsonBody: String): List<FederatedFeedEntry> {
        if (jsonBody.isBlank()) return emptyList()
        return runCatching {
            val trimmed = jsonBody.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("results") ?: root.optJSONArray("Results") ?: return@runCatching emptyList()
            }
            val out = mutableListOf<FederatedFeedEntry>()
            for (i in 0 until arr.length()) {
                val wrapper = arr.optJSONObject(i) ?: continue
                val item = wrapper.optJSONObject("value") ?: wrapper
                val rawTitle = if (item.isNull("title")) "" else item.optString("title", "").trim()
                val uin = if (item.isNull("uin")) "" else item.optString("uin", "").trim()
                val id = item.optLong("id", 0L)
                val house = if (item.isNull("house")) "" else item.optString("house", "").trim()
                val date = if (item.isNull("dateMade")) "" else item.optString("dateMade", "").take(10)
                val memberName = item.optJSONObject("answeringMember")?.optString("name", "")?.trim().orEmpty()
                    .ifBlank { if (item.isNull("memberName")) "" else item.optString("memberName", "").trim() }
                val rawText = if (item.isNull("statementText")) "" else item.optString("statementText", "")
                val cleanText = cleanHtmlTags(rawText).take(300)
                val resolvedUrl = when {
                    uin.isNotBlank() && date.length == 10 ->
                        "https://questions-statements.parliament.uk/written-statements/detail/$date/$uin"
                    id > 0L ->
                        "https://questions-statements-api.parliament.uk/api/writtenstatements/statements/$id"
                    else -> "https://questions-statements.parliament.uk/"
                }
                val title = listOfNotNull(
                    rawTitle.takeIf { it.isNotBlank() },
                    uin.takeIf { it.isNotBlank() }?.let { "[$it]" },
                    memberName.takeIf { it.isNotBlank() }?.let { "($it)" }
                ).joinToString(" ").ifBlank { "Parliamentary Written Ministerial Statement" }
                if (rawTitle.isNotBlank() || cleanText.isNotBlank()) {
                    out += FederatedFeedEntry(
                        sweepSource = "UK Parliament Written Statements",
                        title = title,
                        url = resolvedUrl,
                        courtOrLegislationType = if (house.isNotBlank()) "Written Statement · $house" else "UK Parliament Written Statement",
                        publishedOrUpdated = date,
                        summary = cleanText
                    )
                }
            }
            out.take(3)
        }.getOrDefault(emptyList())
    }

    private fun fetchGazetteNotices(
        query: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> {
        val cleaned = query.trim().take(70)
        if (cleaned.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(cleaned, "UTF-8")
        val url = "https://www.thegazette.co.uk/all-notices/notice.data.feed?text=$enc"
        val raw = executeGet(applyProxyIfConfigured(url, corsProxyUrl), "application/atom+xml, application/xml, text/xml")
            ?: return emptyList()
        return parseGazetteFeed(raw)
    }

    internal fun parseGazetteFeed(xmlBody: String): List<FederatedFeedEntry> {
        if (xmlBody.isBlank()) return emptyList()
        return parseAtomXml(
            xml = xmlBody,
            sweepSource = "The Gazette Official Notices",
            defaultType = "Official Statutory Notice",
            maxEntries = 3
        )
    }

    internal fun buildLegislationPointInTimeUrls(baseUrl: String, date: String): Pair<String, String>? {
        val cleanDate = date.trim()
        if (!POINT_IN_TIME_DATE_REGEX.matches(cleanDate)) return null
        val m = LEGISLATION_ACT_URL_REGEX.find(baseUrl.trim()) ?: return null
        val type = m.groupValues[1]
        val year = m.groupValues[2]
        val number = m.groupValues[3]
        val htmlUrl = "https://www.legislation.gov.uk/$type/$year/$number/$cleanDate"
        val xmlUrl = "$htmlUrl/data.xml"
        return htmlUrl to xmlUrl
    }

    private suspend fun enrichLegislationAtPointInTime(
        entries: List<FederatedFeedEntry>,
        date: String,
        corsProxyUrl: String
    ): List<FederatedFeedEntry> = coroutineScope {
        entries.mapIndexed { idx, entry ->
            if (idx >= 3) {
                async { entry }
            } else {
                async(Dispatchers.IO) {
                    val urls = buildLegislationPointInTimeUrls(entry.url, date) ?: return@async entry
                    val xml = executeGet(applyProxyIfConfigured(urls.second, corsProxyUrl), "application/xml, text/xml")
                    if (xml.isNullOrBlank()) {
                        entry
                    } else {
                        val excerpt = cleanHtmlTags(xml).take(420)
                        entry.copy(
                            title = "${entry.title} [As at $date]",
                            url = urls.first,
                            publishedOrUpdated = date,
                            summary = if (excerpt.isNotBlank()) "Point-in-time snapshot ($date): $excerpt" else entry.summary
                        )
                    }
                }
            }
        }.awaitAll()
    }

    suspend fun fetchPointInTimeStatuteSnapshot(
        statuteUrl: String,
        date: String,
        corsProxyUrl: String
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        val urls = buildLegislationPointInTimeUrls(statuteUrl, date) ?: return@withContext null
        val xml = executeGet(applyProxyIfConfigured(urls.second, corsProxyUrl), "application/xml, text/xml")
            ?: return@withContext null
        val text = cleanHtmlTags(xml).take(1_600)
        urls.first to text
    }

    suspend fun verifyCaseCitationTreatment(
        caseName: String,
        oscolaCitation: String,
        corsProxyUrl: String,
        localCorpusRepo: LocalCaseLawRepository? = null
    ): CitatorVerificationResult = withContext(Dispatchers.IO) {
        val neutralMatch = NEUTRAL_CITATION_FINDER.find(oscolaCitation)?.value?.trim()
            ?: NEUTRAL_CITATION_FINDER.find(caseName)?.value?.trim()
        val reportMatch = LAW_REPORT_CITATION_FINDER.find(oscolaCitation)?.value?.trim()
        val cleanName = caseName.replace("*", "").trim()
        val lookupNeedle = neutralMatch ?: reportMatch ?: cleanName.take(60)
        val offlineChecked = localCorpusRepo != null

        // 1. Offline Local Vault Reverse-Citations FIRST (0 network, 0 AI tokens)
        val localHits = if (localCorpusRepo != null) {
            val byCite = localCorpusRepo.findReverseCitations(lookupNeedle, maxResults = 4)
            if (byCite.isNotEmpty() || cleanName.isBlank() || lookupNeedle.equals(cleanName, ignoreCase = true)) {
                byCite
            } else {
                localCorpusRepo.findReverseCitations(cleanName.take(40), maxResults = 4)
            }
        } else {
            emptyList()
        }

        // 2. Live TNA Find Case Law reverse-citation query (1,000 req / 5 mins free)
        val queryParam = if (neutralMatch != null || reportMatch != null) {
            "\"$lookupNeedle\""
        } else {
            lookupNeedle
        }
        val encoded = URLEncoder.encode(queryParam, "UTF-8")
        val atomXml = executeGet(
            applyProxyIfConfigured("https://caselaw.nationalarchives.gov.uk/atom.xml?query=$encoded", corsProxyUrl)
        ).orEmpty()
        val liveTnaHits = parseAtomXml(
            xml = atomXml,
            sweepSource = "TNA Reverse-Citation Lookup",
            defaultType = "Judgment",
            maxEntries = 6
        ).filterNot { hit ->
            val normHit = hit.title.lowercase()
            val targetShort = cleanName.take(22).lowercase()
            neutralMatch != null && normHit.startsWith(targetShort) && normHit.contains(neutralMatch.lowercase())
        }

        val citingAuthorities = mutableListOf<CitatorCitingAuthority>()
        for (hit in localHits.take(3)) {
            val (tag, _) = classifyCitationContext(hit.summary)
            citingAuthorities += CitatorCitingAuthority(
                title = hit.title,
                url = hit.url,
                sourceLabel = hit.sweepSource,
                publishedDate = hit.publishedOrUpdated,
                treatmentTag = tag,
                contextSnippet = hit.summary
            )
        }

        // Inspect XML context sentences for top 3 live TNA hits
        val enrichedLive = coroutineScope {
            liveTnaHits.take(4).map { hit ->
                async(Dispatchers.IO) {
                    var snippet = hit.summary
                    if (hit.url.startsWith("https://caselaw.nationalarchives.gov.uk/", ignoreCase = true)) {
                        val base = hit.url.trim().trimEnd('/')
                        val xmlUrl = if (base.endsWith("/data.xml", true)) base else "$base/data.xml"
                        val docXml = executeGet(applyProxyIfConfigured(xmlUrl, corsProxyUrl), "application/xml, text/xml")
                        if (!docXml.isNullOrBlank()) {
                            val plain = cleanHtmlTags(docXml)
                            val needleForContext = neutralMatch ?: cleanName.substringBefore("[").trim().take(28)
                            val idx = plain.indexOf(needleForContext, ignoreCase = true)
                            if (idx >= 0) {
                                val start = (idx - 100).coerceAtLeast(0)
                                val end = (idx + needleForContext.length + 180).coerceAtMost(plain.length)
                                snippet = "…${plain.substring(start, end).trim()}…"
                            }
                        }
                    }
                    val (tag, _) = classifyCitationContext(snippet)
                    CitatorCitingAuthority(
                        title = hit.title,
                        url = hit.url,
                        sourceLabel = "TNA Find Case Law (2001–Present)",
                        publishedDate = hit.publishedOrUpdated,
                        treatmentTag = tag,
                        contextSnippet = snippet
                    )
                }
            }.awaitAll()
        }

        val combinedCiting = (citingAuthorities + enrichedLive)
            .distinctBy { it.url.ifBlank { it.title.lowercase() } }
            .take(6)

        val status = resolveOverallCitatorStatus(combinedCiting)
        val summary = when {
            combinedCiting.isEmpty() ->
                "No subsequent TNA or Local Vault rulings matched \"$lookupNeedle\". Verify older pre-2001 reporters or recent appeals on BAILII."
            status == CitatorSignalStatus.ADVERSE_SIGNAL_CAUTION ->
                "Found ${combinedCiting.size} citing judgment(s) including adverse/overruling language near \"$lookupNeedle\". Review excerpts before relying."
            status == CitatorSignalStatus.DISTINGUISHED_OR_QUALIFIED ->
                "Found ${combinedCiting.size} citing judgment(s) including distinguishing/qualifying remarks on \"$lookupNeedle\"."
            status == CitatorSignalStatus.APPLIED_OR_FOLLOWED ->
                "Found ${combinedCiting.size} citing judgment(s) applying or following \"$lookupNeedle\" with no adverse TNA treatment detected."
            else ->
                "Found ${combinedCiting.size} citing judgment(s) referencing \"$lookupNeedle\" in TNA / Local Vault."
        }

        CitatorVerificationResult(
            targetQuery = lookupNeedle,
            status = status,
            summary = summary,
            citingCases = combinedCiting,
            checkedOfflineFirst = offlineChecked
        )
    }

    internal fun classifyCitationContext(snippet: String): Pair<String, Int> {
        val lower = snippet.lowercase()
        val adverse = listOf("overruled", "not followed", "declined to follow", "disapproved", "no longer good law", "doubted", "departed from", "per incuriam", "superseded")
        val qualified = listOf("distinguished", "confined", "explained", "qualified", "questioned", "modified")
        val positive = listOf("applied", "followed", "affirmed", "approved", "endorsed", "reaffirmed", "upheld")
        return when {
            adverse.any { it in lower } -> "Adverse / Overruled Signal" to 3
            qualified.any { it in lower } -> "Distinguished / Qualified" to 2
            positive.any { it in lower } -> "Applied / Followed" to 1
            else -> "Cited" to 0
        }
    }

    internal fun resolveOverallCitatorStatus(citingCases: List<CitatorCitingAuthority>): CitatorSignalStatus {
        if (citingCases.isEmpty()) return CitatorSignalStatus.NO_ADVERSE_FOUND
        val maxSeverity = citingCases.maxOfOrNull { classifyCitationContext(it.treatmentTag + " " + it.contextSnippet).second } ?: 0
        return when (maxSeverity) {
            3 -> CitatorSignalStatus.ADVERSE_SIGNAL_CAUTION
            2 -> CitatorSignalStatus.DISTINGUISHED_OR_QUALIFIED
            1 -> CitatorSignalStatus.APPLIED_OR_FOLLOWED
            else -> CitatorSignalStatus.CITED_NEUTRAL
        }
    }

    companion object {
        private val POINT_IN_TIME_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        private val LEGISLATION_ACT_URL_REGEX = Regex(
            """legislation\.gov\.uk/([a-z]+)/(\d{4})/(\d+)""",
            RegexOption.IGNORE_CASE
        )
        private val NEUTRAL_CITATION_FINDER = Regex("""\[\d{4}]\s+[A-Z]{2,}(?:\s+[A-Za-z0-9()]+)?\s+\d+""")
        private val LAW_REPORT_CITATION_FINDER = Regex("""(?:\[\d{4}]|\(\d{4}\))\s+(?:\d+\s+)?[A-Z][A-Za-z.\s]{1,12}\d+""")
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
