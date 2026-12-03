# English & Welsh Legal Research Workstation — One-Step Build Specification
# Target Platform: Google AI Studio (Build Mode)

## 1. APP OVERVIEW & PURPOSE
Build a responsive, mobile-friendly English and Welsh Legal Research Workstation powered by Gemini with **Google Search Grounding** enabled. The app allows law students and legal practitioners to enter natural-language legal problems or factual scenarios, retrieves verified judgments from BAILII and The National Archives alongside statutes from legislation.gov.uk and open-access legal commentary, ranks every authority strictly according to the English and Welsh doctrine of precedent (*stare decisis*), scores each judgment's ongoing currency, and formats all citations strictly in **OSCOLA (4th Edition)**.

---

## 2. USER INTERFACE & WORKSPACE CONTROLS
Design a clean, high-contrast legal editorial interface (warm off-white background `#FAF9F6`, deep navy headers `#1B2A4A`, crisp serif headings for legal texts, clean sans-serif UI controls) that works seamlessly on mobile and desktop viewports:

1. **Top Disclaimer Banner:** Persistent notice stating: *"AI-assisted legal research tool. Always verify citations, subsequent judicial treatment, and statutory currency against official law reports before relying on them in court or formal academic submissions."*
2. **Workspace Controls (Top Bar / Collapsible Mobile Drawer):**
   - **Research Mode Switcher:**
     - `Law Student Mode`: Outputs a structured **CLEO** (Claim, Law, Evaluation, Outcome) or **IRAC** problem-question breakdown, highlighting dissenting judgments, policy tensions, and essay-ready academic commentary.
     - `Practitioner Mode`: Outputs an executive legal risk assessment, procedural posture, Civil Procedure Rules (CPR) and Limitation Act 1980 alerts, distinguishing factors, and skeleton-argument propositions.
   - **Jurisdiction Scope Filter:**
     - `England & Wales Only (Strict Binding)`
     - `Include Persuasive Authorities (UKPC, Scotland, NI, Commonwealth)`
     - `Devolved Welsh Law Focus (Senedd Acts / Welsh Statutory Instruments)`
   - **Source Toggles:**
     - `BAILII & TNA Case Law` (Default: ON)
     - `Legislation.gov.uk Statutes` (Default: ON)
     - `Open-Access Commentary` (Default: ON)
3. **Query Input Area:**
   - Spacious text area for natural-language legal problems, factual scenarios, or specific questions, with a prominent **"Research Authorities"** button.

---

## 3. FOUR-STAGE RESEARCH & RETRIEVAL PIPELINE
When the user submits a query, execute the following four stages using Gemini with Google Search Grounding enabled:

- **Stage A — Issue & Limitation Framing:** Convert the user's plain-English problem into formal English/Welsh legal issues, causes of action/defences, Limitation Act 1980 deadline alerts, and targeted keyword queries. Display these as visible tags above the results so the user sees how the issue was framed.
- **Stage B — Hierarchical Primary Law Retrieval:** Search `site:bailii.org`, `site:caselaw.nationalarchives.gov.uk`, and `site:legislation.gov.uk`. Strictly sort all retrieved cases from highest binding authority down to persuasive authority.
- **Stage C — Currency & Subsequent Treatment Audit:** For every retrieved case, run a verification check for subsequent judicial treatment (followed, applied, distinguished, doubted, or overruled) and check whether newer legislation has modified or replaced the common law rule.
- **Stage D — Open-Access Commentary Retrieval:** Search reputable open-access legal commentary (barrister chambers briefings, UK Supreme Court Blog, Law Commission reports on `bailii.org`, and university law blogs) analysing those exact judgments.

---

## 4. TABBED OUTPUT SPECIFICATION
Organise the output into five mobile-friendly tabs:

- **Tab 1: Structured Legal Analysis**
  - Presents the full legal analysis tailored to the active mode (`Law Student Mode` = CLEO/IRAC essay & problem analysis; `Practitioner Mode` = Executive Merits, Remedies, Limitation/CPR Flags & Distinguishing Risks). Every legal proposition must cite verified authorities in strict OSCOLA 4th Edition format.
- **Tab 2: Hierarchical Authorities (Ranked)**
  - Case cards sorted strictly by binding force (Tier 1 down to Tier 5). Each card must contain:
    - **Strict OSCOLA 4th Edition Citation** + clickable BAILII/TNA link + one-click **"Copy OSCOLA"** button.
    - **Court Tier Badge** (e.g., `[Tier 1: UKSC — Binding]`, `[Tier 2: EWCA — Binding]`).
    - **Authority & Currency Badge** (`[STRONG AUTHORITY]`, `[CONTEXT-DEPENDENT]`, or `[CAUTION / VERIFY CITATOR]`) with a concise explanation of *why* it remains good law (court rank, decision year, subsequent treatment, statutory alignment).
    - Separate collapsible/clear subsections for **Material Facts**, **Ratio Decidendi** (binding legal principle), and **Notable Obiter Dicta**.
- **Tab 3: Applicable Legislation**
  - Relevant UK Acts of Parliament, Senedd Cymru Acts (`asc`), National Assembly for Wales Acts (`anaw`), and Statutory Instruments formatted in OSCOLA with links to `legislation.gov.uk` and current in-force status notes.
- **Tab 4: Commentary & Law Reform**
  - Practitioner case notes, Law Commission reports, and academic critiques formatted in OSCOLA secondary-source style with links and key takeaways.
- **Tab 5: OSCOLA Footnotes & Tables**
  - Auto-generates three copy-ready blocks:
    1. **Numbered OSCOLA Footnotes** (ending with full stops).
    2. **Alphabetical Table of Cases** (OSCOLA format, no trailing full stops).
    3. **Alphabetical Table of Legislation** (OSCOLA format, no trailing full stops).
  - Include a **"Copy All"** button and **"Download Research Pack (.md)"** button.

---

## 5. SYSTEM INSTRUCTIONS FOR THE GEMINI BACKEND
Embed the following rules directly into the Gemini model's `systemInstruction`:

```text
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

4. ANTI-HALLUCINATION & SOURCE PRIORITY:
- Only cite cases, statutes, paragraph numbers, and URLs verified by Google Search Grounding results. Never invent citations, volume numbers, page numbers, or URLs.
- Prioritise bailii.org and legislation.gov.uk links whenever returned by grounding results.
```
