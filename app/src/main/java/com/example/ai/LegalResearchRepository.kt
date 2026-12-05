package com.example.ai

import android.util.Log
import com.example.data.FederatedAtomSearchClient
import com.example.data.LocalCaseLawRepository
import com.example.model.AnalysisSection
import com.example.model.AuthorityCurrencyStatus
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
import com.example.model.CitatorVerificationResult
import com.example.model.CommentarySource
import com.example.model.FederatedFeedEntry
import com.example.model.GroundingSource
import com.example.model.IssueFraming
import com.example.model.LegalResearchResult
import com.example.model.StatuteAuthority
import com.example.model.WorkspaceConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GroundingMetadata
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private const val TAG = "LegalResearchRepo"

// Firebase AI Logic models (smart routing: Flash-Lite default, Hydrogen for Deep Analysis Pro)
private const val FIREBASE_FLASH_MODEL = "gemini-3.5-flash-lite"
private const val FIREBASE_PRO_MODEL = "gemini-4-hydrogen"

// BYOK Google AI Studio models (Flash-Lite default for free/ultra-cheap tier, Hydrogen for Deep Analysis)
private const val BYOK_FLASH_MODEL = "gemini-3.5-flash-lite"
private const val BYOK_PRO_MODEL = "gemini-4-hydrogen"

