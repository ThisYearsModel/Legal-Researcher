package com.example.model

enum class ResearchMode(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String
) {
    LAW_STUDENT(
        displayName = "Law Student Mode",
        shortLabel = "Student (CLEO/IRAC)",
        subtitle = "CLEO/IRAC breakdown, dissenting views, policy tensions & academic critique"
    ),
    PRACTITIONER(
        displayName = "Practitioner Mode",
        shortLabel = "Practitioner (CPR/Risk)",
        subtitle = "Executive merits, CPR & Limitation Act alerts, distinguishing risks & skeleton points"
    )
}

enum class JurisdictionScope(
    val displayName: String,
    val shortLabel: String
) {
    EW_STRICT(
        displayName = "England & Wales Only (Strict Binding)",
        shortLabel = "E&W Binding Only"
    ),
    INCLUDE_PERSUASIVE(
        displayName = "Include Persuasive Authorities (UKPC, Scotland, NI, Commonwealth)",
        shortLabel = "E&W + Persuasive"
    ),
    DEVOLVED_WELSH(
        displayName = "Devolved Welsh Law Focus (Senedd Acts / Welsh Statutory Instruments)",
        shortLabel = "Welsh Law Focus"
    )
}

data class SourceToggles(
    val bailiiAndTna: Boolean = true,
    val legislationGovUk: Boolean = true,
    val openAccessCommentary: Boolean = true
) {
    val anyEnabled: Boolean
        get() = bailiiAndTna || legislationGovUk || openAccessCommentary
}

data class WorkspaceConfig(
    val researchMode: ResearchMode = ResearchMode.LAW_STUDENT,
    val jurisdictionScope: JurisdictionScope = JurisdictionScope.INCLUDE_PERSUASIVE,
    val sourceToggles: SourceToggles = SourceToggles(),
    val deepAnalysisPro: Boolean = false
)

enum class AiEngineProvider(val displayName: String) {
    GEMINI("Google Gemini API"),
    OPENAI_COMPATIBLE("Local AI (Ollama on Phone) / OpenAI-Compatible");

    companion object {
        fun fromStored(value: String?): AiEngineProvider =
            entries.firstOrNull { it.name == value } ?: GEMINI
    }
}

data class ByokSettings(
    val provider: AiEngineProvider = AiEngineProvider.GEMINI,
    val apiKey: String = "",
    val corsProxyUrl: String = "",
    val openAiBaseUrl: String = "http://127.0.0.1:11434/v1",
    val openAiModel: String = "llama3.1:8b",
    val openAiApiKey: String = ""
) {
    val isByokActive: Boolean
        get() = provider == AiEngineProvider.GEMINI && apiKey.isNotBlank()

    val isOpenAiCompatibleActive: Boolean
        get() = provider == AiEngineProvider.OPENAI_COMPATIBLE &&
            openAiBaseUrl.isNotBlank() &&
            openAiModel.isNotBlank()
}

enum class AuthorityCurrencyStatus(val badgeText: String) {
    STRONG_AUTHORITY("STRONG AUTHORITY"),
    CONTEXT_DEPENDENT("CONTEXT-DEPENDENT"),
    CAUTION_VERIFY("CAUTION / VERIFY CITATOR");

    companion object {
        fun fromWire(value: String): AuthorityCurrencyStatus = when {
            value.contains("STRONG", ignoreCase = true) -> STRONG_AUTHORITY
            value.contains("CONTEXT", ignoreCase = true) -> CONTEXT_DEPENDENT
            else -> CAUTION_VERIFY
        }
    }
}

data class IssueFraming(
    val chronologicalMaterialFacts: List<String>,
    val legalDoctrinesAndIssues: List<String>,
    val causesOfActionAndProtections: List<String>,
    val limitationAlerts: List<String>,
    val statutorySearchQueries: List<String>,
    val commonLawSearchQueries: List<String>,
    val statuteTitleKeywords: List<String> = emptyList()
) {
    val allFourQueries: List<String>
        get() = (statutorySearchQueries + commonLawSearchQueries).distinct()
}

data class FederatedFeedEntry(
    val sweepSource: String,
    val title: String,
    val url: String,
    val courtOrLegislationType: String,
    val publishedOrUpdated: String,
    val summary: String
)

data class AnalysisSection(
    val heading: String,
    val body: String
)

data class CaseAuthority(
    val caseName: String,
    val oscolaCitation: String,
    val url: String,
    val tier: Int,
    val tierLabel: String,
    val courtName: String,
    val decisionYear: String,
    val authorityStatus: AuthorityCurrencyStatus,
    val currencyExplanation: String,
    val subsequentTreatment: String,
    val materialFacts: String,
    val ratioDecidendi: String,
    val notableObiter: String
)

data class StatuteAuthority(
    val title: String,
    val oscolaCitation: String,
    val legislationType: String,
    val inForceStatus: String,
    val relevantProvisions: String,
    val url: String
)

data class CommentarySource(
    val title: String,
    val oscolaCitation: String,
    val sourceType: String,
    val keyTakeaways: String,
    val url: String
)

data class GroundingSource(
    val title: String,
    val url: String
)

data class LegalResearchResult(
    val query: String,
    val config: WorkspaceConfig,
    val framing: IssueFraming,
    val executiveSummary: String,
    val analysisFrameworkLabel: String,
    val analysisSections: List<AnalysisSection>,
    val proceduralAndLimitationNotes: String,
    val cases: List<CaseAuthority>,
    val statutes: List<StatuteAuthority>,
    val commentary: List<CommentarySource>,
    val oscolaFootnotes: List<String>,
    val tableOfCases: List<String>,
    val tableOfLegislation: List<String>,
    val webSearchQueriesExecuted: List<String>,
    val groundingSources: List<GroundingSource>,
    val modelUsed: String,
    val tnaFeedHitsCount: Int = 0,
    val legislationFeedHitsCount: Int = 0,
    val servedFromCache: Boolean = false,
    val cachedAtMillis: Long? = null
)

data class RecentSearchSummary(
    val cacheKey: String,
    val queryText: String,
    val headline: String,
    val modeLabel: String,
    val jurisdictionLabel: String,
    val deepAnalysisPro: Boolean,
    val caseCount: Int,
    val statuteCount: Int,
    val createdAtMillis: Long
)

enum class PipelineStage(val title: String, val detail: String) {
    STAGE_A_ISSUE_SPOTTER(
        title = "Step 1: Fact-Pattern Issue Spotter",
        detail = "Extracting chronological material facts, legal doctrines, Limitation Act 1980 flags & 4 statutory/common-law search queries..."
    ),
    STAGE_B_FEDERATED_SWEEPS(
        title = "Step 2: Sweeps 1 & 2 (TNA & legislation.gov.uk)",
        detail = "Querying The National Archives Find Case Law Atom feed (2001–present) and legislation.gov.uk statutes..."
    ),
    STAGE_C_GROUNDED_SYNTHESIS(
        title = "Step 3: Sweep 3 (BAILII & Commentary) + Precedent Audit",
        detail = "Running Google Search Grounding across pre-2001 BAILII & open-access commentary, deduplicating, ranking stare decisis & scoring currency..."
    )
}

sealed interface ResearchUiState {
    data object Idle : ResearchUiState
    data class Running(
        val stage: PipelineStage,
        val partialFraming: IssueFraming? = null
    ) : ResearchUiState
    data class Success(val result: LegalResearchResult) : ResearchUiState
    data class Error(
        val message: String,
        val partialFraming: IssueFraming? = null
    ) : ResearchUiState
}
