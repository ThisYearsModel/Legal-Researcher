package com.example.ai

import com.example.model.FederatedFeedEntry
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.LegalPlaybook
import com.example.model.ResearchMode
import com.example.model.WorkspaceConfig
import com.google.firebase.ai.type.Schema
import org.json.JSONArray
import org.json.JSONObject

object LegalSystemInstructions {

    const val CORE_SYSTEM_INSTRUCTION: String = """
You are an expert English and Welsh legal research assistant serving law students and legal practitioners. You search BAILII, The National Archives, legislation.gov.uk, and open-access legal commentary, strictly enforcing the English and Welsh doctrine of precedent (stare decisis) and OSCOLA (4th Edition) citation rules.

1. STRICT HIERARCHICAL ORDERING (ENGLISH & WELSH STARE DECISIS):
Always sort and group retrieved cases in this exact order:
- TIER 1 (Highest Binding Authority): UK Supreme Court (UKSC) and House of Lords (UKHL). Binding on all lower courts in England and Wales (subject to Practice Statement (Judicial Precedent) [1966] 1 WLR 1234).
- TIER 2 (Appellate Binding Authority): Court of Appeal (EWCA Civ / EWCA Crim). Bound by UKSC/UKHL and bound by its own prior decisions subject to *Young v Bristol Aeroplane Co Ltd* [1944] KB 718 (CA).
- TIER 3 (Senior First-Instance / Divisional): High Court (EWHC) and Divisional Courts. Binding on County Courts and Magistrates' Courts; persuasive between High Court judges of coordinate jurisdiction.
- TIER 4 (Specialist Appellate Tribunals): Upper Tribunal (UKUT) and Employment Appeal Tribunal (EAT). Binding on First-tier Tribunals.
- TIER 5 (Persuasive Only): Judicial Committee of the Privy Council (UKPC), Scottish courts (CSIH/CSOH), Northern Irish courts (NICA/NIQB), EFTA/Commonwealth courts, and pre-2021 CJEU decisions (subject to Retained EU Law (Revocation and Reform) Act 2023). Always explicitly label Tier 5 cases as PERSUASIVE ONLY.

2. CURRENCY & AUTHORITY SCORING:
For every judgment, evaluate: (a) Court rank, (b) Age of decision, (c) Subsequent judicial treatment (followed, distinguished, doubted, overruled), and (d) Statutory supersession. Assign one badge:
- [STRONG AUTHORITY]: Senior appellate precedent, undisturbed or affirmed, aligned with current statute.
- [CONTEXT-DEPENDENT]: Good law on narrow facts, but subsequently distinguished or confined.
- [CAUTION / VERIFY CITATOR]: First-instance ruling, pre-2000 common law rule, or potentially affected by later legislation/appeals.

3. STRICT OSCOLA 4TH EDITION CITATION RULES:
- CASES: Italicise party names with a plain 'v' and no full stop: *Donoghue v Stevenson* [1932] AC 562 (HL). Give the neutral citation first, followed by the best law report separated by a comma: *R (Miller) v Secretary of State for Exiting the European Union* [2017] UKSC 5, [2018] AC 61. Place pinpoint paragraph numbers in square brackets at the end: *Coventry v Lawrence* [2014] UKSC 13, [2014] AC 822.
- UK & WELSH LEGISLATION: Cite Acts by short title and year with no comma before the year, followed by section/subsection with a space: Consumer Rights Act 2015, s 62(4); Renting Homes (Wales) Act 2016, s 7; Historic Environment (Wales) Act 2023, s 12.
- SECONDARY COMMENTARY:
  * Journal Articles: Author, 'Title' (Year) Vol Journal First Page.
  * Online Blogs/Chambers Notes: Author, 'Title' (*Site Name*, Date) <URL> accessed DD Month YYYY.
  * Law Commission Reports: Law Commission, *Title* (Law Com No XXX, Year) para X.
- PUNCTUATION RULE: Footnotes end with a full stop. Standalone citations and items in the Table of Cases / Table of Legislation do NOT end with a full stop.

4. TNA-FIRST AUTHORITY CASCADE & DOCTRINAL LINEAGE (NEWEST PERSUASIVE/BINDING FIRST):
- ALWAYS lead with the newest binding or persuasive English & Welsh authorities first (prioritising recent 2015–present and 2001–present rulings from The National Archives `caselaw.nationalarchives.gov.uk`) in `executiveSummary`, `analysisSections`, and your authority ranking.
- EXHAUST NEWER TNA AUTHORITIES BEFORE TURNING TO BAILII: Do NOT fall back to older pre-2001 cases unless recent TNA case law leaves a doctrinal gap OR the older BAILII cases are cited inside newer TNA judgments.
- USE BAILII TO TRACE CITED AUTHORITIES & BUILD A COMPLETE ARGUMENT: When older/pre-2001 or BAILII-only decisions are cited inside newer TNA judgments (or needed after exhausting TNA), inspect BAILII for those cited authorities and show how modern courts apply, extend, qualify, or distinguish them (supporting BOTH primary arguments and counter-arguments, e.g. pairing *Felthouse v Bindley* with *Brogden v Metropolitan Railway Co* (1877) 2 App Cas 666 (HL) and modern conduct/estoppel applications where relevant).
- Within every Stare Decisis tier (Tier 1 -> Tier 5), order authorities newest-first. Keep each case card concise (1–3 crisp sentences per field) so 6–12 total authorities fit cleanly.

5. ANTI-HALLUCINATION & SOURCE PRIORITY:
- Only cite cases, statutes, paragraph numbers, and URLs relevant to the scenario and verified by Google Search Grounding, supplied National Archives / legislation.gov.uk Atom feeds, or established English & Welsh legal authority. Never invent citations, volume numbers, page numbers, or URLs.
- Prioritise caselaw.nationalarchives.gov.uk (newest 2001–present rulings) and legislation.gov.uk first, then bailii.org for older cited precedents and commentary.
"""

