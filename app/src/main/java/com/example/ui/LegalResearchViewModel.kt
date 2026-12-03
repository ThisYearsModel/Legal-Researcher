package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.LegalResearchRepository
import com.example.ai.isFirebaseConfigured
import com.example.data.LegalResearchDatabase
import com.example.data.ResearchCacheRepository
import com.example.data.WorkspacePreferencesRepository
import com.example.model.ByokSettings
import com.example.model.JurisdictionScope
import com.example.model.LegalResearchResult
import com.example.model.PipelineStage
import com.example.model.RecentSearchSummary
import com.example.model.ResearchMode
import com.example.model.ResearchUiState
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.CancellationException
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

class LegalResearchViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = WorkspacePreferencesRepository(application.applicationContext)
    private val cacheRepo = ResearchCacheRepository(
        LegalResearchDatabase.getInstance(application.applicationContext).researchCacheDao()
    )
    private val researchRepo = LegalResearchRepository()
    val isFirebaseAvailable: Boolean = isFirebaseConfigured(application.applicationContext)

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

    private val _queryText = MutableStateFlow("")
    val queryText: StateFlow<String> = _queryText.asStateFlow()

    private val _uiState = MutableStateFlow<ResearchUiState>(ResearchUiState.Idle)
    val uiState: StateFlow<ResearchUiState> = _uiState.asStateFlow()

    private val _selectedTabIndex = MutableStateFlow(0)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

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

    fun setDeepAnalysisPro(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDeepAnalysisPro(enabled) }
    }

    fun saveByokSettings(apiKey: String, corsProxyUrl: String) {
        viewModelScope.launch { prefsRepo.saveByokSettings(apiKey, corsProxyUrl) }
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
        activeResearchJob = viewModelScope.launch {
            val config = runCatching { prefsRepo.workspaceConfig.first() }
                .getOrDefault(workspaceConfig.value)
            if (!config.sourceToggles.anyEnabled) {
                _uiState.value = ResearchUiState.Error(
                    message = "Enable at least one research source (BAILII & TNA, Legislation.gov.uk, or Open-Access Commentary)."
                )
                return@launch
            }
            val byok = runCatching { prefsRepo.byokSettings.first() }
                .getOrDefault(byokSettings.value)

            var currentFraming = (_uiState.value as? ResearchUiState.Running)?.partialFraming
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

                // Step 1: Fact-Pattern Issue Spotter
                _uiState.value = ResearchUiState.Running(
                    stage = PipelineStage.STAGE_A_ISSUE_SPOTTER,
                    partialFraming = null
                )
                val framing = researchRepo.runIssueSpotter(
                    query = query,
                    config = config,
                    byok = byok,
                    firebaseAvailable = isFirebaseAvailable
                )
                currentFraming = framing

                // Step 2: Parallel Federated Sweeps 1 & 2 (TNA Atom + legislation.gov.uk Atom)
                _uiState.value = ResearchUiState.Running(
                    stage = PipelineStage.STAGE_B_FEDERATED_SWEEPS,
                    partialFraming = framing
                )
                val sweepsBundle = researchRepo.runFederatedSweeps1And2(framing, config, byok)

                // Step 3: Sweep 3 (BAILII pre-2001 & commentary via Grounding) + Deduplication & Synthesis
                _uiState.value = ResearchUiState.Running(
                    stage = PipelineStage.STAGE_C_GROUNDED_SYNTHESIS,
                    partialFraming = framing
                )
                val result = researchRepo.runSweep3AndSynthesis(
                    query = query,
                    config = config,
                    byok = byok,
                    framing = framing,
                    sweepsBundle = sweepsBundle,
                    firebaseAvailable = isFirebaseAvailable
                )

                // Persist completed research pack in local Room cache for zero-token offline reuse
                cacheRepo.saveResult(result)
                _selectedTabIndex.value = 0
                _uiState.value = ResearchUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Legal research timed out", e)
                _uiState.value = ResearchUiState.Error(
                    message = "Research request timed out while querying authorities. Please refine or retry your query.",
                    partialFraming = currentFraming
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Legal research failed", e)
                _uiState.value = ResearchUiState.Error(
                    message = e.localizedMessage ?: "Failed to retrieve legal authorities.",
                    partialFraming = currentFraming
                )
            }
        }
    }

    fun buildMarkdownExport(result: LegalResearchResult): String =
        researchRepo.buildResearchPackMarkdown(result)

    fun buildOscolaTablesCopyText(result: LegalResearchResult): String =
        researchRepo.buildOscolaTablesClipboardText(result)
}
