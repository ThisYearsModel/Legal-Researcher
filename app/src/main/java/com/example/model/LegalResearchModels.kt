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

enum class LegalPlaybook(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
    val promptDirective: String
) {
    GENERAL_RESEARCH(
        displayName = "General Research & Authorities",
        shortLabel = "General Research",
        subtitle = "Full doctrinal lineage, stare decisis ranking & OSCOLA pack",
        promptDirective = ""
    ),
    CONTRACT_FIRST_READ(
        displayName = "Contract First-Read (SIGN / NEGOTIATE / WALK)",
        shortLabel = "First-Read Triage",
        subtitle = "Senior Counsel verdict, likelihood × severity risk matrix & negotiation priorities",
        promptDirective = "SPECIALIST PLAYBOOK — CONTRACT FIRST-READ TRIAGE: Deliver a clear Senior Counsel verdict (**SIGN**, **NEGOTIATE**, or **WALK**) in executiveSummary with a structured Likelihood × Severity risk matrix in analysisSections. Audit uncapped indemnities, limitation of liability (UCTA 1977 / CRA 2015), liquidated damages vs penalty clauses (*Makdessi*), auto-renewal, IP assignment, and termination traps."
    ),
    CLAUSE_REDLINE(
        displayName = "Clause Redline & Counter-Proposals",
        shortLabel = "Clause Redline",
        subtitle = "Flags risky clauses, explains E&W exposure & drafts balanced fallback wording",
        promptDirective = "SPECIALIST PLAYBOOK — CLAUSE REDLINE & MARKUP: Identify every onerous or ambiguous clause, quote the problematic trigger briefly, explain the English & Welsh statutory/common-law exposure, and provide concrete replacement wording plus a commercial fallback position in analysisSections."
    ),
    UK_GDPR_AUDIT(
        displayName = "UK GDPR & Data Protection Audit",
        shortLabel = "UK GDPR Audit",
        subtitle = "Lawful basis, Art 28 processor terms, UK IDTA transfers & ICO enforcement risk",
        promptDirective = "SPECIALIST PLAYBOOK — UK GDPR & DATA PROTECTION AUDIT: Assess compliance strictly under retained UK GDPR, Data Protection Act 2018, and PECR (as amended). Check Art 6/9 lawful bases, Art 28 mandatory processor terms, international transfers (UK IDTA / Addendum), DSAR timelines, and ICO enforcement guidance."
    ),
    IR35_EMPLOYMENT(
        displayName = "IR35 & Employment Status Check",
        shortLabel = "IR35 & Employment",
        subtitle = "ITEPA 2003 Ch 8/10, Ready Mixed Concrete, Autoclenz & PGMOL status tests",
        promptDirective = "SPECIALIST PLAYBOOK — IR35 & EMPLOYMENT STATUS: Analyse off-payroll working (ITEPA 2003, Pt 2 Ch 8/10) and Employment Rights Act 1996 status using the three-stage *Ready Mixed Concrete* test, personal service/substitution, *PGMOL* mutuality of obligation & control framework, and *Autoclenz* sham-contract substance over form."
    ),
    RENTERS_TENANCY(
        displayName = "Residential Tenancy & Renters' Rights",
        shortLabel = "Tenancy & Housing",
        subtitle = "Housing Act 1988/2004, Renters' Rights reforms, deposit rules & Welsh Renting Homes",
        promptDirective = "SPECIALIST PLAYBOOK — RESIDENTIAL TENANCY & RENTERS' RIGHTS: Examine tenancy security, possession grounds (Housing Act 1988 s 8/s 21 and Renters' Rights reforms, or Renting Homes (Wales) Act 2016 in Welsh focus), tenancy deposit protection (Housing Act 2004, ss 213–215), Tenant Fees Act 2019, and Homes (Fitness for Human Habitation) Act 2018."
    ),
    CORPORATE_NDA(
        displayName = "NDA & Confidentiality Review",
        shortLabel = "NDA Review",
        subtitle = "Scope of confidential info, permitted disclosures, duration & restraint of trade",
        promptDirective = "SPECIALIST PLAYBOOK — NDA & CONFIDENTIALITY REVIEW: Audit definition overreach, standard carve-outs (public domain, prior knowledge, independent development, mandatory legal/regulatory disclosures), whistleblowing protection (ERA 1996, s 43J), duration, equitable breach of confidence (*Coco v AN Clark*), and non-solicitation enforceability (*Tillman v Egon Zehnder*)."
    );

    companion object {
        fun fromStored(value: String?): LegalPlaybook =
            entries.firstOrNull { it.name == value } ?: GENERAL_RESEARCH
    }
}

data class ImportedLegalSkill(
    val id: String,
    val name: String,
    val description: String,
    val sourceUrl: String,
    val markdownBody: String
)

data class WorkspaceConfig(
    val researchMode: ResearchMode = ResearchMode.LAW_STUDENT,
    val jurisdictionScope: JurisdictionScope = JurisdictionScope.INCLUDE_PERSUASIVE,
    val sourceToggles: SourceToggles = SourceToggles(),
    val deepAnalysisPro: Boolean = false,
    val playbook: LegalPlaybook = LegalPlaybook.GENERAL_RESEARCH,
    val activeSkillId: String = "",
    val activeSkillName: String = "",
    val activeSkillInstructions: String = ""
) {
    val activeLensLabel: String
        get() = activeSkillName.takeIf { it.isNotBlank() } ?: playbook.shortLabel
}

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