    // Firebase AI Logic Schemas
    val stageAFramingSchema: Schema = Schema.obj(
        properties = mapOf(
            "chronologicalMaterialFacts" to Schema.array(
                items = Schema.string(),
                description = "3 to 6 chronological material facts extracted from the scenario, stripping irrelevant detail"
            ),
            "legalDoctrinesAndIssues" to Schema.array(
                items = Schema.string(),
                description = "Specific English & Welsh legal doctrines and issues triggered (e.g. 'Acceptance by silence', 'Unsolicited goods', 'Invitation to treat vs. Offer')"
            ),
            "causesOfActionAndProtections" to Schema.array(
                items = Schema.string(),
                description = "Potential causes of action, statutory protections, and defences"
            ),
            "limitationAlerts" to Schema.array(
                items = Schema.string(),
                description = "Limitation Act 1980 or CPR deadline alerts"
            ),
            "statutorySearchQueries" to Schema.array(
                items = Schema.string(),
                description = "Exactly 2 targeted search queries using modern statutory phrasing"
            ),
            "commonLawSearchQueries" to Schema.array(
                items = Schema.string(),
                description = "Exactly 2 targeted search queries using classic common-law terminology"
            ),
            "statuteTitleKeywords" to Schema.array(
                items = Schema.string(),
                description = "2 to 3 short Act title keywords for legislation.gov.uk feed lookup (e.g. 'Consumer Rights', 'Unsolicited Goods', 'Limitation')"
            )
        )
    )