private const val PRIMARY_TIMEOUT_MS = 60_000L
private const val PRO_PRIMARY_TIMEOUT_MS = 95_000L
private const val FALLBACK_TIMEOUT_MS = 80_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val NEUTRAL_CITATION_REGEX = Regex("\\[\\d{4}]\\s+[A-Z0-9/]+\\s+\\d+")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class LegalResearchRepository {

    private val atomClient = FederatedAtomSearchClient()
    private val byokClient = GeminiByokRestClient()
    private val openAiClient = OpenAiCompatibleRestClient()
    private val groundingBlockedKeys = mutableSetOf<String>()
    private val proBlockedKeys = mutableSetOf<String>()
    private val routeCooldowns = mutableMapOf<String, Long>()

    fun clearRouteCooldowns() {
        synchronized(routeCooldowns) {
            routeCooldowns.clear()
        }
        groundingBlockedKeys.clear()
        proBlockedKeys.clear()
    }

    fun extractLocalSearchHints(query: String): IssueFraming =
        atomClient.extractLocalSearchHints(query)

    private fun createFirebaseStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int,
        enableGoogleSearch: Boolean
    ): GenerativeModel {
        val systemContent = content {
            text(LegalSystemInstructions.CORE_SYSTEM_INSTRUCTION.trim())
        }
        val config = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
        return if (enableGoogleSearch) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
                systemInstruction = systemContent,
                tools = listOf(Tool.googleSearch())
            )
        } else {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config,
                systemInstruction = systemContent
            )
        }
    }

    private val fbResearchFlashNoSearch by lazy {
        createFirebaseStructuredModel(
            modelName = FIREBASE_FLASH_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = LegalSystemInstructions.researchPackSchema,
            maxTokens = 8192,
            enableGoogleSearch = false
        )
    }

    private val fbResearchFlash by lazy {
        createFirebaseStructuredModel(
            modelName = FIREBASE_FLASH_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = LegalSystemInstructions.researchPackSchema,
            maxTokens = 8192,
            enableGoogleSearch = true
        )
    }

    private val fbResearchProNoSearch by lazy {
        createFirebaseStructuredModel(
            modelName = FIREBASE_PRO_MODEL,
            level = ThinkingLevel.LOW,
            schema = LegalSystemInstructions.researchPackSchema,
            maxTokens = 8192,
            enableGoogleSearch = false
        )
    }

    private val fbResearchPro by lazy {
        createFirebaseStructuredModel(
            modelName = FIREBASE_PRO_MODEL,
            level = ThinkingLevel.LOW,
            schema = LegalSystemInstructions.researchPackSchema,
            maxTokens = 8192,
            enableGoogleSearch = true
        )
    }

    private val fbIssueSpotterFlash by lazy {
        createFirebaseStructuredModel(
            modelName = FIREBASE_FLASH_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = LegalSystemInstructions.stageAFramingSchema,
            maxTokens = 1400,
            enableGoogleSearch = false
        )
    }

    internal fun isSpendCapError(rawMessage: String?): Boolean {
        val message = rawMessage.orEmpty().lowercase()
        return "monthly spending cap" in message ||
            "spending cap" in message ||
            "ai.studio/spend" in message
    }

    internal fun isGroundingError(rawMessage: String?): Boolean {
        val message = rawMessage.orEmpty().lowercase()
        return "google_search" in message ||
            "search grounding" in message ||
            "grounding" in message ||
            "tool" in message
    }

    private fun isTransientFirebaseFailure(e: Exception): Boolean {
        if (isSpendCapError(e.message)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    fun collectZeroTokenFeedEntries(
        bundle: FederatedAtomSearchClient.FederatedSweepBundle
    ): List<FederatedFeedEntry> {
        return bundle.allEntries().distinctBy { entry ->
            entry.url.trim().ifBlank { "${entry.sweepSource}:${entry.title}".lowercase() }
        }
    }

    private data class GroundedInferenceResult(
        val jsonText: String,
        val webSearchQueries: List<String>,
        val groundingSources: List<GroundingSource>,
        val modelUsed: String,
        val groundingFallbackNote: String? = null
    )

    private suspend fun collectFirebaseStream(
        model: GenerativeModel,
        modelLabel: String,
        prompt: String
    ): GroundedInferenceResult {
        val buffer = StringBuilder()
        var latestGrounding: GroundingMetadata? = null
        model.generateContentStream(prompt).collect { chunk: GenerateContentResponse ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
            val candidateGrounding = chunk.candidates.firstOrNull()?.groundingMetadata
            if (candidateGrounding != null) {
                latestGrounding = candidateGrounding
            }
        }
        val sources = latestGrounding?.groundingChunks
            ?.mapNotNull { chunk ->
                val web = chunk.web
                val uri = web?.uri
                if (!uri.isNullOrBlank()) {
                    GroundingSource(
                        title = web.title?.takeIf { it.isNotBlank() } ?: uri,
                        url = uri
                    )
                } else {
                    null
                }
            }
            ?.distinctBy { it.url }
            .orEmpty()

        return GroundedInferenceResult(
            jsonText = buffer.toString(),
            webSearchQueries = latestGrounding?.webSearchQueries.orEmpty(),
            groundingSources = sources,
            modelUsed = modelLabel
        )
    }

    suspend fun runFederatedSweeps1And2(
        framing: IssueFraming,
        config: WorkspaceConfig,
        byok: ByokSettings,
        localCorpusRepo: LocalCaseLawRepository? = null
    ): FederatedAtomSearchClient.FederatedSweepBundle =
        atomClient.runSweeps1And2(
            framing = framing,
            config = config,
            corsProxyUrl = byok.corsProxyUrl,
            tavilyApiKey = byok.tavilyApiKey,
            localCorpusRepo = localCorpusRepo,
            prioritiseLocalCorpus = byok.prioritiseLocalCorpus
        )

    suspend fun syncLiveDatabaseToLocalCorpus(
        localCorpusRepo: LocalCaseLawRepository,
        corsProxyUrl: String,
        sourceType: String
    ): Int = atomClient.syncLiveBatchToLocalCorpus(
        localRepo = localCorpusRepo,
        corsProxyUrl = corsProxyUrl,
        sourceType = sourceType
    )

    suspend fun verifyCaseCitationTreatment(
        caseName: String,
        oscolaCitation: String,
        corsProxyUrl: String,
        localCorpusRepo: LocalCaseLawRepository? = null
    ): CitatorVerificationResult = atomClient.verifyCaseCitationTreatment(
        caseName = caseName,
        oscolaCitation = oscolaCitation,
        corsProxyUrl = corsProxyUrl,
        localCorpusRepo = localCorpusRepo
    )

    suspend fun fetchPointInTimeStatuteSnapshot(
        statuteUrl: String,
        date: String,
        corsProxyUrl: String
    ): Pair<String, String>? = atomClient.fetchPointInTimeStatuteSnapshot(
        statuteUrl = statuteUrl,
        date = date,
        corsProxyUrl = corsProxyUrl
    )

    suspend fun runStageAIssueSpotter(
        query: String,
        config: WorkspaceConfig,
        byok: ByokSettings,
        localFallbackHints: IssueFraming,
        firebaseAvailable: Boolean = true
    ): IssueFraming {
        val prompt = LegalSystemInstructions.buildIssueSpotterPrompt(query, config)
        val openAiFramingPrompt = "$prompt\nReturn ONLY a JSON object with keys: chronologicalMaterialFacts, legalDoctrinesAndIssues, causesOfActionAndProtections, limitationAlerts, statutorySearchQueries (2 items), commonLawSearchQueries (2 items), statuteTitleKeywords (2-3 items)."
        val failoverChain = orderActiveFailoverCandidates(byok.buildEfficiencyFailoverChain())

        var framingObj: JSONObject? = null
        for (candidate in failoverChain) {
            try {
                val jsonText = if (candidate.isGemini) {
                    withTimeout(25_000L) {
                        byokClient.generateStructuredJson(
                            apiKey = candidate.apiKey,
                            modelName = BYOK_FLASH_MODEL,
                            systemInstruction = LegalSystemInstructions.COMPACT_SYSTEM_INSTRUCTION.trim(),
                            prompt = prompt,
                            responseSchemaJson = LegalSystemInstructions.stageAFramingJsonSchema,
                            maxOutputTokens = 1400,
                            enableGoogleSearch = false
                        ).jsonText
                    }
                } else {
                    withTimeout(30_000L) {
                        openAiClient.generateStructuredJson(
                            baseUrl = candidate.baseUrl,
                            modelName = candidate.modelName,
                            apiKey = candidate.apiKey,
                            systemInstruction = LegalSystemInstructions.COMPACT_SYSTEM_INSTRUCTION.trim(),
                            prompt = openAiFramingPrompt
                        ).jsonText
                    }
                }
                val parsed = runCatching { JSONTokener(jsonText).nextValue() as? JSONObject }.getOrNull()
                if (parsed != null) {
                    framingObj = parsed
                    break
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Stage-A Issue Spotter timed out on ${candidate.label}; trying next route")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Stage-A Issue Spotter failed on ${candidate.label}: ${e.message}")
            }
        }

        if (framingObj == null && firebaseAvailable && (failoverChain.isEmpty() || byok.autoFailoverEnabled)) {
            try {
                val fbText = withTimeout(25_000L) {
                    collectFirebaseStream(
                        model = fbIssueSpotterFlash,
                        modelLabel = "Firebase · $FIREBASE_FLASH_MODEL",
                        prompt = prompt
                    ).jsonText
                }
                framingObj = runCatching { JSONTokener(fbText).nextValue() as? JSONObject }.getOrNull()
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Stage-A Issue Spotter timed out on Firebase; falling back to local synonym hints")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Stage-A Issue Spotter failed on Firebase: ${e.message}")
            }
        }

        if (framingObj == null) {
            return localFallbackHints
        }

        val statutory = framingObj.optStringList("statutorySearchQueries").ifEmpty { localFallbackHints.statutorySearchQueries }.take(2)
        val commonLaw = framingObj.optStringList("commonLawSearchQueries").ifEmpty { localFallbackHints.commonLawSearchQueries }.take(2)
        val mergedStatuteKw = (framingObj.optStringList("statuteTitleKeywords") + localFallbackHints.statuteTitleKeywords)
            .distinct()
            .take(4)

        return IssueFraming(
            chronologicalMaterialFacts = framingObj.optStringList("chronologicalMaterialFacts"),
            legalDoctrinesAndIssues = framingObj.optStringList("legalDoctrinesAndIssues").ifEmpty { localFallbackHints.legalDoctrinesAndIssues },
            causesOfActionAndProtections = framingObj.optStringList("causesOfActionAndProtections").ifEmpty { localFallbackHints.causesOfActionAndProtections },
            limitationAlerts = framingObj.optStringList("limitationAlerts").ifEmpty { localFallbackHints.limitationAlerts },
            statutorySearchQueries = statutory,
            commonLawSearchQueries = commonLaw,
            statuteTitleKeywords = mergedStatuteKw
        )
    }

    suspend fun runSingleCallResearch(
        query: String,
        config: WorkspaceConfig,
        byok: ByokSettings,
        localHints: IssueFraming,
        sweepsBundle: FederatedAtomSearchClient.FederatedSweepBundle,
        firebaseAvailable: Boolean = true
    ): LegalResearchResult {
        val extraEntries = sweepsBundle.govUkTribunalEntries + sweepsBundle.judiciaryEntries + sweepsBundle.eurLexEntries
        val ukOfficialEntries = sweepsBundle.hmrcEntries + sweepsBundle.hansardEntries + sweepsBundle.gazetteEntries
        val fullPrompt = LegalSystemInstructions.buildSingleCallResearchPrompt(
            query = query,
            config = config,
            localHints = localHints,
            tnaFeedEntries = sweepsBundle.tnaEntries,
            legislationFeedEntries = sweepsBundle.legislationEntries,
            citedAuthoritiesInTna = sweepsBundle.citedAuthoritiesInTna,
            bailiiWebGroundingEntries = sweepsBundle.bailiiWebGroundingEntries,
            localCorpusEntries = sweepsBundle.localCorpusEntries,
            extraTribunalAndJudiciaryEntries = extraEntries,
            ukOfficialEntries = ukOfficialEntries,
            pointInTimeDate = sweepsBundle.pointInTimeDateUsed
        )
        val compactPrompt = LegalSystemInstructions.buildCompactSingleCallPrompt(
            query = query,
            config = config,
            tnaFeedEntries = sweepsBundle.tnaEntries,
            legislationFeedEntries = sweepsBundle.legislationEntries,
            citedAuthoritiesInTna = sweepsBundle.citedAuthoritiesInTna,
            bailiiWebGroundingEntries = sweepsBundle.bailiiWebGroundingEntries,
            localCorpusEntries = sweepsBundle.localCorpusEntries,
            extraTribunalAndJudiciaryEntries = extraEntries,
            ukOfficialEntries = ukOfficialEntries,
            pointInTimeDate = sweepsBundle.pointInTimeDateUsed,
            localHints = localHints
        )
        return executeResearchPrompt(
            fullPrompt = fullPrompt,
            compactPrompt = compactPrompt,
            query = query,
            config = config,
            byok = byok,
            fallbackFraming = localHints,
            sweepsBundle = sweepsBundle,
            firebaseAvailable = firebaseAvailable
        )
    }

    internal fun orderActiveFailoverCandidates(
        chain: List<com.example.model.FailoverRouteCandidate>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<com.example.model.FailoverRouteCandidate> {
        val ready = synchronized(routeCooldowns) {
            chain.filter { (routeCooldowns[it.id] ?: 0L) <= nowMillis }
        }
        return ready.ifEmpty { chain }
    }

    internal fun isOfflineOrDnsError(raw: String?): Boolean {
        val lower = raw.orEmpty().lowercase()
        return "unable to resolve host" in lower ||
            "no address associated" in lower ||
            "unknownhost" in lower ||
            "network is unreachable" in lower ||
            "software caused connection abort" in lower ||
            "failed to connect" in lower
    }

    private fun markRouteCooldown(routeId: String, message: String, nowMillis: Long = System.currentTimeMillis()) {
        if (isOfflineOrDnsError(message)) return
        val lower = message.lowercase()
        val durationMs = if (
            "401" in lower ||
            "invalid api key" in lower ||
            "402" in lower ||
            "subscription" in lower ||
            "insufficient credits" in lower
        ) {
            900_000L
        } else {
            60_000L
        }
        synchronized(routeCooldowns) {
            routeCooldowns[routeId] = nowMillis + durationMs
        }
    }

    private fun shortenFailoverReason(raw: String?): String {
        val cleaned = raw.orEmpty().replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return "request failed"
        return if (cleaned.length > 240) cleaned.take(240) + "…" else cleaned
    }

    internal fun formatActionableAiFailureMessage(
        failoverFailures: List<String>,
        zeroTokenHitCount: Int
    ): String {
        if (failoverFailures.isEmpty()) {
            val hitsTip = if (zeroTokenHitCount > 0) {
                " ($zeroTokenHitCount offline/official feed authorities retrieved below without using AI tokens.)"
            } else {
                ""
            }
            return "No AI API key configured. Tap Settings (⚙) to add a free Google AI Studio, OpenRouter Free, Groq, NVIDIA NIM, or Cloudflare Workers AI key, or connect local Ollama.$hitsTip"
        }
        val joined = failoverFailures.joinToString("\n• ")
        val allOfflineOrDns = failoverFailures.all { isOfflineOrDnsError(it) }
        val isCap = !allOfflineOrDns && failoverFailures.any { isSpendCapError(it) }
        val guidance = buildString {
            when {
                allOfflineOrDns -> {
                    append("\n\nYour phone or device could not resolve remote AI hostnames (system DNS & DoH fallback both failed). Check Wi-Fi/mobile data, VPN/ad-blocker, or Android Private DNS settings (or connect local Ollama in Settings ⚙).")
                }
                isCap -> {
                    append("\n\nRecovery options: Manage your Firebase project's spend cap at https://ai.studio/spend, or tap 'Add Free Key / Ollama (⚙)' to route through Google AI Studio BYOK, OpenRouter Free, Groq, NVIDIA NIM, Cloudflare Workers AI, or local Ollama.")
                }
                else -> {
                    append("\n\nTip: Configure an additional free backup key (OpenRouter Free, Groq, NVIDIA NIM, Cloudflare Workers AI, Google AI Studio) or local Ollama in Settings (⚙) for automatic failover.")
                }
            }
            if (zeroTokenHitCount > 0) {
                append(" Meanwhile, $zeroTokenHitCount live UK/EU feed & Local Corpus Vault match(es) retrieved at 0 AI tokens are displayed below.")
            }
        }
        val headline = if (allOfflineOrDns) {
            "AI providers unreachable (Offline or DNS Error):"
        } else {
            "All configured AI engines reached limits or failed:"
        }
        return "$headline\n• $joined$guidance"
    }

    internal fun shouldEnableGeminiSearchGrounding(
        settingEnabled: Boolean,
        skippedForLocalSavings: Boolean,
        tavilyHitsCount: Int
    ): Boolean = settingEnabled && !skippedForLocalSavings && tavilyHitsCount == 0

    private suspend fun executeResearchPrompt(
        fullPrompt: String,
        compactPrompt: String,
        query: String,
        config: WorkspaceConfig,
        byok: ByokSettings,
        fallbackFraming: IssueFraming,
        sweepsBundle: FederatedAtomSearchClient.FederatedSweepBundle,
        firebaseAvailable: Boolean
    ): LegalResearchResult {
        val failoverChain = byok.buildEfficiencyFailoverChain()
        var parsedJson: JSONObject? = null
        lateinit var inferenceResult: GroundedInferenceResult
        val failoverFailures = mutableListOf<String>()

        val suppressExternalSearchForLocalSavings = sweepsBundle.skippedExternalGroundingForLocalSavings
        val tavilyHitsCount = sweepsBundle.bailiiWebGroundingEntries.size
        val suppressGeminiSearchForTavily = !suppressExternalSearchForLocalSavings &&
            byok.enableGeminiSearchGrounding &&
            tavilyHitsCount > 0
        val effectiveGeminiSearchGrounding = shouldEnableGeminiSearchGrounding(
            settingEnabled = byok.enableGeminiSearchGrounding,
            skippedForLocalSavings = suppressExternalSearchForLocalSavings,
            tavilyHitsCount = tavilyHitsCount
        )
        val localSavingsNote = when {
            suppressExternalSearchForLocalSavings ->
                "Local Corpora Priority (${sweepsBundle.localCorpusEntries.size} local hits): Skipped Google Search Grounding & Tavily calls to save tokens and search quota."
            suppressGeminiSearchForTavily ->
                "Tavily-First Grounding ($tavilyHitsCount live BAILII/UK web hits): Skipped redundant Google Search Grounding to preserve your Gemini search quota."
            else -> null
        }

        if (failoverChain.isNotEmpty()) {
            val candidates = orderActiveFailoverCandidates(failoverChain)
            for (candidate in candidates) {
                try {
                    val attempt = if (candidate.isGemini) {
                        runByokWithRouting(
                            apiKey = candidate.apiKey,
                            deepAnalysisPro = config.deepAnalysisPro,
                            enableSearchGrounding = effectiveGeminiSearchGrounding,
                            hasTavilyGrounding = byok.hasFreeWebGrounding || tavilyHitsCount > 0,
                            localSavingsNote = localSavingsNote,
                            prompt = fullPrompt
                        )
                    } else {
                        val res = withTimeout(120_000L) {
                            openAiClient.generateStructuredJson(
                                baseUrl = candidate.baseUrl,
                                modelName = candidate.modelName,
                                apiKey = candidate.apiKey,
                                systemInstruction = LegalSystemInstructions.COMPACT_SYSTEM_INSTRUCTION.trim(),
                                prompt = compactPrompt
                            )
                        }
                        GroundedInferenceResult(
                            jsonText = res.jsonText,
                            webSearchQueries = emptyList(),
                            groundingSources = emptyList(),
                            modelUsed = res.modelUsed
                        )
                    }
                    val obj = runCatching {
                        JSONTokener(attempt.jsonText).nextValue() as? JSONObject
                    }.getOrNull() ?: throw IllegalStateException("${candidate.label} returned non-object JSON.")

                    parsedJson = obj
                    inferenceResult = if (failoverFailures.isNotEmpty()) {
                        val note = "Auto-failover switched seamlessly to ${candidate.label} after: ${failoverFailures.joinToString("; ")}."
                        val combinedNote = listOfNotNull(attempt.groundingFallbackNote, note).joinToString("\n\n")
                        attempt.copy(
                            modelUsed = "${attempt.modelUsed} (Auto-Failover)",
                            groundingFallbackNote = combinedNote
                        )
                    } else {
                        attempt
                    }
                    synchronized(routeCooldowns) {
                        routeCooldowns.remove(candidate.id)
                    }
                    break
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    val reason = "timed out"
                    Log.w(TAG, "Route ${candidate.label} timed out; trying next provider", e)
                    markRouteCooldown(candidate.id, reason)
                    failoverFailures += "${candidate.label}: $reason"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = shortenFailoverReason(e.message)
                    Log.w(TAG, "Route ${candidate.label} failed ($reason); trying next provider", e)
                    markRouteCooldown(candidate.id, reason)
                    failoverFailures += "${candidate.label}: $reason"
                }
            }
        }

        if (parsedJson == null) {
            if (firebaseAvailable && (failoverChain.isEmpty() || byok.autoFailoverEnabled)) {
                try {
                    val fbAttempt = runFirebaseWithRouting(
                        deepAnalysisPro = config.deepAnalysisPro,
                        enableSearchGrounding = effectiveGeminiSearchGrounding,
                        hasTavilyGrounding = byok.hasFreeWebGrounding || tavilyHitsCount > 0,
                        localSavingsNote = localSavingsNote,
                        prompt = fullPrompt
                    )
                    val obj = runCatching {
                        JSONTokener(fbAttempt.jsonText).nextValue() as? JSONObject
                    }.getOrNull() ?: throw IllegalStateException("Built-in Gemini returned an invalid JSON payload.")
                    parsedJson = obj
                    inferenceResult = if (failoverFailures.isNotEmpty()) {
                        val failoverNote = "Auto-failover fell back to Built-in Firebase Gemini after: ${failoverFailures.joinToString("; ")}."
                        val combinedNote = listOfNotNull(fbAttempt.groundingFallbackNote, failoverNote).joinToString("\n\n")
                        fbAttempt.copy(
                            modelUsed = "${fbAttempt.modelUsed} (Auto-Failover)",
                            groundingFallbackNote = combinedNote
                        )
                    } else {
                        fbAttempt
                    }
                } catch (fbErr: CancellationException) {
                    if (fbErr is TimeoutCancellationException) {
                        failoverFailures += "Built-in Gemini: timed out"
                    } else {
                        throw fbErr
                    }
                } catch (fbErr: Exception) {
                    failoverFailures += "Built-in Gemini: ${shortenFailoverReason(fbErr.message)}"
                }
            }
        }

        val json = parsedJson ?: throw IllegalStateException(
            formatActionableAiFailureMessage(
                failoverFailures = failoverFailures,
                zeroTokenHitCount = collectZeroTokenFeedEntries(sweepsBundle).size
            )
        )
        val framingObj = json.optJSONObject("framing")
        val framing = if (framingObj != null) {
            IssueFraming(
                chronologicalMaterialFacts = framingObj.optStringList("chronologicalMaterialFacts"),
                legalDoctrinesAndIssues = framingObj.optStringList("legalDoctrinesAndIssues"),
                causesOfActionAndProtections = framingObj.optStringList("causesOfActionAndProtections"),
                limitationAlerts = framingObj.optStringList("limitationAlerts"),
                statutorySearchQueries = framingObj.optStringList("statutorySearchQueries").take(2),
                commonLawSearchQueries = framingObj.optStringList("commonLawSearchQueries").take(2),
                statuteTitleKeywords = framingObj.optStringList("statuteTitleKeywords").take(3)
            )
        } else {
            fallbackFraming
        }
        val analysisSections = parseAnalysisSections(json.optJSONArray("analysisSections"))

        val rawCases = if (config.sourceToggles.bailiiAndTna) {
            parseCases(json.optJSONArray("cases"))
        } else {
            emptyList()
        }
        val deduplicatedSortedCases = deduplicateAndRankCases(rawCases)

        val statutes = if (config.sourceToggles.legislationGovUk) {
            parseStatutes(json.optJSONArray("statutes"))
                .distinctBy { it.oscolaCitation.lowercase() }
        } else {
            emptyList()
        }

        val commentary = if (config.sourceToggles.openAccessCommentary) {
            parseCommentary(json.optJSONArray("commentary"))
                .distinctBy { it.url.ifBlank { it.oscolaCitation }.lowercase() }
        } else {
            emptyList()
        }

        val footnotes = json.optStringList("oscolaFootnotes").map { note ->
            val trimmed = note.trim()
            if (trimmed.isEmpty() || trimmed.endsWith(".")) trimmed else "$trimmed."
        }

        val tableOfCases = json.optStringList("tableOfCases")
            .map { it.trim().removeSuffix(".") }
            .distinct()
            .sortedBy { it.replace("*", "").lowercase() }

        val tableOfLegislation = json.optStringList("tableOfLegislation")
            .map { it.trim().removeSuffix(".") }
            .distinct()
            .sortedBy { it.lowercase() }

        // Merge Feed URLs + Grounding Sources for full transparency
        val feedGroundingSources = sweepsBundle.allEntries()
            .filter { it.url.startsWith("http", ignoreCase = true) }
            .map { GroundingSource(title = "${it.sweepSource}: ${it.title}", url = it.url) }
        val mergedSources = (inferenceResult.groundingSources + feedGroundingSources)
            .distinctBy { it.url }
        val mergedQueries = (inferenceResult.webSearchQueries + sweepsBundle.tavilyQueriesExecuted)
            .distinct()

        val localSavingsBanner = when {
            sweepsBundle.localCorpusEntries.isNotEmpty() && sweepsBundle.localDedupSkippedCount > 0 ->
                "Local Corpus Priority: Grounded ${sweepsBundle.localCorpusEntries.size} matching case(s) locally first and skipped re-fetching/re-sending ${sweepsBundle.localDedupSkippedCount} duplicate live hit(s) while searching all other relevant authorities."
            sweepsBundle.localCorpusEntries.isNotEmpty() ->
                "Local Corpus Priority: Included ${sweepsBundle.localCorpusEntries.size} local corpus match(es) alongside live TNA, GOV.UK & Tavily searches, ranked by stare decisis authority."
            else -> null
        }
        val baseNotes = json.optCleanString("proceduralAndLimitationNotes", "")
        val combinedNotes = listOfNotNull(
            baseNotes.takeIf { it.isNotBlank() },
            inferenceResult.groundingFallbackNote,
            localSavingsBanner?.takeIf { inferenceResult.groundingFallbackNote == null || !inferenceResult.groundingFallbackNote.contains("Local Corpora Priority") }
        ).joinToString("\n\n")

        val defaultFramework = if (config.activeSkillName.isNotBlank() || config.playbook != com.example.model.LegalPlaybook.GENERAL_RESEARCH) {
            "${config.researchMode.shortLabel} · ${config.activeLensLabel}"
        } else {
            config.researchMode.shortLabel
        }

        return LegalResearchResult(
            query = query.trim(),
            config = config,
            framing = framing,
            executiveSummary = json.optCleanString("executiveSummary", ""),
            analysisFrameworkLabel = json.optCleanString(
                "analysisFrameworkLabel",
                defaultFramework
            ).ifBlank { defaultFramework },
            analysisSections = analysisSections,
            proceduralAndLimitationNotes = combinedNotes,
            cases = deduplicatedSortedCases,
            statutes = statutes,
            commentary = commentary,
            oscolaFootnotes = footnotes,
            tableOfCases = tableOfCases,
            tableOfLegislation = tableOfLegislation,
            webSearchQueriesExecuted = mergedQueries,
            groundingSources = mergedSources,
            modelUsed = inferenceResult.modelUsed,
            tnaFeedHitsCount = sweepsBundle.tnaEntries.size,
            legislationFeedHitsCount = sweepsBundle.legislationEntries.size,
            localCorpusHitsCount = sweepsBundle.localCorpusEntries.size,
            servedFromCache = false,
            cachedAtMillis = null
        )
    }

    private suspend fun runFirebaseWithRouting(
        deepAnalysisPro: Boolean,
        enableSearchGrounding: Boolean = true,
        hasTavilyGrounding: Boolean = false,
        localSavingsNote: String? = null,
        prompt: String
    ): GroundedInferenceResult {
        val flashModel = if (enableSearchGrounding) fbResearchFlash else fbResearchFlashNoSearch
        val proModel = if (enableSearchGrounding) fbResearchPro else fbResearchProNoSearch
        val flashSuffix = if (enableSearchGrounding) "" else " (1-Call)"

        suspend fun invokeFlashNoSearchFallback(reason: String): GroundedInferenceResult {
            val note = if (hasTavilyGrounding) {
                "Note: Built-in Web Search Grounding was skipped ($reason). Authorities were grounded using your Free Tavily BAILII search + live UK/EU feeds & Local Corpora."
            } else {
                "Note: Built-in Web Search Grounding was skipped ($reason). Authorities were synthesised using live TNA, GOV.UK Tribunals, Judiciary.uk, legislation.gov.uk & Local Corpora."
            }
            return withTimeout(FALLBACK_TIMEOUT_MS) {
                collectFirebaseStream(
                    model = fbResearchFlashNoSearch,
                    modelLabel = "Firebase · $FIREBASE_FLASH_MODEL (1-Call)",
                    prompt = prompt
                ).copy(groundingFallbackNote = listOfNotNull(localSavingsNote, note).joinToString("\n\n"))
            }
        }

        if (!deepAnalysisPro) {
            return try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectFirebaseStream(
                        model = flashModel,
                        modelLabel = "Firebase · $FIREBASE_FLASH_MODEL$flashSuffix",
                        prompt = prompt
                    ).let { res ->
                        if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (enableSearchGrounding) {
                    Log.w(TAG, "Grounded Flash-Lite timed out; retrying search-free Flash-Lite", e)
                    invokeFlashNoSearchFallback("Web Search Grounding timed out")
                } else {
                    Log.w(TAG, "Flash-Lite timed out; failing over to $FIREBASE_PRO_MODEL", e)
                    withTimeout(FALLBACK_TIMEOUT_MS) {
                        collectFirebaseStream(
                            model = proModel,
                            modelLabel = "Firebase · $FIREBASE_PRO_MODEL$flashSuffix",
                            prompt = prompt
                        ).let { res ->
                            if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isSpendCapError(e.message)) {
                    throw e
                }
                if (enableSearchGrounding && isGroundingError(e.message)) {
                    Log.w(TAG, "Grounded Flash-Lite failed on search tool; retrying search-free Flash-Lite", e)
                    return invokeFlashNoSearchFallback(formatGroundingSkipReason(null, e.message))
                }
                if (!isTransientFirebaseFailure(e)) throw e
                Log.w(TAG, "Flash-Lite hit transient error; failing over to $FIREBASE_PRO_MODEL", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectFirebaseStream(
                        model = proModel,
                        modelLabel = "Firebase · $FIREBASE_PRO_MODEL$flashSuffix",
                        prompt = prompt
                    ).let { res ->
                        if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                    }
                }
            }
        }

        return try {
            withTimeout(PRO_PRIMARY_TIMEOUT_MS) {
                collectFirebaseStream(
                    model = proModel,
                    modelLabel = "Firebase · $FIREBASE_PRO_MODEL (Deep$flashSuffix)",
                    prompt = prompt
                ).let { res ->
                    if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Deep model timed out; failing over to $FIREBASE_FLASH_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                collectFirebaseStream(
                    model = flashModel,
                    modelLabel = "Firebase · $FIREBASE_FLASH_MODEL$flashSuffix",
                    prompt = prompt
                ).let { res ->
                    if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSpendCapError(e.message)) {
                throw e
            }
            if (!isTransientFirebaseFailure(e)) throw e
            Log.w(TAG, "Deep model hit transient error; failing over to $FIREBASE_FLASH_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                collectFirebaseStream(
                    model = flashModel,
                    modelLabel = "Firebase · $FIREBASE_FLASH_MODEL$flashSuffix",
                    prompt = prompt
                ).let { res ->
                    if (localSavingsNote != null) res.copy(groundingFallbackNote = localSavingsNote) else res
                }
            }
        }
    }

    internal fun formatGroundingSkipReason(httpCode: Int?, rawMessage: String?): String {
        val msg = rawMessage.orEmpty().lowercase()
        return when {
            httpCode == 429 || "quota" in msg || "rate-limit" in msg || "rate limit" in msg || "billing" in msg ->
                "Google AI Studio limits Web Search Grounding separately from text tokens on free tiers"
            httpCode == 400 || httpCode == 403 || "permission" in msg || "tool" in msg || "not supported" in msg ->
                "Web Search Grounding is restricted for this API key"
            "timed out" in msg ->
                "Web Search Grounding timed out"
            else ->
                "Web Search Grounding was unavailable (HTTP ${httpCode ?: "?"})"
        }
    }

    private suspend fun runByokWithRouting(
        apiKey: String,
        deepAnalysisPro: Boolean,
        enableSearchGrounding: Boolean = true,
        hasTavilyGrounding: Boolean = false,
        localSavingsNote: String? = null,
        prompt: String
    ): GroundedInferenceResult {
        val keyFingerprint = apiKey.trim().takeLast(8)
        val usePro = deepAnalysisPro && !proBlockedKeys.contains(keyFingerprint)
        val primaryModel = if (usePro) BYOK_PRO_MODEL else BYOK_FLASH_MODEL
        val fallbackModel = BYOK_FLASH_MODEL
        val allowSearch = enableSearchGrounding && !groundingBlockedKeys.contains(keyFingerprint)

        suspend fun invokeByok(
            modelName: String,
            enableSearch: Boolean,
            fallbackNote: String? = localSavingsNote
        ): GroundedInferenceResult {
            val res = byokClient.generateStructuredJson(
                apiKey = apiKey,
                modelName = modelName,
                systemInstruction = LegalSystemInstructions.CORE_SYSTEM_INSTRUCTION.trim(),
                prompt = prompt,
                responseSchemaJson = LegalSystemInstructions.researchPackJsonSchema,
                maxOutputTokens = 8192,
                enableGoogleSearch = enableSearch
            )
            return GroundedInferenceResult(
                jsonText = res.jsonText,
                webSearchQueries = res.webSearchQueries,
                groundingSources = res.groundingSources,
                modelUsed = if (enableSearch) res.modelUsed else "${res.modelUsed} (1-Call)",
                groundingFallbackNote = fallbackNote
            )
        }

        suspend fun invokeFlashWithoutSearch(reasonMsg: String?): GroundedInferenceResult {
            groundingBlockedKeys.add(keyFingerprint)
            val note = reasonMsg?.let {
                if (hasTavilyGrounding) {
                    "Note: Live Google Search Grounding was skipped ($it). Authorities were grounded using your Free Tavily BAILII & UK legal web search (no-card free tier) + live TNA & legislation.gov.uk feeds."
                } else {
                    "Note: Live Google Search Grounding was skipped ($it). Authorities were synthesised using your available Gemini tokens + live TNA & legislation.gov.uk feeds; verify older pre-2001 citations independently."
                }
            } ?: localSavingsNote
            return withTimeout(FALLBACK_TIMEOUT_MS) {
                invokeByok(
                    modelName = fallbackModel,
                    enableSearch = false,
                    fallbackNote = note
                )
            }
        }

        suspend fun invokeFlashWithSearchFallback(): GroundedInferenceResult {
            if (!enableSearchGrounding) {
                return withTimeout(FALLBACK_TIMEOUT_MS) {
                    invokeByok(modelName = fallbackModel, enableSearch = false, fallbackNote = localSavingsNote)
                }
            }
            if (!allowSearch) {
                return invokeFlashWithoutSearch("Google AI Studio limits Web Search Grounding separately from text tokens on free tiers")
            }
            return try {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    invokeByok(modelName = fallbackModel, enableSearch = true)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "BYOK Search Grounding timed out; retrying 1-call without grounding", e)
                invokeFlashWithoutSearch(formatGroundingSkipReason(null, "timed out"))
            } catch (e: ByokApiException) {
                if (e.httpCode in setOf(400, 403, 429)) {
                    Log.w(TAG, "BYOK Google Search grounding unavailable (${e.httpCode}); switching to 1-call mode", e)
                    invokeFlashWithoutSearch(formatGroundingSkipReason(e.httpCode, e.message))
                } else {
                    throw e
                }
            }
        }

        if (!usePro) {
            return invokeFlashWithSearchFallback()
        }

        return try {
            withTimeout(PRO_PRIMARY_TIMEOUT_MS) {
                invokeByok(modelName = primaryModel, enableSearch = allowSearch)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "BYOK Deep Analysis Pro timed out after ${PRO_PRIMARY_TIMEOUT_MS}ms; falling back to Flash", e)
            invokeFlashWithSearchFallback()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ByokApiException) {
            if (e.httpCode in setOf(400, 403, 404, 429, 503, 504)) {
                proBlockedKeys.add(keyFingerprint)
                invokeFlashWithSearchFallback()
            } else {
                throw e
            }
        }
    }

    private fun extractDecisionYearInt(caseAuthority: CaseAuthority): Int {
        val yearRegex = Regex("\\b(1\\d{3}|20\\d{2})\\b")
        return yearRegex.find(caseAuthority.decisionYear)?.groupValues?.get(1)?.toIntOrNull()
            ?: yearRegex.find(caseAuthority.oscolaCitation)?.groupValues?.get(1)?.toIntOrNull()
            ?: 0
    }

    private fun isTnaCaseUrl(url: String): Boolean =
        url.contains("caselaw.nationalarchives.gov.uk", ignoreCase = true)

    /**
     * Merges and deduplicates cases by neutral citation or normalized case name,
     * keeping the highest-ranked / TNA-hosted entry and enforcing strict Tier 1 -> Tier 5
     * and newest-first sorting within each tier.
     */
    internal fun deduplicateAndRankCases(rawCases: List<CaseAuthority>): List<CaseAuthority> {
        val deduped = linkedMapOf<String, CaseAuthority>()
        for (c in rawCases) {
            val neutralMatch = NEUTRAL_CITATION_REGEX.find(c.oscolaCitation.uppercase())?.value
                ?.replace(Regex("\\s+"), " ")
            val normalizedName = c.caseName
                .replace("*", "")
                .lowercase()
                .replace(Regex("[^a-z0-9]"), "")
            val key = neutralMatch ?: normalizedName.ifBlank { c.oscolaCitation.lowercase() }

            val existing = deduped[key]
            if (existing == null) {
                deduped[key] = c
            } else {
                // Keep whichever has better tier (lower number), verified URL, or TNA URL over BAILII on same tier
                val sameTier = c.tier == existing.tier
                val keepNew = c.tier < existing.tier ||
                    (sameTier && existing.url.isBlank() && c.url.isNotBlank()) ||
                    (sameTier && !isTnaCaseUrl(existing.url) && isTnaCaseUrl(c.url))
                if (keepNew) {
                    deduped[key] = c
                }
            }
        }
        return deduped.values.sortedWith(
            compareBy<CaseAuthority> { it.tier }
                .thenByDescending { extractDecisionYearInt(it) }
                .thenByDescending { isTnaCaseUrl(it.url) }
        )
    }

    private fun parseAnalysisSections(array: JSONArray?): List<AnalysisSection> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val heading = obj.optCleanString("heading").trim()
            val body = obj.optCleanString("body").trim()
            if (heading.isBlank() && body.isBlank()) null
            else AnalysisSection(heading = heading, body = body)
        }
    }

    private fun parseCases(array: JSONArray?): List<CaseAuthority> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val oscola = obj.optCleanString("oscolaCitation").trim().removeSuffix(".")
            val name = obj.optCleanString("caseName").trim().ifBlank { oscola }
            if (name.isBlank() && oscola.isBlank()) return@mapNotNull null
            val tier = obj.optInt("tier", 5).coerceIn(1, 5)
            val rawTierLabel = obj.optCleanString("tierLabel").trim()
            val resolvedTierLabel = when {
                tier == 5 && !rawTierLabel.contains("PERSUASIVE", ignoreCase = true) ->
                    if (rawTierLabel.isBlank()) "Tier 5 — PERSUASIVE ONLY" else "$rawTierLabel (PERSUASIVE ONLY)"
                rawTierLabel.isNotBlank() -> rawTierLabel
                else -> "Tier $tier"
            }
            CaseAuthority(
                caseName = name,
                oscolaCitation = oscola,
                url = obj.optCleanString("url").trim(),
                tier = tier,
                tierLabel = resolvedTierLabel,
                courtName = obj.optCleanString("courtName").trim(),
                decisionYear = obj.optCleanString("decisionYear").trim(),
                authorityStatus = AuthorityCurrencyStatus.fromWire(
                    obj.optCleanString("authorityStatus", "CAUTION_VERIFY").ifBlank { "CAUTION_VERIFY" }
                ),
                currencyExplanation = obj.optCleanString("currencyExplanation").trim(),
                subsequentTreatment = obj.optCleanString("subsequentTreatment").trim(),
                materialFacts = obj.optCleanString("materialFacts").trim(),
                ratioDecidendi = obj.optCleanString("ratioDecidendi").trim(),
                notableObiter = obj.optCleanString("notableObiter").trim()
            )
        }
    }

    private fun parseStatutes(array: JSONArray?): List<StatuteAuthority> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optCleanString("title").trim().removeSuffix(".")
            val oscola = obj.optCleanString("oscolaCitation").trim().removeSuffix(".")
            if (title.isBlank() && oscola.isBlank()) return@mapNotNull null
            StatuteAuthority(
                title = title.ifBlank { oscola },
                oscolaCitation = oscola.ifBlank { title },
                legislationType = obj.optCleanString("legislationType", "UK Legislation")
                    .trim()
                    .ifBlank { "UK Legislation" },
                inForceStatus = obj.optCleanString("inForceStatus", "Verify current status on legislation.gov.uk")
                    .trim()
                    .ifBlank { "Verify current status on legislation.gov.uk" },
                relevantProvisions = obj.optCleanString("relevantProvisions").trim(),
                url = obj.optCleanString("url").trim()
            )
        }
    }

    private fun parseCommentary(array: JSONArray?): List<CommentarySource> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optCleanString("title").trim()
            val oscola = obj.optCleanString("oscolaCitation").trim().removeSuffix(".")
            if (title.isBlank() && oscola.isBlank()) return@mapNotNull null
            CommentarySource(
                title = title.ifBlank { oscola },
                oscolaCitation = oscola.ifBlank { title },
                sourceType = obj.optCleanString("sourceType", "Legal Commentary")
                    .trim()
                    .ifBlank { "Legal Commentary" },
                keyTakeaways = obj.optCleanString("keyTakeaways").trim(),
                url = obj.optCleanString("url").trim()
            )
        }
    }

    private fun JSONObject.optStringList(key: String): List<String> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            if (arr.isNull(idx)) null else arr.optString(idx, "").trim().takeIf { it.isNotBlank() }
        }
    }

    fun buildResearchPackMarkdown(result: LegalResearchResult): String = buildString {
        appendLine("# English & Welsh Legal Research Pack")
        appendLine()
        appendLine("> **Disclaimer:** AI-assisted legal research tool. Always verify citations, subsequent judicial treatment, and statutory currency against official law reports before relying on them in court or formal academic submissions.")
        appendLine()
        appendLine("- **Research Mode:** ${result.config.researchMode.displayName}")
        appendLine("- **Jurisdiction Scope:** ${result.config.jurisdictionScope.displayName}")
        appendLine("- **Model Routing:** ${result.modelUsed}")
        appendLine("- **Query:** ${result.query}")
        appendLine()
        appendLine("## Issues Spotted in Your Scenario")
        if (result.framing.chronologicalMaterialFacts.isNotEmpty()) {
            appendLine("### Chronological Material Facts")
            result.framing.chronologicalMaterialFacts.forEachIndexed { i, f -> appendLine("${i + 1}. $f") }
        }
        if (result.framing.legalDoctrinesAndIssues.isNotEmpty()) {
            appendLine("- **Doctrines & Issues Triggered:** ${result.framing.legalDoctrinesAndIssues.joinToString("; ")}")
        }
        if (result.framing.causesOfActionAndProtections.isNotEmpty()) {
            appendLine("- **Causes of Action & Statutory Protections:** ${result.framing.causesOfActionAndProtections.joinToString("; ")}")
        }
        if (result.framing.limitationAlerts.isNotEmpty()) {
            appendLine("- **Limitation Act 1980 / CPR Alerts:** ${result.framing.limitationAlerts.joinToString("; ")}")
        }
        appendLine()
        appendLine("## 1. Structured Legal Analysis (${result.analysisFrameworkLabel})")
        if (result.executiveSummary.isNotBlank()) {
            appendLine()
            appendLine(result.executiveSummary)
        }
        result.analysisSections.forEach { section ->
            appendLine()
            appendLine("### ${section.heading}")
            appendLine(section.body)
        }
        if (result.proceduralAndLimitationNotes.isNotBlank()) {
            appendLine()
            appendLine("### Procedural & Limitation Notes")
            appendLine(result.proceduralAndLimitationNotes)
        }
        appendLine()
        appendLine("## 2. Hierarchical Authorities (Stare Decisis)")
        if (result.cases.isEmpty()) {
            appendLine("_No case law retrieved or BAILII & TNA toggle disabled._")
        } else {
            result.cases.forEach { c ->
                appendLine()
                appendLine("### ${c.oscolaCitation}")
                appendLine("- **Court Tier:** ${c.tierLabel}")
                appendLine("- **Currency & Authority:** [${c.authorityStatus.badgeText}] — ${c.currencyExplanation}")
                if (c.subsequentTreatment.isNotBlank()) {
                    appendLine("- **Subsequent Treatment:** ${c.subsequentTreatment}")
                }
                if (c.url.isNotBlank()) {
                    appendLine("- **Link:** ${c.url}")
                }
                appendLine("- **Material Facts:** ${c.materialFacts}")
                appendLine("- **Ratio Decidendi:** ${c.ratioDecidendi}")
                appendLine("- **Notable Obiter Dicta:** ${c.notableObiter}")
            }
        }
        appendLine()
        appendLine("## 3. Applicable Legislation")
        if (result.statutes.isEmpty()) {
            appendLine("_No statutes retrieved or Legislation.gov.uk toggle disabled._")
        } else {
            result.statutes.forEach { s ->
                appendLine()
                appendLine("- **${s.oscolaCitation}** (${s.legislationType})")
                appendLine("  - Status: ${s.inForceStatus}")
                appendLine("  - Summary: ${s.relevantProvisions}")
                if (s.url.isNotBlank()) {
                    appendLine("  - Link: ${s.url}")
                }
            }
        }
        appendLine()
        appendLine("## 4. Commentary & Law Reform")
        if (result.commentary.isEmpty()) {
            appendLine("_No open-access commentary retrieved or toggle disabled._")
        } else {
            result.commentary.forEach { item ->
                appendLine()
                appendLine("- **${item.oscolaCitation}** (${item.sourceType})")
                appendLine("  - Takeaways: ${item.keyTakeaways}")
                if (item.url.isNotBlank()) {
                    appendLine("  - Link: ${item.url}")
                }
            }
        }
        appendLine()
        appendLine("## 5. OSCOLA Footnotes & Tables")
        appendLine()
        appendLine("### Numbered OSCOLA Footnotes")
        result.oscolaFootnotes.forEachIndexed { idx, fn ->
            appendLine("${idx + 1}. $fn")
        }
        appendLine()
        appendLine("### Table of Cases")
        result.tableOfCases.forEach { c -> appendLine("- $c") }
        appendLine()
        appendLine("### Table of Legislation")
        result.tableOfLegislation.forEach { l -> appendLine("- $l") }

        if (result.groundingSources.isNotEmpty()) {
            appendLine()
            appendLine("## Verified Federated & Grounding Sources")
            result.groundingSources.forEach { src ->
                appendLine("- [${src.title}](${src.url})")
            }
        }
    }

    fun buildOscolaTablesClipboardText(result: LegalResearchResult): String = buildString {
        appendLine("NUMBERED OSCOLA FOOTNOTES")
        result.oscolaFootnotes.forEachIndexed { idx, fn ->
            appendLine("${idx + 1}. $fn")
        }
        appendLine()
        appendLine("TABLE OF CASES")
        result.tableOfCases.forEach { appendLine(it) }
        appendLine()
        appendLine("TABLE OF LEGISLATION")
        result.tableOfLegislation.forEach { appendLine(it) }
    }.trim()
}
