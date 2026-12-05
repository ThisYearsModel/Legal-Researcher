package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.LegalResearchRepository
import com.example.ai.isFirebaseConfigured
import com.example.data.LegalResearchDatabase
import com.example.data.LocalCaseLawRepository
import com.example.data.ResearchCacheRepository
import com.example.data.WorkspacePreferencesRepository
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
import com.example.model.CitatorVerificationResult
import com.example.model.FederatedFeedEntry
import com.example.model.ImportedLegalSkill
import com.example.model.JurisdictionScope
import com.example.model.LegalPlaybook
import com.example.model.LegalResearchResult
import com.example.model.LocalCorpusStats
import com.example.model.PipelineStage
import com.example.model.RecentSearchSummary
import com.example.model.ResearchMode
import com.example.model.ResearchUiState
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "LegalResearchVM"

data class SampleLegalScenario(
    val title: String,
    val prompt: String
)

sealed interface CitatorUiState {
    data object Loading : CitatorUiState
    data class Loaded(val result: CitatorVerificationResult) : CitatorUiState
    data class Error(val message: String) : CitatorUiState
}

sealed interface PointInTimeLookupState {
    data object Loading : PointInTimeLookupState
    data class Loaded(val url: String, val excerpt: String, val date: String) : PointInTimeLookupState
    data class Error(val message: String) : PointInTimeLookupState
}

class LegalResearchViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = WorkspacePreferencesRepository(application.applicationContext)
    private val cacheRepo = ResearchCacheRepository(
        LegalResearchDatabase.getInstance(application.applicationContext).researchCacheDao()
    )
    private val localCorpusRepo = LocalCaseLawRepository.getInstance(application.applicationContext)
    private val researchRepo = LegalResearchRepository()
    val isFirebaseAvailable: Boolean = isFirebaseConfigured(application.applicationContext)

    val localCorpusStats: StateFlow<LocalCorpusStats> = localCorpusRepo.stats

    val workspaceConfig: StateFlow<WorkspaceConfig> = prefsRepo.workspaceConfig.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = WorkspaceConfig()
    )

    val byokSettings: StateFlow<ByokSettings> = prefsRepo.byokSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ByokSettings()
    )

    val recentSearches: StateFlow<List<RecentSearchSummary>> = cacheRepo.recentSearches.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val importedSkills: StateFlow<List<ImportedLegalSkill>> = prefsRepo.importedSkills.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    private val _queryText = MutableStateFlow("")
    val queryText: StateFlow<String> = _queryText.asStateFlow()

    private val _uiState = MutableStateFlow<ResearchUiState>(ResearchUiState.Idle)
    val uiState: StateFlow<ResearchUiState> = _uiState.asStateFlow()

    private val _selectedTabIndex = MutableStateFlow(0)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

    private val _localCorpusSearchResults = MutableStateFlow<List<FederatedFeedEntry>>(emptyList())
    val localCorpusSearchResults: StateFlow<List<FederatedFeedEntry>> = _localCorpusSearchResults.asStateFlow()

    private val _corpusBusy = MutableStateFlow(false)
    val corpusBusy: StateFlow<Boolean> = _corpusBusy.asStateFlow()

    private val _corpusStatusMessage = MutableStateFlow<String?>(null)
    val corpusStatusMessage: StateFlow<String?> = _corpusStatusMessage.asStateFlow()

    private val _citatorStates = MutableStateFlow<Map<String, CitatorUiState>>(emptyMap())
    val citatorStates: StateFlow<Map<String, CitatorUiState>> = _citatorStates.asStateFlow()

    private val _quickCitatorState = MutableStateFlow<CitatorUiState?>(null)
    val quickCitatorState: StateFlow<CitatorUiState?> = _quickCitatorState.asStateFlow()

    private val _pointInTimeStates = MutableStateFlow<Map<String, PointInTimeLookupState>>(emptyMap())
    val pointInTimeStates: StateFlow<Map<String, PointInTimeLookupState>> = _pointInTimeStates.asStateFlow()

    private var activeResearchJob: Job? = null

    val sampleScenarios: List<SampleLegalScenario> = listOf(
        SampleLegalScenario(
            title = "Offer, Silence & Unsolicited Goods",
            prompt = "A collector wrote to a local shop offering £500 for a vintage watch and added 'If I hear nothing by Friday, I will assume the watch is mine.' The shop never replied and sold it elsewhere. Separately, a publisher posted an unsolicited £80 legal textbook to the collector with an invoice demanding payment unless returned within 14 days. What are the collector's rights and liabilities?"
        ),
        SampleLegalScenario(
            title = "Surveyor Negligence & Limitation",
            prompt = "A structural surveyor negligently failed to spot dry rot in a residential property purchased by a buyer in England who relied on the valuation report. Seven years later the buyer discovers severe floor collapse. Can the buyer recover repair costs in tort, and is the claim statute-barred?"
        ),
        SampleLegalScenario(
            title = "Welsh Housing Possession (Senedd)",
            prompt = "A private landlord in Cardiff serves a notice to terminate a standard occupation contract without providing a written statement of contract. What are the statutory consequences under the Renting Homes (Wales) Act 2016?"
        ),
        SampleLegalScenario(
            title = "SaaS Contract Liability & Indemnity",
            prompt = "Review this B2B SaaS clause under English law: 'Supplier's total aggregate liability is capped at £100 including for death or personal injury, whereas Customer grants Supplier an uncapped indemnity for all third-party claims and the 3-year term auto-renews unless terminated 180 days prior.' Give a SIGN/NEGOTIATE/WALK triage verdict and redline alternatives."
        ),
        SampleLegalScenario(
            title = "IR35 Contractor Status",
            prompt = "A software engineer operates via a personal service company for a UK bank for 18 months: the bank sets daily hours and agile sprints, prohibits delegation without bank veto, and pays a flat day rate with no financial risk of rectifying defective code. Assess off-payroll IR35 status under English law."
        )
    )

    fun onQueryChange(newText: String) {
        _queryText.value = newText
    }

    fun selectSampleScenario(scenario: SampleLegalScenario) {
        _queryText.value = scenario.prompt
    }

    fun selectTab(index: Int) {
        _selectedTabIndex.value = index.coerceIn(0, 4)
    }

    fun setResearchMode(mode: ResearchMode) {
        viewModelScope.launch { prefsRepo.setResearchMode(mode) }
    }

    fun setJurisdictionScope(scope: JurisdictionScope) {
        viewModelScope.launch { prefsRepo.setJurisdictionScope(scope) }
    }

    fun setBailiiAndTna(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBailiiAndTna(enabled) }
    }

    fun setLegislationGovUk(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLegislationGovUk(enabled) }
    }

    fun setOpenAccessCommentary(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOpenAccessCommentary(enabled) }
    }

    fun setUkOfficialDatabases(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setUkOfficialDatabases(enabled) }
    }

    fun setPointInTimeDate(date: String) {
        viewModelScope.launch { prefsRepo.setPointInTimeDate(date) }
    }

    fun setDeepAnalysisPro(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDeepAnalysisPro(enabled) }
    }

    fun setTwoStepIssueSpotter(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setTwoStepIssueSpotter(enabled) }
    }

    fun citatorKeyFor(caseItem: CaseAuthority): String =
        "${caseItem.caseName}|${caseItem.oscolaCitation}"

    fun verifyCaseGoodLaw(caseItem: CaseAuthority) {
        val key = citatorKeyFor(caseItem)
        _citatorStates.value = _citatorStates.value + (key to CitatorUiState.Loading)
        viewModelScope.launch(Dispatchers.IO) {
            val byok = runCatching { prefsRepo.byokSettings.first() }.getOrDefault(byokSettings.value)
            runCatching {
                researchRepo.verifyCaseCitationTreatment(
                    caseName = caseItem.caseName,
                    oscolaCitation = caseItem.oscolaCitation,
                    corsProxyUrl = byok.corsProxyUrl,
                    localCorpusRepo = localCorpusRepo
                )
            }.onSuccess { result ->
                _citatorStates.value = _citatorStates.value + (key to CitatorUiState.Loaded(result))
            }.onFailure { err ->
                _citatorStates.value = _citatorStates.value + (
                    key to CitatorUiState.Error(err.message ?: "Unable to query reverse citations right now.")
                )
            }
        }
    }

    fun clearQuickCitator() {
        _quickCitatorState.value = null
    }

    fun verifyQuickCitation(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) {
            _quickCitatorState.value = CitatorUiState.Error("Enter a case name or neutral citation (e.g. [2015] UKSC 11).")
            return
        }
        _quickCitatorState.value = CitatorUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            val byok = runCatching { prefsRepo.byokSettings.first() }.getOrDefault(byokSettings.value)
            runCatching {
                researchRepo.verifyCaseCitationTreatment(
                    caseName = cleaned,
                    oscolaCitation = cleaned,
                    corsProxyUrl = byok.corsProxyUrl,
                    localCorpusRepo = localCorpusRepo
                )
            }.onSuccess { result ->
                _quickCitatorState.value = CitatorUiState.Loaded(result)
            }.onFailure { err ->
                _quickCitatorState.value = CitatorUiState.Error(
                    err.message ?: "Unable to query reverse citations right now."
                )
            }
        }
    }

    fun lookupStatuteAtDate(statuteUrl: String, date: String) {
        val cleanDate = date.trim()
        val key = "$statuteUrl|$cleanDate"
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(cleanDate)) {
            _pointInTimeStates.value = _pointInTimeStates.value + (
                key to PointInTimeLookupState.Error("Enter date in YYYY-MM-DD format (e.g. 2020-01-31).")
            )
            return
        }
        _pointInTimeStates.value = _pointInTimeStates.value + (key to PointInTimeLookupState.Loading)
        viewModelScope.launch(Dispatchers.IO) {
            val byok = runCatching { prefsRepo.byokSettings.first() }.getOrDefault(byokSettings.value)
            runCatching {
                researchRepo.fetchPointInTimeStatuteSnapshot(
                    statuteUrl = statuteUrl,
                    date = cleanDate,
                    corsProxyUrl = byok.corsProxyUrl
                )
            }.onSuccess { snapshot ->
                if (snapshot == null) {
                    _pointInTimeStates.value = _pointInTimeStates.value + (
                        key to PointInTimeLookupState.Error("No point-in-time CLML XML snapshot found for $cleanDate at this legislation URL.")
                    )
                } else {
                    _pointInTimeStates.value = _pointInTimeStates.value + (
                        key to PointInTimeLookupState.Loaded(
                            url = snapshot.first,
                            excerpt = snapshot.second,
                            date = cleanDate
                        )
                    )
                }
            }.onFailure { err ->
                _pointInTimeStates.value = _pointInTimeStates.value + (
                    key to PointInTimeLookupState.Error(err.message ?: "Failed to fetch point-in-time statute XML.")
                )
            }
        }
    }

    fun setPlaybook(playbook: LegalPlaybook) {
        viewModelScope.launch { prefsRepo.setPlaybook(playbook) }
    }

    fun activateCustomSkill(skillId: String) {
        viewModelScope.launch { prefsRepo.setActiveCustomSkill(skillId) }
    }

    fun installAndActivateSkill(skill: ImportedLegalSkill) {
        viewModelScope.launch { prefsRepo.upsertAndActivateSkill(skill) }
    }

    fun deleteImportedSkill(skillId: String) {
        viewModelScope.launch { prefsRepo.deleteImportedSkill(skillId) }
    }

    fun saveByokSettings(settings: ByokSettings) {
        researchRepo.clearRouteCooldowns()
        viewModelScope.launch { prefsRepo.saveByokSettings(settings) }
    }

    fun setPrioritiseLocalCorpus(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPrioritiseLocalCorpus(enabled) }
    }

    fun searchLocalCorpusOffline(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) {
            _localCorpusSearchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _corpusBusy.value = true
            _corpusStatusMessage.value = null
            val hits = runCatching {
                localCorpusRepo.searchLocalCorpus(listOf(cleaned), maxResults = 12)
            }.getOrDefault(emptyList())
            _localCorpusSearchResults.value = hits
            _corpusStatusMessage.value = if (hits.isEmpty()) {
                "No offline matches found for '$cleaned'. Try importing an Open Research Corpus or syncing TNA/GOV.UK feeds."
            } else {
                "Found ${hits.size} offline judgment(s) using 0 API tokens."
            }
            _corpusBusy.value = false
        }
    }

    fun importCorpusFromUri(uri: Uri, corpusName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _corpusBusy.value = true
            _corpusStatusMessage.value = null
            runCatching {
                val app = getApplication<Application>()
                val fileName = resolveDisplayFileName(app, uri) ?: "corpus.jsonl"
                app.contentResolver.openInputStream(uri)?.use { stream ->
                    localCorpusRepo.importFromStream(
                        corpusName = corpusName,
                        fileName = fileName,
                        inputStream = stream
                    )
                } ?: throw IllegalStateException("Could not open selected corpus file.")
            }.onSuccess { res ->
                val trunc = if (res.truncatedByLimit) " (capped at batch limit)" else ""
                _corpusStatusMessage.value = "Indexed ${res.importedCount} case(s) into '${res.corpusName}'$trunc."
            }.onFailure { err ->
                _corpusStatusMessage.value = "Import failed: ${err.message ?: "unknown error"}"
            }
            _corpusBusy.value = false
        }
    }

    fun importCorpusFromUrl(url: String, corpusName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _corpusBusy.value = true
            _corpusStatusMessage.value = null
            runCatching {
                localCorpusRepo.importFromUrl(corpusName = corpusName, url = url)
            }.onSuccess { res ->
                val trunc = if (res.truncatedByLimit) " (capped at batch limit)" else ""
                _corpusStatusMessage.value = "Downloaded & indexed ${res.importedCount} case(s) into '${res.corpusName}'$trunc."
            }.onFailure { err ->
                _corpusStatusMessage.value = "Download failed: ${err.message ?: "check URL & connection"}"
            }
            _corpusBusy.value = false
        }
    }

    fun syncLiveDatabaseToLocal(sourceType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _corpusBusy.value = true
            _corpusStatusMessage.value = null
            val byok = runCatching { prefsRepo.byokSettings.first() }.getOrDefault(byokSettings.value)
            runCatching {
                researchRepo.syncLiveDatabaseToLocalCorpus(
                    localCorpusRepo = localCorpusRepo,
                    corsProxyUrl = byok.corsProxyUrl,
                    sourceType = sourceType
                )
            }.onSuccess { count ->
                _corpusStatusMessage.value = if (count > 0) {
                    "Synced $count live rulings from ${sourceType.uppercase()} into local offline SQLite FTS4."
                } else {
                    "No new rulings returned from ${sourceType.uppercase()} feed right now."
                }
            }.onFailure { err ->
                _corpusStatusMessage.value = "Sync failed: ${err.message ?: "network error"}"
            }
            _corpusBusy.value = false
        }
    }

    fun deleteLocalCorpusBucket(corpusName: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            _corpusBusy.value = true
            localCorpusRepo.clearCorpus(corpusName)
            _localCorpusSearchResults.value = emptyList()
            _corpusStatusMessage.value = if (corpusName.isNullOrBlank()) {
                "Cleared all locally indexed case-law corpora."
            } else {
                "Removed '$corpusName' from offline vault."
            }
            _corpusBusy.value = false
        }
    }

    private fun resolveDisplayFileName(app: Application, uri: Uri): String? {
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    fun cancelResearch() {
        activeResearchJob?.cancel()
        activeResearchJob = null
        _uiState.value = ResearchUiState.Idle
    }

    fun openRecentSearch(cacheKey: String) {
        activeResearchJob?.cancel()
        viewModelScope.launch {
            val cached = cacheRepo.getCachedResultByKey(cacheKey)
            if (cached != null) {
                _citatorStates.value = emptyMap()
                _pointInTimeStates.value = emptyMap()
                _queryText.value = cached.query
                _selectedTabIndex.value = 0
                _uiState.value = ResearchUiState.Success(cached)
            }
        }
    }

    fun deleteRecentSearch(cacheKey: String) {
        viewModelScope.launch { cacheRepo.deleteCached(cacheKey) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { cacheRepo.clearAll() }
    }

    fun submitResearch(forceRefresh: Boolean = false) {
        val query = _queryText.value.trim()
        if (query.isEmpty()) {
            _uiState.value = ResearchUiState.Error(
                message = "Please enter a legal story, factual scenario, or research question."
            )
            return
        }

        activeResearchJob?.cancel()
        _citatorStates.value = emptyMap()
        _pointInTimeStates.value = emptyMap()
        activeResearchJob = viewModelScope.launch {
            val config = runCatching { prefsRepo.workspaceConfig.first() }
                .getOrDefault(workspaceConfig.value)
            if (!config.sourceToggles.anyEnabled) {
                _uiState.value = ResearchUiState.Error(
                    message = "Enable at least one research source (BAILII & TNA, Legislation.gov.uk, UK Official Databases, or Commentary)."
                )
                return@launch
            }
            val byok = runCatching { prefsRepo.byokSettings.first() }
                .getOrDefault(byokSettings.value)

            var currentFraming = (_uiState.value as? ResearchUiState.Running)?.partialFraming
            var currentZeroTokenHits: List<FederatedFeedEntry> = emptyList()
            try {
                // Zero-token Room offline cache check
                if (!forceRefresh) {
                    val cached = cacheRepo.getCachedResult(query, config)
                    if (cached != null) {
                        _selectedTabIndex.value = 0
                        _uiState.value = ResearchUiState.Success(cached)
                        return@launch
                    }
                }

                // Step 0 (0 API tokens): Zero-token legal synonym & keyword extraction
                val localHints = researchRepo.extractLocalSearchHints(query)
                currentFraming = localHints

                // Optional Step 0.5 (2-Step Issue Spotter): LLM translates everyday real-life scenarios into legal doctrines/queries before sweeps
                val sweepFraming = if (config.twoStepIssueSpotter) {
                    _uiState.value = ResearchUiState.Running(
                        stage = PipelineStage.STAGE_A_ISSUE_SPOTTER,
                        partialFraming = localHints
                    )
                    researchRepo.runStageAIssueSpotter(
                        query = query,
                        config = config,
                        byok = byok,
                        localFallbackHints = localHints,
                        firebaseAvailable = isFirebaseAvailable
                    ).also { spotted ->
                        currentFraming = spotted
                    }
                } else {
                    localHints
                }

                // Step 1 & 2 (0 API tokens): Local Corpora + Live UK/EU Feeds
                _uiState.value = ResearchUiState.Running(
                    stage = PipelineStage.STAGE_B_FEDERATED_SWEEPS,
                    partialFraming = sweepFraming
                )
                val sweepsBundle = researchRepo.runFederatedSweeps1And2(
                    framing = sweepFraming,
                    config = config,
                    byok = byok,
                    localCorpusRepo = localCorpusRepo
                )
                currentZeroTokenHits = researchRepo.collectZeroTokenFeedEntries(sweepsBundle)

                // Step 3 (Grounded Synthesis): Grounded synthesis & precedent ranking
                _uiState.value = ResearchUiState.Running(
                    stage = PipelineStage.STAGE_C_GROUNDED_SYNTHESIS,
                    partialFraming = sweepFraming
                )
                val result = researchRepo.runSingleCallResearch(
                    query = query,
                    config = config,
                    byok = byok,
                    localHints = sweepFraming,
                    sweepsBundle = sweepsBundle,
                    firebaseAvailable = isFirebaseAvailable
                )

                // Persist completed research pack in local Room cache for zero-token offline reuse
                cacheRepo.saveResult(result)
                _selectedTabIndex.value = 0
                _uiState.value = ResearchUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Legal research timed out", e)
                _uiState.value = ResearchUiState.Error(
                    message = "Research request timed out while querying authorities. Please refine or retry your query.",
                    partialFraming = currentFraming,
                    zeroTokenFeedHits = currentZeroTokenHits
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to retrieve legal authorities."
                val isExpectedQuotaOrConfig = researchRepo.isSpendCapError(msg) ||
                    "all configured ai engines" in msg.lowercase() ||
                    "no ai api key configured" in msg.lowercase()
                if (isExpectedQuotaOrConfig) {
                    Log.w(TAG, "AI synthesis paused due to provider quota/config: $msg")
                } else {
                    Log.e(TAG, "Legal research failed", e)
                }
                _uiState.value = ResearchUiState.Error(
                    message = msg,
                    partialFraming = currentFraming,
                    zeroTokenFeedHits = currentZeroTokenHits
                )
            }
        }
    }

    fun buildMarkdownExport(result: LegalResearchResult): String =
        researchRepo.buildResearchPackMarkdown(result)

    fun buildOscolaTablesCopyText(result: LegalResearchResult): String =
        researchRepo.buildOscolaTablesClipboardText(result)
}