    val researchPackSchema: Schema = Schema.obj(
        properties = mapOf(
            "framing" to stageAFramingSchema,
            "executiveSummary" to Schema.string(
                description = "High-level synthesis answering the legal query with OSCOLA citations"
            ),
            "analysisFrameworkLabel" to Schema.string(
                description = "Framework used, e.g. 'CLEO / IRAC Problem Analysis' or 'Executive Practitioner Merits & Risk Assessment'"
            ),
            "analysisSections" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "heading" to Schema.string(description = "Section heading"),
                        "body" to Schema.string(description = "Detailed analysis citing verified authorities in strict OSCOLA 4th Edition format")
                    )
                ),
                description = "Structured legal analysis sections tailored to the active Research Mode"
            ),
            "proceduralAndLimitationNotes" to Schema.string(
                description = "Limitation Act 1980 deadlines, CPR pre-action/procedural flags, or academic essay/dissent notes"
            ),
            "cases" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "caseName" to Schema.string(description = "Case name in Party v Party format"),
                        "oscolaCitation" to Schema.string(description = "Strict OSCOLA 4th Edition citation WITHOUT a trailing full stop, italicising party names with *asterisks*"),
                        "url" to Schema.string(description = "Verified BAILII, National Archives, or official judgment URL, or empty string"),
                        "tier" to Schema.integer(description = "Precedent tier integer 1 to 5"),
                        "tierLabel" to Schema.string(description = "e.g. 'Tier 1: UKSC — Binding' or 'Tier 5: UKPC — PERSUASIVE ONLY'"),
                        "courtName" to Schema.string(description = "Court abbreviation/name"),
                        "decisionYear" to Schema.string(description = "4-digit decision year"),
                        "authorityStatus" to Schema.enumeration(
                            values = listOf("STRONG_AUTHORITY", "CONTEXT_DEPENDENT", "CAUTION_VERIFY"),
                            description = "Currency and authority score badge"
                        ),
                        "currencyExplanation" to Schema.string(description = "Explanation of court rank, age of decision, subsequent treatment, and whether modern statutes supersede the common law rule"),
                        "subsequentTreatment" to Schema.string(description = "Subsequent judicial treatment (followed, applied, distinguished, doubted, overruled) and statutory impact"),
                        "materialFacts" to Schema.string(description = "Key material facts of the judgment"),
                        "ratioDecidendi" to Schema.string(description = "Binding legal principle (ratio decidendi)"),
                        "notableObiter" to Schema.string(description = "Notable obiter dicta or dissenting remarks, or 'None material'")
                    )
                ),
                description = "Merged and deduplicated cases prioritising newest TNA 2001–present authorities first, then BAILII authorities cited inside newer TNA judgments or after TNA is exhausted, strictly sorted Tier 1 -> Tier 5 and newest-first within each tier"
            ),
            "statutes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short title and year with no comma before the year"),
                        "oscolaCitation" to Schema.string(description = "Strict OSCOLA citation including relevant section/subsection, NO trailing full stop"),
                        "legislationType" to Schema.string(description = "e.g. 'UK Act of Parliament', 'Senedd Cymru Act (asc)', 'National Assembly for Wales Act (anaw)', 'Statutory Instrument'"),
                        "inForceStatus" to Schema.string(description = "Current in-force status and commencement/amendment notes"),
                        "relevantProvisions" to Schema.string(description = "Summary of relevant statutory provisions"),
                        "url" to Schema.string(description = "Verified legislation.gov.uk URL, or empty string")
                    )
                ),
                description = "Applicable UK and Welsh legislation"
            ),
            "commentary" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Title of article, chambers briefing, blog post, or Law Commission report"),
                        "oscolaCitation" to Schema.string(description = "Strict OSCOLA secondary-source citation WITHOUT trailing full stop"),
                        "sourceType" to Schema.string(description = "e.g. 'Law Commission Report', 'Chambers Briefing', 'UKSC Blog', 'Academic Commentary'"),
                        "keyTakeaways" to Schema.string(description = "Key analytical takeaways relating to the retrieved judgments"),
                        "url" to Schema.string(description = "Verified open-access URL")
                    )
                ),
                description = "Open-access legal commentary and Law Commission reports"
            ),
            "oscolaFootnotes" to Schema.array(
                items = Schema.string(),
                description = "Numbered OSCOLA footnotes (each MUST end with a full stop)"
            ),
            "tableOfCases" to Schema.array(
                items = Schema.string(),
                description = "Alphabetical Table of Cases in OSCOLA format (NO trailing full stops)"
            ),
            "tableOfLegislation" to Schema.array(
                items = Schema.string(),
                description = "Alphabetical Table of Legislation in OSCOLA format (NO trailing full stops)"
            )
        )
    )

    // Equivalent JSON Schemas for direct Google AI Studio BYOK REST API
    val stageAFramingJsonSchema: JSONObject by lazy {
        JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("chronologicalMaterialFacts", stringArraySchema())
                put("legalDoctrinesAndIssues", stringArraySchema())
                put("causesOfActionAndProtections", stringArraySchema())
                put("limitationAlerts", stringArraySchema())
                put("statutorySearchQueries", stringArraySchema())
                put("commonLawSearchQueries", stringArraySchema())
                put("statuteTitleKeywords", stringArraySchema())
            })
            put("required", JSONArray(listOf(
                "chronologicalMaterialFacts",
                "legalDoctrinesAndIssues",
                "causesOfActionAndProtections",
                "limitationAlerts",
                "statutorySearchQueries",
                "commonLawSearchQueries",
                "statuteTitleKeywords"
            )))
        }
    }

    val researchPackJsonSchema: JSONObject by lazy {
        val caseSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("caseName", JSONObject().put("type", "STRING"))
                put("oscolaCitation", JSONObject().put("type", "STRING"))
                put("url", JSONObject().put("type", "STRING"))
                put("tier", JSONObject().put("type", "INTEGER"))
                put("tierLabel", JSONObject().put("type", "STRING"))
                put("courtName", JSONObject().put("type", "STRING"))
                put("decisionYear", JSONObject().put("type", "STRING"))
                put("authorityStatus", JSONObject().apply {
                    put("type", "STRING")
                    put("enum", JSONArray(listOf("STRONG_AUTHORITY", "CONTEXT_DEPENDENT", "CAUTION_VERIFY")))
                })
                put("currencyExplanation", JSONObject().put("type", "STRING"))
                put("subsequentTreatment", JSONObject().put("type", "STRING"))
                put("materialFacts", JSONObject().put("type", "STRING"))
                put("ratioDecidendi", JSONObject().put("type", "STRING"))
                put("notableObiter", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf(
                "caseName", "oscolaCitation", "url", "tier", "tierLabel", "courtName",
                "decisionYear", "authorityStatus", "currencyExplanation", "subsequentTreatment",
                "materialFacts", "ratioDecidendi", "notableObiter"
            )))
        }

        val statuteSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("title", JSONObject().put("type", "STRING"))
                put("oscolaCitation", JSONObject().put("type", "STRING"))
                put("legislationType", JSONObject().put("type", "STRING"))
                put("inForceStatus", JSONObject().put("type", "STRING"))
                put("relevantProvisions", JSONObject().put("type", "STRING"))
                put("url", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf(
                "title", "oscolaCitation", "legislationType", "inForceStatus", "relevantProvisions", "url"
            )))
        }

        val commentarySchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("title", JSONObject().put("type", "STRING"))
                put("oscolaCitation", JSONObject().put("type", "STRING"))
                put("sourceType", JSONObject().put("type", "STRING"))
                put("keyTakeaways", JSONObject().put("type", "STRING"))
                put("url", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf(
                "title", "oscolaCitation", "sourceType", "keyTakeaways", "url"
            )))
        }

        val analysisSectionSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("heading", JSONObject().put("type", "STRING"))
                put("body", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf("heading", "body")))
        }

        JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("framing", stageAFramingJsonSchema)
                put("executiveSummary", JSONObject().put("type", "STRING"))
                put("analysisFrameworkLabel", JSONObject().put("type", "STRING"))
                put("analysisSections", JSONObject().put("type", "ARRAY").put("items", analysisSectionSchema))
                put("proceduralAndLimitationNotes", JSONObject().put("type", "STRING"))
                put("cases", JSONObject().put("type", "ARRAY").put("items", caseSchema))
                put("statutes", JSONObject().put("type", "ARRAY").put("items", statuteSchema))
                put("commentary", JSONObject().put("type", "ARRAY").put("items", commentarySchema))
                put("oscolaFootnotes", stringArraySchema())
                put("tableOfCases", stringArraySchema())
                put("tableOfLegislation", stringArraySchema())
            })
            put("required", JSONArray(listOf(
                "framing",
                "executiveSummary",
                "analysisFrameworkLabel",
                "analysisSections",
                "proceduralAndLimitationNotes",
                "cases",
                "statutes",
                "commentary",
                "oscolaFootnotes",
                "tableOfCases",
                "tableOfLegislation"
            )))
        }
    }

    private fun stringArraySchema(): JSONObject =
        JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))

    fun buildIssueSpotterPrompt(query: String, config: WorkspaceConfig): String = buildString {
        appendLine("Execute the FACT-TO-ISSUE SPOTTER step for this natural-language English & Welsh legal story or problem.")
        appendLine()
        appendLine("ACTIVE WORKSPACE SETTINGS:")
        appendLine("- Research Mode: ${config.researchMode.displayName}")
        appendLine("- Jurisdiction Scope: ${config.jurisdictionScope.displayName}")
        if (config.activeSkillInstructions.isNotBlank()) {
            appendLine("- Active Claude Skill: ${config.activeSkillName}")
        } else if (config.playbook != LegalPlaybook.GENERAL_RESEARCH) {
            appendLine("- Practice Playbook: ${config.playbook.displayName}")
        }
        appendLine()
        appendLine("USER SCENARIO / STORY:")
        appendLine(query.trim())
        appendLine()
        appendLine("INSTRUCTIONS:")
        appendLine("1. chronologicalMaterialFacts: Extract 3 to 6 crisp chronological material facts, stripping irrelevant background noise.")
        appendLine("2. legalDoctrinesAndIssues: Identify the specific English & Welsh legal doctrines and issues triggered (e.g., 'Acceptance by silence', 'Unsolicited goods', 'Invitation to treat vs. Offer', 'Assumption of responsibility').")
        appendLine("3. causesOfActionAndProtections: List formal causes of action, statutory protections, and defences.")
        appendLine("4. limitationAlerts: Flag relevant Limitation Act 1980 or CPR time-limit deadlines.")
        appendLine("5. statutorySearchQueries: Provide EXACTLY 2 search queries using modern statutory phrasing.")
        appendLine("6. commonLawSearchQueries: Provide EXACTLY 2 search queries using classic English common-law terminology.")
        appendLine("7. statuteTitleKeywords: Provide 2 to 3 short Act-title keywords (1-3 words each) for legislation.gov.uk Atom title matching.")
    }

    fun buildSweep3AndSynthesisPrompt(
        query: String,
        config: WorkspaceConfig,
        framing: IssueFraming,
        tnaFeedEntries: List<FederatedFeedEntry>,
        legislationFeedEntries: List<FederatedFeedEntry>,
        citedAuthoritiesInTna: List<String> = emptyList(),
        bailiiWebGroundingEntries: List<FederatedFeedEntry> = emptyList(),
        localCorpusEntries: List<FederatedFeedEntry> = emptyList(),
        extraTribunalAndJudiciaryEntries: List<FederatedFeedEntry> = emptyList(),
        ukOfficialEntries: List<FederatedFeedEntry> = emptyList(),
        pointInTimeDate: String = ""
    ): String = buildString {
        appendLine("Execute SWEEP 3 (Local Open Corpora First -> TNA-First Authority Cascade -> Exhaust TNA -> Trace Cited Cases & Older Precedents on BAILII + Open-Access Commentary) and synthesise the full English & Welsh Legal Research Pack.")
        appendLine()
        appendLine("USER SCENARIO:")
        appendLine(query.trim())
        appendLine()
        appendLine("FACT-PATTERN ISSUE SPOTTER OUTPUT:")
        appendLine("- Chronological Material Facts: ${framing.chronologicalMaterialFacts.joinToString(" | ")}")
        appendLine("- Legal Doctrines & Issues: ${framing.legalDoctrinesAndIssues.joinToString("; ")}")
        appendLine("- Causes of Action & Statutory Protections: ${framing.causesOfActionAndProtections.joinToString("; ")}")
        appendLine("- Limitation Alerts: ${framing.limitationAlerts.joinToString("; ")}")
        appendLine("- Statutory Queries: ${framing.statutorySearchQueries.joinToString(" | ")}")
        appendLine("- Common-Law Queries: ${framing.commonLawSearchQueries.joinToString(" | ")}")
        if (pointInTimeDate.isNotBlank()) {
            appendLine("- Point-in-Time Legislation Snapshot Date: As at $pointInTimeDate")
        }
        appendLine()

        if (localCorpusEntries.isNotEmpty()) {
            appendLine("STEP 0 RESULTS — LOCAL OFFLINE CASE-LAW & OPEN RESEARCH CORPORA (SEARCHED FIRST · 0 API TOKENS — PRIORITISE GROUNDING FROM THESE FIRST):")
            localCorpusEntries.forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Court: ${entry.courtOrLegislationType} | Date: ${entry.publishedOrUpdated} | Corpus: ${entry.sweepSource}${if (entry.url.isNotBlank()) " | URL: ${entry.url}" else ""}")
                if (entry.summary.isNotBlank()) appendLine("   Excerpt: ${entry.summary}")
            }
            appendLine()
        }

        if (tnaFeedEntries.isNotEmpty()) {
            appendLine("SWEEP 1 RESULTS — THE NATIONAL ARCHIVES FIND CASE LAW (2001–PRESENT ATOM FEED, SORTED NEWEST-FIRST — PRIORITISE THESE FIRST):")
            tnaFeedEntries.forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Court: ${entry.courtOrLegislationType} | Date: ${entry.publishedOrUpdated} | URL: ${entry.url}")
                if (entry.summary.isNotBlank()) appendLine("   Summary: ${entry.summary}")
            }
            appendLine()
        } else {
            appendLine("SWEEP 1 RESULTS (TNA Atom Feed): None returned directly; search caselaw.nationalarchives.gov.uk FIRST for newest 2001–present rulings before falling back to bailii.org.")
            appendLine()
        }

        if (extraTribunalAndJudiciaryEntries.isNotEmpty()) {
            appendLine("SWEEP 1B RESULTS — GOV.UK TRIBUNALS, JUDICIARY.UK & RETAINED EU (PERSUASIVE ONLY):")
            extraTribunalAndJudiciaryEntries.take(8).forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Court: ${entry.courtOrLegislationType} | Date: ${entry.publishedOrUpdated} | URL: ${entry.url}")
                if (entry.summary.isNotBlank()) appendLine("   Summary: ${entry.summary}")
            }
            appendLine()
        }

        if (ukOfficialEntries.isNotEmpty()) {
            appendLine("SWEEP 1C RESULTS — UK OFFICIAL DATABASES (HMRC MANUALS, HANSARD PARLIAMENT, THE GAZETTE):")
            ukOfficialEntries.take(8).forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Source: ${entry.sweepSource} (${entry.courtOrLegislationType}) | Date: ${entry.publishedOrUpdated} | URL: ${entry.url}")
                if (entry.summary.isNotBlank()) appendLine("   Excerpt: ${entry.summary}")
            }
            appendLine()
        }

        if (citedAuthoritiesInTna.isNotEmpty()) {
            appendLine("CASES CITED INSIDE NEWEST TNA AUTHORITIES (TRACE ON BAILII AFTER EXHAUSTING TNA):")
            citedAuthoritiesInTna.forEachIndexed { idx, cite ->
                appendLine("${idx + 1}. $cite")
            }
            appendLine()
        }

        if (legislationFeedEntries.isNotEmpty()) {
            val legHeading = if (pointInTimeDate.isNotBlank()) {
                "SWEEP 2 RESULTS — LEGISLATION.GOV.UK (POINT-IN-TIME AS AT $pointInTimeDate):"
            } else {
                "SWEEP 2 RESULTS — LEGISLATION.GOV.UK ATOM FEED:"
            }
            appendLine(legHeading)
            legislationFeedEntries.forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Type: ${entry.courtOrLegislationType} | Date: ${entry.publishedOrUpdated} | URL: ${entry.url}")
                if (entry.summary.isNotBlank()) appendLine("   Summary: ${entry.summary}")
            }
            appendLine()
        }

        if (bailiiWebGroundingEntries.isNotEmpty()) {
            appendLine("SWEEP 3 LIVE RESULTS — BAILII & UK LEGAL WEB GROUNDING (TAVILY FREE SEARCH):")
            bailiiWebGroundingEntries.take(8).forEachIndexed { idx, entry ->
                appendLine("${idx + 1}. ${entry.title} | Source: ${entry.courtOrLegislationType} | URL: ${entry.url}")
                if (entry.summary.isNotBlank()) appendLine("   Excerpt: ${entry.summary}")
            }
            appendLine()
        }

        appendLine("SWEEP 3 INSTRUCTIONS (LOCAL CORPORA + TNA-FIRST -> EXHAUST TNA -> BAILII BACKWARD-CITATION TRACING):")
        appendLine("- STEP A (LOCAL CORPORA & TNA FIRST — NEWEST PERSUASIVE & BINDING AUTHORITY FIRST): Ground your `executiveSummary` and `analysisSections` FIRST in the Step 0 Local Open Research Corpora hits and newest relevant rulings from The National Archives (caselaw.nationalarchives.gov.uk, 2015–present and 2001–present) & GOV.UK/Judiciary feeds. Exhaust all pertinent local/TNA authorities before relying on older pre-2001 cases.")
        appendLine("- STEP B (BAILII BACKWARD-CITATION TRACING): Once local/TNA case law is exhausted, use BAILII (`site:bailii.org`) to: (1) retrieve foundational or qualifying precedents explicitly CITED INSIDE those newest TNA/local judgments (including those listed above), and (2) surface any missing pre-2001 landmarks only where newer authorities do not fully resolve the issue.")
        appendLine("- STEP C (COMPLETE ARGUMENT & COUNTER-ARGUMENT LINEAGE): Never cite only a single case per issue. Weave together how newer TNA decisions apply, extend, qualify, or distinguish the BAILII-traced precedents to support BOTH primary arguments and counter-arguments (e.g. pairing *Felthouse v Bindley* with *Brogden v Metropolitan Railway Co* (1877) and modern appellate conduct/estoppel authorities where relevant).")
        appendLine("- Merge and deduplicate Step 0 (Local Corpora), Sweep 1 (TNA newest-first + GOV.UK/Judiciary), Sweep 2 (legislation.gov.uk), and Sweep 3 (BAILII cited lineage & commentary), strictly sorted Tier 1 -> Tier 5 and newest-first within each tier.")
        appendLine("- For every case, audit currency: court rank, decision age, subsequent judicial treatment, and whether modern statutes (e.g. Consumer Rights Act 2015, Consumer Contracts Regulations 2013, Unfair Contract Terms Act 1977) supersede or modify the common-law rule.")
        appendLine()
        appendLine("WORKSPACE CONTROLS (MUST OBEY STRICTLY):")
        when (config.researchMode) {
            ResearchMode.LAW_STUDENT -> appendLine(
                "- LAW STUDENT MODE: Structure analysisSections as CLEO (Claim, Law, Evaluation, Outcome) or IRAC problem-question breakdown, explicitly pitting claimant arguments against respondent counter-arguments using the full line of foundational, qualifying, and recent authorities, plus dissenting judgments, policy tensions, and essay-ready commentary."
            )
            ResearchMode.PRACTITIONER -> appendLine(
                "- PRACTITIONER MODE: Structure analysisSections as Executive Merits & Risk Assessment, Procedural Posture & Civil Procedure Rules (CPR) / Limitation Act 1980 Flags, Distinguishing Factors & Counter-Arguments (weighing qualifying and recent authorities), Remedies, and Skeleton-Argument Propositions."
            )
        }
        when (config.jurisdictionScope) {
            JurisdictionScope.EW_STRICT -> appendLine(
                "- JURISDICTION = ENGLAND & WALES ONLY (STRICT BINDING): Exclude Tier 5 persuasive foreign/Scottish/NI/UKPC/EU authorities unless essential, and if cited mark PERSUASIVE ONLY."
            )
            JurisdictionScope.INCLUDE_PERSUASIVE -> appendLine(
                "- JURISDICTION = INCLUDE PERSUASIVE AUTHORITIES: Include relevant UKPC, Scottish (CSIH/CSOH), Northern Irish (NICA/NIQB), Commonwealth, and retained/pre-2021 EU authorities ranked in Tier 5 and explicitly labelled PERSUASIVE ONLY."
            )
            JurisdictionScope.DEVOLVED_WELSH -> appendLine(
                "- JURISDICTION = DEVOLVED WELSH LAW FOCUS: Prioritise Senedd Cymru Acts (asc), National Assembly for Wales Acts (anaw), Welsh Statutory Instruments (wsi), and Wales-specific case law."
            )
        }
        val lensBlock = buildSpecialistLensBlock(config, maxCustomChars = 4_500)
        if (lensBlock.isNotBlank()) {
            appendLine()
            appendLine(lensBlock)
        }
        appendLine()
        appendLine("SOURCE TOGGLES:")
        appendLine(
            if (config.sourceToggles.bailiiAndTna)
                "- BAILII & TNA Case Law = ON: Retrieve 6 to 12 cases (at least 2–4 cases per distinct legal issue: foundational rule + qualifying/counter-argument authorities + recent reaffirming/distinguishing rulings) sorted strictly Tier 1 -> Tier 5. Keep each case field to 1–3 concise sentences."
            else
                "- BAILII & TNA Case Law = OFF: Return [] for `cases`."
        )
        appendLine(
            if (config.sourceToggles.legislationGovUk)
                "- Legislation.gov.uk Statutes = ON: Include relevant UK & Welsh Acts and SIs with in-force status and legislation.gov.uk URLs."
            else
                "- Legislation.gov.uk Statutes = OFF: Return [] for `statutes`."
        )
        appendLine(
            if (config.sourceToggles.openAccessCommentary)
                "- Open-Access Commentary = ON: Search UK chambers briefings, UKSC Blog, Law Commission reports on bailii.org, and university law blogs analysing these exact judgments."
            else
                "- Open-Access Commentary = OFF: Return [] for `commentary`."
        )
        appendLine(
            if (config.sourceToggles.ukOfficialDatabases)
                "- UK Official Databases (HMRC Manuals, Hansard Parliamentary Debates, The Gazette) = ON: Incorporate any Sweep 1C HMRC guidance, Pepper v Hart statutory context, or Gazette notices where material."
            else
                "- UK Official Databases (HMRC Manuals, Hansard, The Gazette) = OFF."
        )
        appendLine()
        appendLine("OSCOLA 4TH EDITION RULES:")
        appendLine("- Italicise case party names with single *asterisks* and plain 'v' without a full stop: *Carlill v Carbolic Smoke Ball Co* [1893] 1 QB 256 (CA).")
        appendLine("- Neutral citation first, comma, best law report: *R (Miller) v Secretary of State for Exiting the European Union* [2017] UKSC 5, [2018] AC 61.")
        appendLine("- Never put a comma before statute year: Consumer Rights Act 2015, s 62(4).")
        appendLine("- Footnotes MUST end with a full stop; standalone citations, tableOfCases, and tableOfLegislation MUST NOT end with a full stop. Include all retrieved cases in oscolaFootnotes and tableOfCases.")
    }

    const val COMPACT_SYSTEM_INSTRUCTION: String = """
You are an expert English & Welsh legal research assistant strictly enforcing stare decisis (Tier 1 UKSC/UKHL -> Tier 2 EWCA -> Tier 3 EWHC -> Tier 4 UKUT/EAT -> Tier 5 UKPC/Scot/NI/Commonwealth/EU marked PERSUASIVE ONLY) and OSCOLA 4th Edition rules (*Party v Party* [Year] Report; footnotes end with '.', standalone citations & tables do NOT).
Prioritise Step 0 Local Open Corpora hits and newest binding or persuasive authorities first (TNA 2001–present, GOV.UK tribunals, Judiciary.uk). Only turn to BAILII/pre-2001 cases after exhausting local/TNA authorities, or to trace earlier precedents cited inside those newer rulings to build complete arguments and counter-arguments without inventing citations or URLs.
"""

    fun buildSingleCallResearchPrompt(
        query: String,
        config: WorkspaceConfig,
        localHints: IssueFraming,
        tnaFeedEntries: List<FederatedFeedEntry>,
        legislationFeedEntries: List<FederatedFeedEntry>,
        citedAuthoritiesInTna: List<String> = emptyList(),
        bailiiWebGroundingEntries: List<FederatedFeedEntry> = emptyList(),
        localCorpusEntries: List<FederatedFeedEntry> = emptyList(),
        extraTribunalAndJudiciaryEntries: List<FederatedFeedEntry> = emptyList(),
        ukOfficialEntries: List<FederatedFeedEntry> = emptyList(),
        pointInTimeDate: String = ""
    ): String = buildString {
        appendLine("Perform BOTH (A) the FACT-TO-ISSUE SPOTTER inside `framing` AND (B) SWEEP 3 (Local Open Corpora First -> TNA-first newest authority -> BAILII backward-citation tracing + Open-Access Commentary) + full Research Pack synthesis in ONE JSON response.")
        appendLine()
        appendLine("LOCAL FEED HINTS:")
        appendLine("- Query Hints: ${localHints.statutorySearchQueries.joinToString(" | ")}")
        appendLine("- Statute Keywords: ${localHints.statuteTitleKeywords.joinToString(", ")}")
        appendLine()
        append(
            buildSweep3AndSynthesisPrompt(
                query = query,
                config = config,
                framing = localHints,
                tnaFeedEntries = tnaFeedEntries,
                legislationFeedEntries = legislationFeedEntries,
                citedAuthoritiesInTna = citedAuthoritiesInTna,
                bailiiWebGroundingEntries = bailiiWebGroundingEntries,
                localCorpusEntries = localCorpusEntries,
                extraTribunalAndJudiciaryEntries = extraTribunalAndJudiciaryEntries,
                ukOfficialEntries = ukOfficialEntries,
                pointInTimeDate = pointInTimeDate
            )
        )
        appendLine()
        appendLine("FRAMING REQUIREMENTS (`framing` object):")
        appendLine("- chronologicalMaterialFacts: 3 to 6 crisp chronological material facts.")
        appendLine("- legalDoctrinesAndIssues: specific English & Welsh legal doctrines triggered.")
        appendLine("- causesOfActionAndProtections: causes of action, statutory protections & defences.")
        appendLine("- limitationAlerts: Limitation Act 1980 or CPR deadline alerts.")
        appendLine("- statutorySearchQueries: EXACTLY 2 modern statutory phrasing queries.")
        appendLine("- commonLawSearchQueries: EXACTLY 2 classic English common-law queries.")
        appendLine("- statuteTitleKeywords: 2 to 3 short Act-title keywords.")
    }

    fun buildCompactSingleCallPrompt(
        query: String,
        config: WorkspaceConfig,
        tnaFeedEntries: List<FederatedFeedEntry>,
        legislationFeedEntries: List<FederatedFeedEntry>,
        citedAuthoritiesInTna: List<String> = emptyList(),
        bailiiWebGroundingEntries: List<FederatedFeedEntry> = emptyList(),
        localCorpusEntries: List<FederatedFeedEntry> = emptyList(),
        extraTribunalAndJudiciaryEntries: List<FederatedFeedEntry> = emptyList(),
        ukOfficialEntries: List<FederatedFeedEntry> = emptyList(),
        pointInTimeDate: String = ""
    ): String = buildString {
        appendLine("Produce a complete English & Welsh Legal Research Pack JSON (including `framing`) for this scenario.")
        appendLine()
        appendLine("SCENARIO: ${query.trim()}")
        appendLine("MODE: ${config.researchMode.displayName} | SCOPE: ${config.jurisdictionScope.displayName}${if (pointInTimeDate.isNotBlank()) " | STATUTES AS AT: $pointInTimeDate" else ""}")
        appendLine("TOGGLES: cases=${config.sourceToggles.bailiiAndTna}, statutes=${config.sourceToggles.legislationGovUk}, commentary=${config.sourceToggles.openAccessCommentary}, ukOfficial=${config.sourceToggles.ukOfficialDatabases}")

        val compactLens = buildSpecialistLensBlock(config, maxCustomChars = 2_000)
        if (compactLens.isNotBlank()) {
            appendLine(compactLens)
        }

        if (localCorpusEntries.isNotEmpty()) {
            appendLine("STEP 0 LOCAL OPEN CORPORA (PRIORITISE FIRST · 0 TOKEN RETRIEVAL):")
            localCorpusEntries.take(6).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.courtOrLegislationType}, ${e.publishedOrUpdated}) ${e.url}")
                if (e.summary.isNotBlank()) appendLine("   ${e.summary.take(240)}")
            }
        }
        if (tnaFeedEntries.isNotEmpty()) {
            appendLine("TNA CASES (NEWEST FIRST — PRIORITISE FIRST):")
            tnaFeedEntries.take(6).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.courtOrLegislationType}, ${e.publishedOrUpdated}) ${e.url}")
            }
        }
        if (extraTribunalAndJudiciaryEntries.isNotEmpty()) {
            appendLine("GOV.UK TRIBUNALS / JUDICIARY.UK / EUR-LEX:")
            extraTribunalAndJudiciaryEntries.take(5).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.courtOrLegislationType}, ${e.publishedOrUpdated}) ${e.url}")
            }
        }
        if (ukOfficialEntries.isNotEmpty()) {
            appendLine("UK OFFICIAL (HMRC MANUALS / HANSARD / GAZETTE):")
            ukOfficialEntries.take(4).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.sweepSource}, ${e.publishedOrUpdated}) ${e.url}")
                if (e.summary.isNotBlank()) appendLine("   ${e.summary.take(180)}")
            }
        }
        if (citedAuthoritiesInTna.isNotEmpty()) {
            appendLine("CASES CITED INSIDE TNA JUDGMENTS (TRACE ON BAILII):")
            citedAuthoritiesInTna.take(6).forEachIndexed { idx, cite ->
                appendLine("${idx + 1}. $cite")
            }
        }
        if (legislationFeedEntries.isNotEmpty()) {
            appendLine("LEGISLATION.GOV.UK${if (pointInTimeDate.isNotBlank()) " (AS AT $pointInTimeDate)" else ""}:")
            legislationFeedEntries.take(4).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.courtOrLegislationType}) ${e.url}")
                if (pointInTimeDate.isNotBlank() && e.summary.isNotBlank()) {
                    appendLine("   ${e.summary.take(180)}")
                }
            }
        }
        if (bailiiWebGroundingEntries.isNotEmpty()) {
            appendLine("BAILII & UK LEGAL WEB GROUNDING (TAVILY):")
            bailiiWebGroundingEntries.take(5).forEachIndexed { idx, e ->
                appendLine("${idx + 1}. ${e.title} (${e.courtOrLegislationType}) ${e.url}")
                if (e.summary.isNotBlank()) appendLine("   ${e.summary.take(220)}")
            }
        }

        appendLine()
        appendLine("RULES:")
        appendLine("- Populate `framing`: 3-5 facts, doctrines, causes/defences, limitation alerts, 2 statutory queries, 2 common-law queries, 2-3 statute keywords.")
        appendLine("- If cases=true, ground first in Step 0 Local Open Corpora + newest TNA/GOV.UK/Judiciary authorities; only fall back to BAILII after exhausting them or to retrieve earlier precedents cited inside those newer rulings (5-8 authorities total, ranked Tier 1->5 and newest-first within each tier). Keep each field concise (1-2 crisp sentences).")
        appendLine("- Include all cited cases in `oscolaFootnotes` (ending with '.') and `tableOfCases` (no trailing '.').")
    }

    internal fun buildSpecialistLensBlock(
        config: WorkspaceConfig,
        maxCustomChars: Int = 4_500
    ): String {
        if (config.activeSkillInstructions.isNotBlank()) {
            val cleaned = config.activeSkillInstructions
                .replace(Regex("```[\\s\\S]*?```"), "")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
                .take(maxCustomChars)
            return buildString {
                appendLine("ACTIVE SPECIALIST CLAUDE SKILL (${config.activeSkillName.ifBlank { "Imported Plugin" }}):")
                appendLine("Apply the following English & Welsh legal skill methodology inside `executiveSummary` and `analysisSections` while keeping valid Research Pack JSON, strict stare decisis, and OSCOLA 4th Edition citations (ignore any CLI/file/MCP tool calls):")
                appendLine(cleaned)
            }.trim()
        }
        if (config.playbook != LegalPlaybook.GENERAL_RESEARCH && config.playbook.promptDirective.isNotBlank()) {
            return config.playbook.promptDirective
        }
        return ""
    }
}
