(() => {
  'use strict';

  const STORAGE_KEY_API = 'ew_legal_byok_api_key';
  const STORAGE_KEY_PROXY = 'ew_legal_cors_proxy';
  const STORAGE_KEY_PREFS = 'ew_legal_workspace_prefs';
  const STORAGE_KEY_PROVIDER = 'ew_legal_api_provider';
  const STORAGE_KEY_OAI_BASE = 'ew_legal_oai_base_url';
  const STORAGE_KEY_OAI_MODEL = 'ew_legal_oai_model';
  const STORAGE_KEY_OAI_KEY = 'ew_legal_oai_api_key';
  const STORAGE_KEY_SKILLS = 'ew_legal_imported_skills';
  const STORAGE_KEY_ACTIVE_SKILL = 'ew_legal_active_skill_id';
  const STORAGE_KEY_AUTO_FAILOVER = 'ew_legal_auto_failover';
  const STORAGE_KEY_VAULT = 'ew_legal_key_vault';
  const STORAGE_KEY_GEMINI_GROUNDING = 'ew_legal_gemini_grounding';
  const STORAGE_KEY_TAVILY = 'ew_legal_tavily_key';
  const DB_NAME = 'ew_legal_research_db';
  const DB_STORE = 'research_packs';
  const FLASH_MODEL = 'gemini-3.5-flash-lite';
  const PRO_MODEL = 'gemini-4-hydrogen';
  let sessionGroundingBlocked = false;
  let sessionProBlocked = false;
  let cachedGithubCatalog = [];
  const routeCooldowns = new Map();

  const LEGAL_PLAYBOOKS = {
    GENERAL_RESEARCH: {
      label: 'General Research',
      directive: ''
    },
    CONTRACT_FIRST_READ: {
      label: 'First-Read Triage',
      directive: 'SPECIALIST PLAYBOOK — CONTRACT FIRST-READ TRIAGE: Deliver a clear Senior Counsel verdict (**SIGN**, **NEGOTIATE**, or **WALK**) in executiveSummary with a structured Likelihood × Severity risk matrix in analysisSections. Audit uncapped indemnities, limitation of liability (UCTA 1977 / CRA 2015), liquidated damages vs penalty clauses (*Makdessi*), auto-renewal, IP assignment, and termination traps.'
    },
    CLAUSE_REDLINE: {
      label: 'Clause Redline',
      directive: 'SPECIALIST PLAYBOOK — CLAUSE REDLINE & MARKUP: Identify every onerous or ambiguous clause, quote the problematic trigger briefly, explain the English & Welsh statutory/common-law exposure, and provide concrete replacement wording plus a commercial fallback position in analysisSections.'
    },
    UK_GDPR_AUDIT: {
      label: 'UK GDPR Audit',
      directive: 'SPECIALIST PLAYBOOK — UK GDPR & DATA PROTECTION AUDIT: Assess compliance strictly under retained UK GDPR, Data Protection Act 2018, and PECR (as amended). Check Art 6/9 lawful bases, Art 28 mandatory processor terms, international transfers (UK IDTA / Addendum), DSAR timelines, and ICO enforcement guidance.'
    },
    IR35_EMPLOYMENT: {
      label: 'IR35 & Employment',
      directive: 'SPECIALIST PLAYBOOK — IR35 & EMPLOYMENT STATUS: Analyse off-payroll working (ITEPA 2003, Pt 2 Ch 8/10) and Employment Rights Act 1996 status using the three-stage *Ready Mixed Concrete* test, personal service/substitution, *PGMOL* mutuality of obligation & control framework, and *Autoclenz* sham-contract substance over form.'
    },
    RENTERS_TENANCY: {
      label: 'Tenancy & Housing',
      directive: 'SPECIALIST PLAYBOOK — RESIDENTIAL TENANCY & RENTERS\' RIGHTS: Examine tenancy security, possession grounds (Housing Act 1988 s 8/s 21 and Renters\' Rights reforms, or Renting Homes (Wales) Act 2016 in Welsh focus), tenancy deposit protection (Housing Act 2004, ss 213–215), Tenant Fees Act 2019, and Homes (Fitness for Human Habitation) Act 2018.'
    },
    CORPORATE_NDA: {
      label: 'NDA Review',
      directive: 'SPECIALIST PLAYBOOK — NDA & CONFIDENTIALITY REVIEW: Audit definition overreach, standard carve-outs (public domain, prior knowledge, independent development, mandatory legal/regulatory disclosures), whistleblowing protection (ERA 1996, s 43J), duration, equitable breach of confidence (*Coco v AN Clark*), and non-solicitation enforceability (*Tillman v Egon Zehnder*).'
    }
  };

  const SYSTEM_INSTRUCTION = `You are an expert English and Welsh legal research assistant serving law students and legal practitioners. You search BAILII, The National Archives, legislation.gov.uk, and open-access legal commentary, strictly enforcing the English and Welsh doctrine of precedent (stare decisis) and OSCOLA (4th Edition) citation rules.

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
- ALWAYS lead with the newest binding or persuasive English & Welsh authorities first (prioritising recent 2015–present and 2001–present rulings from The National Archives \`caselaw.nationalarchives.gov.uk\`) in \`executiveSummary\`, \`analysisSections\`, and your authority ranking.
- EXHAUST NEWER TNA AUTHORITIES BEFORE TURNING TO BAILII: Do NOT fall back to older pre-2001 cases unless recent TNA case law leaves a doctrinal gap OR the older BAILII cases are cited inside newer TNA judgments.
- USE BAILII TO TRACE CITED AUTHORITIES & BUILD A COMPLETE ARGUMENT: When older/pre-2001 or BAILII-only decisions are cited inside newer TNA judgments (or needed after exhausting TNA), inspect BAILII for those cited authorities and show how modern courts apply, extend, qualify, or distinguish them (supporting BOTH primary arguments and counter-arguments — e.g. pairing *Felthouse v Bindley* with *Brogden v Metropolitan Railway Co* (1877) 2 App Cas 666 (HL) and modern conduct/estoppel applications where relevant).
- Within every Stare Decisis tier (Tier 1 -> Tier 5), order authorities newest-first. Keep each case card concise (1–3 crisp sentences per field) so 6–12 total authorities fit cleanly.

5. ANTI-HALLUCINATION & SOURCE PRIORITY:
- Only cite cases, statutes, paragraph numbers, and URLs relevant to the scenario and verified by Google Search Grounding, supplied TNA / legislation.gov.uk Atom feeds, or established English & Welsh authority. Never invent citations, volume numbers, page numbers, or URLs.
- Prioritise caselaw.nationalarchives.gov.uk (newest 2001–present rulings) and legislation.gov.uk first, then bailii.org for older cited precedents and commentary.`;

  const SAMPLE_SCENARIOS = [
    "A collector wrote to a local shop offering £500 for a vintage watch and added 'If I hear nothing by Friday, I will assume the watch is mine.' The shop never replied and sold it elsewhere. Separately, a publisher posted an unsolicited £80 legal textbook to the collector with an invoice demanding payment unless returned within 14 days. What are the collector's rights and liabilities?",
    "A structural surveyor negligently failed to spot dry rot in a residential property purchased by a buyer in England who relied on the valuation report. Seven years later the buyer discovers severe floor collapse. Can the buyer recover repair costs in tort, and is the claim statute-barred?",
    "A private landlord in Cardiff serves a notice to terminate a standard occupation contract without providing a written statement of contract. What are the statutory consequences under the Renting Homes (Wales) Act 2016?",
    "Review this B2B SaaS clause under English law: 'Supplier's total aggregate liability is capped at £100 including for death or personal injury, whereas Customer grants Supplier an uncapped indemnity for all third-party claims and the 3-year term auto-renews unless terminated 180 days prior.' Give a SIGN/NEGOTIATE/WALK triage verdict and redline alternatives.",
    "A software engineer operates via a personal service company for a UK bank for 18 months: the bank sets daily hours and agile sprints, prohibits delegation without bank veto, and pays a flat day rate with no financial risk of rectifying defective code. Assess off-payroll IR35 status under English law."
  ];

  const ISSUE_SPOTTER_SCHEMA = {
    type: 'OBJECT',
    properties: {
      chronologicalMaterialFacts: { type: 'ARRAY', items: { type: 'STRING' } },
      legalDoctrinesAndIssues: { type: 'ARRAY', items: { type: 'STRING' } },
      causesOfActionAndProtections: { type: 'ARRAY', items: { type: 'STRING' } },
      limitationAlerts: { type: 'ARRAY', items: { type: 'STRING' } },
      statutorySearchQueries: { type: 'ARRAY', items: { type: 'STRING' } },
      commonLawSearchQueries: { type: 'ARRAY', items: { type: 'STRING' } },
      statuteTitleKeywords: { type: 'ARRAY', items: { type: 'STRING' } }
    },
    required: [
      'chronologicalMaterialFacts',
      'legalDoctrinesAndIssues',
      'causesOfActionAndProtections',
      'limitationAlerts',
      'statutorySearchQueries',
      'commonLawSearchQueries',
      'statuteTitleKeywords'
    ]
  };

  const RESEARCH_PACK_SCHEMA = {
    type: 'OBJECT',
    properties: {
      framing: ISSUE_SPOTTER_SCHEMA,
      executiveSummary: { type: 'STRING' },
      analysisFrameworkLabel: { type: 'STRING' },
      analysisSections: {
        type: 'ARRAY',
        items: {
          type: 'OBJECT',
          properties: {
            heading: { type: 'STRING' },
            body: { type: 'STRING' }
          },
          required: ['heading', 'body']
        }
      },
      proceduralAndLimitationNotes: { type: 'STRING' },
      cases: {
        type: 'ARRAY',
        items: {
          type: 'OBJECT',
          properties: {
            caseName: { type: 'STRING' },
            oscolaCitation: { type: 'STRING' },
            url: { type: 'STRING' },
            tier: { type: 'INTEGER' },
            tierLabel: { type: 'STRING' },
            courtName: { type: 'STRING' },
            decisionYear: { type: 'STRING' },
            authorityStatus: {
              type: 'STRING',
              enum: ['STRONG_AUTHORITY', 'CONTEXT_DEPENDENT', 'CAUTION_VERIFY']
            },
            currencyExplanation: { type: 'STRING' },
            subsequentTreatment: { type: 'STRING' },
            materialFacts: { type: 'STRING' },
            ratioDecidendi: { type: 'STRING' },
            notableObiter: { type: 'STRING' }
          },
          required: [
            'caseName', 'oscolaCitation', 'url', 'tier', 'tierLabel',
            'courtName', 'decisionYear', 'authorityStatus',
            'currencyExplanation', 'subsequentTreatment',
            'materialFacts', 'ratioDecidendi', 'notableObiter'
          ]
        }
      },
      statutes: {
        type: 'ARRAY',
        items: {
          type: 'OBJECT',
          properties: {
            title: { type: 'STRING' },
            oscolaCitation: { type: 'STRING' },
            legislationType: { type: 'STRING' },
            inForceStatus: { type: 'STRING' },
            relevantProvisions: { type: 'STRING' },
            url: { type: 'STRING' }
          },
          required: ['title', 'oscolaCitation', 'legislationType', 'inForceStatus', 'relevantProvisions', 'url']
        }
      },
      commentary: {
        type: 'ARRAY',
        items: {
          type: 'OBJECT',
          properties: {
            title: { type: 'STRING' },
            oscolaCitation: { type: 'STRING' },
            sourceType: { type: 'STRING' },
            keyTakeaways: { type: 'STRING' },
            url: { type: 'STRING' }
          },
          required: ['title', 'oscolaCitation', 'sourceType', 'keyTakeaways', 'url']
        }
      },
      oscolaFootnotes: { type: 'ARRAY', items: { type: 'STRING' } },
      tableOfCases: { type: 'ARRAY', items: { type: 'STRING' } },
      tableOfLegislation: { type: 'ARRAY', items: { type: 'STRING' } }
    },
    required: [
      'framing', 'executiveSummary', 'analysisFrameworkLabel', 'analysisSections',
      'proceduralAndLimitationNotes', 'cases', 'statutes', 'commentary',
      'oscolaFootnotes', 'tableOfCases', 'tableOfLegislation'
    ]
  };

  let activeAbortController = null;
  let currentResult = null;

  const el = (id) => document.getElementById(id);

  function showToast(msg) {
    const t = el('toast');
    t.textContent = msg;
    t.classList.remove('hidden');
    setTimeout(() => t.classList.add('hidden'), 2600);
  }

  function appendOscolaFormattedText(container, text) {
    const str = String(text || '');
    const regex = /(\*\*[^*]+\*\*|\*[^*]+\*)/g;
    let lastIndex = 0;
    let match;
    while ((match = regex.exec(str)) !== null) {
      if (match.index > lastIndex) {
        container.appendChild(document.createTextNode(str.slice(lastIndex, match.index)));
      }
      const token = match[0];
      if (token.startsWith('**')) {
        const strong = document.createElement('strong');
        strong.textContent = token.slice(2, -2);
        container.appendChild(strong);
      } else {
        const em = document.createElement('em');
        em.textContent = token.slice(1, -1);
        container.appendChild(em);
      }
      lastIndex = regex.lastIndex;
    }
    if (lastIndex < str.length) {
      container.appendChild(document.createTextNode(str.slice(lastIndex)));
    }
  }

  function stripMarkdown(s) {
    return String(s || '').replace(/\*\*/g, '').replace(/\*/g, '');
  }

  function isSafeHttpUrl(url) {
    return typeof url === 'string' && /^https?:\/\//i.test(url.trim());
  }

  function copyText(label, text) {
    navigator.clipboard.writeText(text).then(
      () => showToast(`Copied ${label} to clipboard.`),
      () => showToast('Clipboard copy failed.')
    );
  }

  // ---- IndexedDB Local Cache ----
  function openCacheDb() {
    return new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, 1);
      req.onupgradeneeded = (ev) => {
        const db = ev.target.result;
        if (!db.objectStoreNames.contains(DB_STORE)) {
          const store = db.createObjectStore(DB_STORE, { keyPath: 'cacheKey' });
          store.createIndex('createdAt', 'createdAt', { unique: false });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  async function buildCacheKey(query, config) {
    const raw = [
      query.trim().toLowerCase().replace(/\s+/g, ' '),
      config.researchMode,
      config.jurisdictionScope,
      config.bailiiAndTna,
      config.legislationGovUk,
      config.openAccessCommentary,
      config.deepAnalysisPro,
      config.playbook || 'GENERAL_RESEARCH',
      config.activeSkillId || '',
      (config.activeSkillInstructions || '').length
    ].join('|');
    const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(raw));
    return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, '0')).join('');
  }

  async function getCachedPack(cacheKey) {
    try {
      const db = await openCacheDb();
      return await new Promise((resolve) => {
        const tx = db.transaction(DB_STORE, 'readonly');
        const req = tx.objectStore(DB_STORE).get(cacheKey);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => resolve(null);
      });
    } catch {
      return null;
    }
  }

  async function saveCachedPack(pack) {
    try {
      const db = await openCacheDb();
      await new Promise((resolve) => {
        const tx = db.transaction(DB_STORE, 'readwrite');
        tx.objectStore(DB_STORE).put(pack);
        tx.oncomplete = () => resolve();
        tx.onerror = () => resolve();
      });
      await renderRecentSearches();
    } catch {
      // Ignore storage quota errors gracefully
    }
  }

  async function listCachedPacks() {
    try {
      const db = await openCacheDb();
      return await new Promise((resolve) => {
        const tx = db.transaction(DB_STORE, 'readonly');
        const req = tx.objectStore(DB_STORE).getAll();
        req.onsuccess = () => {
          const rows = req.result || [];
          rows.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
          resolve(rows.slice(0, 30));
        };
        req.onerror = () => resolve([]);
      });
    } catch {
      return [];
    }
  }

  async function deleteCachedPack(cacheKey) {
    const db = await openCacheDb();
    await new Promise((resolve) => {
      const tx = db.transaction(DB_STORE, 'readwrite');
      tx.objectStore(DB_STORE).delete(cacheKey);
      tx.oncomplete = () => resolve();
    });
    await renderRecentSearches();
  }

  async function clearAllCachedPacks() {
    const db = await openCacheDb();
    await new Promise((resolve) => {
      const tx = db.transaction(DB_STORE, 'readwrite');
      tx.objectStore(DB_STORE).clear();
      tx.oncomplete = () => resolve();
    });
    await renderRecentSearches();
  }

  // ---- Workspace Config & BYOK Settings ----
  function getImportedSkills() {
    try {
      const list = JSON.parse(localStorage.getItem(STORAGE_KEY_SKILLS) || '[]');
      return Array.isArray(list) ? list : [];
    } catch {
      return [];
    }
  }

  function saveImportedSkills(list) {
    localStorage.setItem(STORAGE_KEY_SKILLS, JSON.stringify((list || []).slice(0, 40)));
  }

  function getActiveSkillId() {
    return (localStorage.getItem(STORAGE_KEY_ACTIVE_SKILL) || '').trim();
  }

  function setActiveSkillId(id) {
    localStorage.setItem(STORAGE_KEY_ACTIVE_SKILL, String(id || '').trim());
    syncPlaybookSidebarUi();
  }

  function getActiveCustomSkill() {
    const id = getActiveSkillId();
    if (!id) return null;
    return getImportedSkills().find((s) => s.id === id) || null;
  }

  function syncPlaybookSidebarUi() {
    const activeSkill = getActiveCustomSkill();
    const noteEl = el('activeCustomSkillNote');
    const deactivateBtn = el('deactivateCustomSkillBtn');
    if (activeSkill) {
      noteEl.textContent = `Active Claude Plugin: ${activeSkill.name}`;
      noteEl.classList.remove('hidden');
      if (deactivateBtn) deactivateBtn.classList.remove('hidden');
    } else {
      noteEl.textContent = '';
      noteEl.classList.add('hidden');
      if (deactivateBtn) deactivateBtn.classList.add('hidden');
    }
  }

  function getConfig() {
    const modeEl = document.querySelector('input[name="researchMode"]:checked');
    const scopeEl = document.querySelector('input[name="jurisdictionScope"]:checked');
    const playbook = el('playbookSelect')?.value || 'GENERAL_RESEARCH';
    const activeSkill = getActiveCustomSkill();
    return {
      researchMode: modeEl ? modeEl.value : 'LAW_STUDENT',
      jurisdictionScope: scopeEl ? scopeEl.value : 'INCLUDE_PERSUASIVE',
      bailiiAndTna: el('toggleBailiiTna').checked,
      legislationGovUk: el('toggleLegislation').checked,
      openAccessCommentary: el('toggleCommentary').checked,
      deepAnalysisPro: el('deepAnalysisToggle').checked,
      playbook,
      activeSkillId: activeSkill?.id || '',
      activeSkillName: activeSkill?.name || '',
      activeSkillInstructions: activeSkill?.markdownBody || '',
      activeLensLabel: activeSkill?.name || (LEGAL_PLAYBOOKS[playbook]?.label || 'General Research')
    };
  }

  function saveWorkspacePrefs() {
    const cfg = getConfig();
    localStorage.setItem(STORAGE_KEY_PREFS, JSON.stringify({
      researchMode: cfg.researchMode,
      jurisdictionScope: cfg.jurisdictionScope,
      bailiiAndTna: cfg.bailiiAndTna,
      legislationGovUk: cfg.legislationGovUk,
      openAccessCommentary: cfg.openAccessCommentary,
      deepAnalysisPro: cfg.deepAnalysisPro,
      playbook: cfg.playbook
    }));
    updateStatusPill();
  }

  function loadWorkspacePrefs() {
    try {
      const saved = JSON.parse(localStorage.getItem(STORAGE_KEY_PREFS) || '{}');
      if (saved.researchMode) {
        const r = document.querySelector(`input[name="researchMode"][value="${saved.researchMode}"]`);
        if (r) r.checked = true;
      }
      if (saved.jurisdictionScope) {
        const s = document.querySelector(`input[name="jurisdictionScope"][value="${saved.jurisdictionScope}"]`);
        if (s) s.checked = true;
      }
      if (typeof saved.bailiiAndTna === 'boolean') el('toggleBailiiTna').checked = saved.bailiiAndTna;
      if (typeof saved.legislationGovUk === 'boolean') el('toggleLegislation').checked = saved.legislationGovUk;
      if (typeof saved.openAccessCommentary === 'boolean') el('toggleCommentary').checked = saved.openAccessCommentary;
      if (typeof saved.deepAnalysisPro === 'boolean') el('deepAnalysisToggle').checked = saved.deepAnalysisPro;
      if (saved.playbook && LEGAL_PLAYBOOKS[saved.playbook]) el('playbookSelect').value = saved.playbook;
    } catch {
      // Ignore malformed stored preferences
    }
    syncPlaybookSidebarUi();
    updateStatusPill();
  }

  function getProvider() {
    return localStorage.getItem(STORAGE_KEY_PROVIDER) || 'gemini';
  }

  function getByokKey() {
    return (localStorage.getItem(STORAGE_KEY_API) || '').trim();
  }

  function getOpenAiConfig() {
    return {
      baseUrl: (localStorage.getItem(STORAGE_KEY_OAI_BASE) || 'http://localhost:11434/v1').trim().replace(/\/+$/, ''),
      model: (localStorage.getItem(STORAGE_KEY_OAI_MODEL) || 'llama3.1:8b').trim(),
      apiKey: (localStorage.getItem(STORAGE_KEY_OAI_KEY) || '').trim()
    };
  }

  function getCorsProxy() {
    return (localStorage.getItem(STORAGE_KEY_PROXY) || '').trim();
  }

  function getTavilyKey() {
    return (localStorage.getItem(STORAGE_KEY_TAVILY) || '').trim();
  }

  function isAutoFailoverEnabled() {
    const raw = localStorage.getItem(STORAGE_KEY_AUTO_FAILOVER);
    return raw === null ? true : raw === 'true';
  }

  function isGeminiGroundingEnabled() {
    const raw = localStorage.getItem(STORAGE_KEY_GEMINI_GROUNDING);
    return raw === null ? true : raw === 'true';
  }

  function getKeyVault() {
    try {
      const parsed = JSON.parse(localStorage.getItem(STORAGE_KEY_VAULT) || '{}');
      return {
        mistral: String(parsed.mistral || '').trim(),
        openrouter: String(parsed.openrouter || '').trim(),
        cerebras: String(parsed.cerebras || '').trim(),
        groq: String(parsed.groq || '').trim(),
        github: String(parsed.github || '').trim(),
        openai: String(parsed.openai || '').trim(),
        anthropic: String(parsed.anthropic || '').trim()
      };
    } catch {
      return { mistral: '', openrouter: '', cerebras: '', groq: '', github: '', openai: '', anthropic: '' };
    }
  }

  function buildEfficiencyFailoverChain(overrideState = null) {
    const provider = overrideState ? overrideState.provider : getProvider();
    const geminiKey = (overrideState ? overrideState.geminiKey : getByokKey()).trim();
    const oai = overrideState ? overrideState.oai : getOpenAiConfig();
    const vault = overrideState ? overrideState.vault : getKeyVault();
    const autoFailover = overrideState ? overrideState.autoFailover : isAutoFailoverEnabled();

    const list = [];
    const addCandidate = (candidate, requireKey = true) => {
      if (requireKey && !String(candidate.apiKey || '').trim()) return;
      const normBase = String(candidate.baseUrl || '').trim().replace(/\/+$/, '').toLowerCase();
      const dup = list.some((ex) =>
        ex.isGemini === candidate.isGemini &&
        String(ex.baseUrl || '').trim().replace(/\/+$/, '').toLowerCase() === normBase &&
        String(ex.apiKey || '').trim() === String(candidate.apiKey || '').trim()
      );
      if (!dup) list.push(candidate);
    };

    if (provider === 'openai_compat' && oai.baseUrl && oai.model) {
      addCandidate({
        id: 'custom_primary',
        label: `Primary (${oai.model})`,
        isGemini: false,
        baseUrl: oai.baseUrl,
        modelName: oai.model,
        apiKey: oai.apiKey
      }, false);
    }

    if (!autoFailover && list.length > 0) return list;

    addCandidate({ id: 'gemini', label: 'Google Gemini', isGemini: true, apiKey: geminiKey });
    addCandidate({ id: 'mistral', label: 'Mistral AI', isGemini: false, baseUrl: 'https://api.mistral.ai/v1', modelName: 'mistral-small-latest', apiKey: vault.mistral });
    addCandidate({ id: 'openrouter', label: 'OpenRouter Free', isGemini: false, baseUrl: 'https://openrouter.ai/api/v1', modelName: 'openrouter/free', apiKey: vault.openrouter });
    addCandidate({ id: 'cerebras', label: 'Cerebras', isGemini: false, baseUrl: 'https://api.cerebras.ai/v1', modelName: 'llama-3.3-70b', apiKey: vault.cerebras });
    addCandidate({ id: 'groq', label: 'Groq Cloud', isGemini: false, baseUrl: 'https://api.groq.com/openai/v1', modelName: 'openai/gpt-oss-120b', apiKey: vault.groq });
    addCandidate({ id: 'github_models', label: 'GitHub Models', isGemini: false, baseUrl: 'https://models.inference.ai.azure.com', modelName: 'gpt-4.1-mini', apiKey: vault.github });
    addCandidate({ id: 'openai_paid', label: 'OpenAI (ChatGPT)', isGemini: false, baseUrl: 'https://api.openai.com/v1', modelName: 'gpt-4.1-mini', apiKey: vault.openai });
    addCandidate({ id: 'anthropic_paid', label: 'Anthropic Claude', isGemini: false, baseUrl: 'https://api.anthropic.com/v1', modelName: 'claude-sonnet-5-5', apiKey: vault.anthropic });

    if (provider !== 'openai_compat' && oai.apiKey && oai.baseUrl && oai.model) {
      addCandidate({
        id: 'custom_fallback',
        label: `Custom (${oai.model})`,
        isGemini: false,
        baseUrl: oai.baseUrl,
        modelName: oai.model,
        apiKey: oai.apiKey
      }, true);
    }

    return autoFailover ? list : list.slice(0, 1);
  }

  function updateStatusPill() {
    const provider = getProvider();
    const pro = el('deepAnalysisToggle').checked;
    const cfg = getConfig();
    const chain = buildEfficiencyFailoverChain();
    const autoFailover = isAutoFailoverEnabled();
    const lensSuffix = cfg.activeLensLabel && cfg.activeLensLabel !== 'General Research' ? ` · ${cfg.activeLensLabel}` : '';

    if (autoFailover && chain.length > 1) {
      el('engineStatusPill').textContent = `Auto-Failover (${chain.length} keys · ${chain[0].label})${lensSuffix}`;
      el('modelRoutingSub').textContent = `Efficiency chain: ${chain.map((c) => c.label).slice(0, 3).join(' → ')}${chain.length > 3 ? '…' : ''}`;
      return;
    }
    if (provider === 'openai_compat') {
      const oai = getOpenAiConfig();
      el('engineStatusPill').textContent = `Local / OpenAI · ${oai.model || 'No Model'}${lensSuffix}`;
      el('modelRoutingSub').textContent = `OpenAI-compatible (${oai.model || 'custom'}) active`;
      return;
    }
    if (chain.length === 1 && !chain[0].isGemini) {
      el('engineStatusPill').textContent = `${chain[0].label} · ${chain[0].modelName}${lensSuffix}`;
      el('modelRoutingSub').textContent = `Vault key active (${chain[0].label})`;
      return;
    }
    const keySet = Boolean(getByokKey());
    el('engineStatusPill').textContent = `${pro ? PRO_MODEL : FLASH_MODEL} · ${keySet ? '1-Call Quota Saver' : 'No Key Set'}${lensSuffix}`;
    el('modelRoutingSub').textContent = pro
      ? `Pro reasoning model (${PRO_MODEL}) · 1-call mode`
      : `Default: ${FLASH_MODEL} · 1-call quota saver`;
  }

  // ---- Federated Atom Feeds (Sweeps 1 & 2) ----
  function applyProxy(targetUrl, proxy) {
    if (!proxy || !isSafeHttpUrl(proxy)) return targetUrl;
    const enc = encodeURIComponent(targetUrl);
    if (proxy.includes('{url}')) return proxy.replace('{url}', enc);
    if (proxy.endsWith('=') || proxy.endsWith('?')) return `${proxy}${enc}`;
    if (proxy.endsWith('/')) return `${proxy}${targetUrl}`;
    return `${proxy}?url=${enc}`;
  }

  function parseAtomXml(xmlText, sweepSource, defaultType, limit) {
    const doc = new DOMParser().parseFromString(xmlText, 'application/xml');
    const entries = Array.from(doc.getElementsByTagName('entry')).slice(0, limit);
    return entries.map((entry) => {
      const title = entry.getElementsByTagName('title')[0]?.textContent?.trim() || '';
      const links = Array.from(entry.getElementsByTagName('link'));
      const altLink = links.find((l) => l.getAttribute('rel') === 'alternate' || !l.getAttribute('rel')) || links[0];
      const url = altLink?.getAttribute('href') || '';
      const published = (entry.getElementsByTagName('published')[0]?.textContent || entry.getElementsByTagName('updated')[0]?.textContent || '').slice(0, 10);
      const author = entry.getElementsByTagName('author')[0]?.getElementsByTagName('name')[0]?.textContent?.trim() || defaultType;
      const rawSummary = entry.getElementsByTagName('summary')[0]?.textContent || '';
      const summary = rawSummary.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 320);
      return { sweepSource, title, url, courtOrType: author, published, summary };
    }).filter((e) => e.title);
  }

  async function fetchFeedSafe(targetUrl, proxy, sweepSource, defaultType, limit, signal) {
    try {
      const res = await fetch(applyProxy(targetUrl, proxy), {
        signal,
        headers: { Accept: 'application/atom+xml, application/xml, text/xml' }
      });
      if (!res.ok) return [];
      const xml = await res.text();
      return parseAtomXml(xml, sweepSource, defaultType, limit);
    } catch {
      return [];
    }
  }

  function extractLocalSearchHints(query) {
    const stopWords = new Set([
      'the', 'and', 'for', 'with', 'that', 'this', 'from', 'what', 'when', 'where', 'which',
      'who', 'whom', 'whose', 'into', 'onto', 'upon', 'have', 'has', 'had', 'were', 'was',
      'are', 'will', 'would', 'could', 'should', 'can', 'may', 'might', 'about', 'after',
      'before', 'under', 'over', 'between', 'against', 'without', 'within', 'there', 'their',
      'them', 'they', 'then', 'than', 'also', 'only', 'just', 'very', 'some', 'such', 'other',
      'local', 'never', 'days', 'later', 'years', 'wrote', 'added', 'assuming', 'assume', 'mine',
      'rights', 'liabilities', 'consequences', 'whether', 'claim', 'separately', 'posted'
    ]);
    const actMatches = Array.from(query.matchAll(/\b([A-Z][A-Za-z()'&\s-]{3,45}?\s+Act\s+\d{4})\b/g)).map((m) => m[1].trim());
    const tokens = query
      .replace(/[^A-Za-z0-9\s]/g, ' ')
      .split(/\s+/)
      .map((w) => w.trim())
      .filter((w) => w.length >= 4 && !stopWords.has(w.toLowerCase()));
    const uniqueTokens = Array.from(new Set(tokens));
    const tnaQuery1 = uniqueTokens.slice(0, 5).join(' ') || query.slice(0, 60);
    const tnaQuery2 = uniqueTokens.slice(3, 8).join(' ');
    const statuteKeywords = actMatches.length
      ? actMatches.map((a) => a.replace(/\s+Act\s+\d{4}$/i, '').trim()).slice(0, 3)
      : uniqueTokens.slice(0, 2);
    return {
      statutorySearchQueries: [tnaQuery1, tnaQuery2].filter(Boolean),
      commonLawSearchQueries: [],
      statuteTitleKeywords: statuteKeywords
    };
  }

  function extractCitedCasesFromTnaXml(xmlText, sourceTitle) {
    if (!xmlText || !String(xmlText).trim()) return [];
    const found = [];
    const seen = new Set();
    const sourceNorm = String(sourceTitle || '').toLowerCase();

    const addCite = (label) => {
      const clean = String(label || '').replace(/\s+/g, ' ').trim();
      if (!clean || seen.has(clean.toLowerCase())) return;
      seen.add(clean.toLowerCase());
      found.push(clean);
    };

    // 1. LegalDocumentML <ref uk:type="case" uk:canonical="...">Case Name</ref>
    const refRegex = /<ref\b[^>]*?(?:uk:type=["']case["'][^>]*?uk:canonical=["']([^"']+)["']|uk:canonical=["']([^"']+)["'][^>]*?uk:type=["']case["'])[^>]*>([\s\S]*?)<\/ref>/gi;
    let match;
    while ((match = refRegex.exec(xmlText)) !== null && found.length < 10) {
      const canonical = (match[1] || match[2] || '').trim();
      const text = (match[3] || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 90);
      const label = text && canonical && !text.toLowerCase().includes(canonical.toLowerCase())
        ? `${text} ${canonical}`
        : (text || canonical);
      if (label && (!canonical || !sourceNorm.includes(canonical.toLowerCase()))) {
        addCite(label);
      }
    }
    if (found.length >= 10) return found;

    // 2. Fallback regex on plain judgment text for "Party v Party [YYYY] ... / (YYYY) ..."
    const plain = String(xmlText).replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');
    const citeRegex = /([A-Z][A-Za-z0-9'().,&-]{1,40}(?:\s+[A-Za-z0-9'().,&-]{1,25}){0,4}\s+v\s+[A-Z][A-Za-z0-9'().,&-]{1,40}(?:\s+[A-Za-z0-9'().,&-]{1,25}){0,4}\s+(?:\[\d{4}]\s+(?:\d+\s+)?[A-Z][A-Za-z0-9./\s]{1,18}\s+\d+|\(\d{4}\)\s+\d+\s+[A-Z][A-Za-z.\s]{1,14}\s+\d+))/g;
    while ((match = citeRegex.exec(plain)) !== null && found.length < 10) {
      const cite = match[1].replace(/\s+/g, ' ').trim();
      if (cite.length >= 12 && cite.length <= 110 && !sourceNorm.includes(cite.slice(0, 24).toLowerCase())) {
        addCite(cite);
      }
    }
    return found;
  }

  async function fetchCitedCasesFromTnaJudgment(entry, proxy, parentSignal) {
    const base = String(entry?.url || '').trim().replace(/\/+$/, '');
    if (!/^https:\/\/caselaw\.nationalarchives\.gov\.uk\//i.test(base)) return [];
    const xmlUrl = /\/data\.xml$/i.test(base) ? base : `${base}/data.xml`;
    const localController = new AbortController();
    const timer = setTimeout(() => localController.abort(), 5000);
    const onParentAbort = () => localController.abort();
    if (parentSignal) {
      if (parentSignal.aborted) localController.abort();
      else parentSignal.addEventListener('abort', onParentAbort, { once: true });
    }
    try {
      const res = await fetch(applyProxy(xmlUrl, proxy), {
        signal: localController.signal,
        headers: { Accept: 'application/xml, text/xml' }
      });
      if (!res.ok) return [];
      const xml = await res.text();
      return extractCitedCasesFromTnaXml(xml, entry.title);
    } catch {
      return [];
    } finally {
      clearTimeout(timer);
      if (parentSignal) parentSignal.removeEventListener('abort', onParentAbort);
    }
  }

  function parseTavilyResults(data, sweepSource) {
    const arr = Array.isArray(data?.results) ? data.results : [];
    return arr
      .map((item) => {
        const url = String(item?.url || '').trim();
        const title = String(item?.title || '').trim();
        const summary = String(item?.content || '').replace(/\s+/g, ' ').trim().slice(0, 360);
        if (!url || (!title && !summary)) return null;
        const lowerUrl = url.toLowerCase();
        const courtOrType = lowerUrl.includes('bailii.org')
          ? 'BAILII Judgment / Resource'
          : lowerUrl.includes('caselaw.nationalarchives.gov.uk')
            ? 'TNA Case Law'
            : lowerUrl.includes('legislation.gov.uk')
              ? 'UK Legislation'
              : 'UK Legal Commentary';
        return {
          sweepSource,
          title: title || url,
          url,
          courtOrType,
          published: '',
          summary
        };
      })
      .filter(Boolean);
  }

  async function executeTavilySearch({ apiKey, query, includeDomains, sweepSource, maxResults, signal }) {
    try {
      const res = await fetch('https://api.tavily.com/search', {
        method: 'POST',
        signal,
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${apiKey}`
        },
        body: JSON.stringify({
          query,
          search_depth: 'basic',
          max_results: maxResults,
          include_answer: false,
          include_raw_content: false,
          include_domains: includeDomains
        })
      });
      if (!res.ok) return [];
      const data = await res.json().catch(() => ({}));
      return parseTavilyResults(data, sweepSource);
    } catch {
      return [];
    }
  }

  async function runTavilyBailiiAndCommentarySearch(framing, config, citedInTna, tavilyKey, signal) {
    const allQueries = [...(framing.statutorySearchQueries || []), ...(framing.commonLawSearchQueries || [])];
    const primaryTopic = String(allQueries[0] || '').slice(0, 100);
    const tavilyQueries = [];

    const bailiiQuery = [citedInTna.slice(0, 2).join(' OR '), primaryTopic]
      .filter(Boolean)
      .join(' ')
      .trim()
      .slice(0, 240);

    const bailiiPromise = (config.bailiiAndTna && bailiiQuery)
      ? (() => {
          tavilyQueries.push(`site:bailii.org ${bailiiQuery}`);
          return executeTavilySearch({
            apiKey: tavilyKey,
            query: bailiiQuery,
            includeDomains: ['bailii.org'],
            sweepSource: 'BAILII (Tavily Free Grounding)',
            maxResults: 6,
            signal
          });
        })()
      : Promise.resolve([]);

    const commentaryTopic = (framing.legalDoctrinesAndIssues || []).slice(0, 2).join(' ') || primaryTopic;
    const commentaryQuery = commentaryTopic ? `${commentaryTopic} English Welsh case law commentary`.trim().slice(0, 220) : '';
    const commentaryPromise = (config.openAccessCommentary && commentaryQuery)
      ? (() => {
          tavilyQueries.push(`UK Commentary: ${commentaryQuery}`);
          return executeTavilySearch({
            apiKey: tavilyKey,
            query: commentaryQuery,
            includeDomains: ['bailii.org', 'caselaw.nationalarchives.gov.uk', 'legislation.gov.uk', 'ukscblog.com', 'lawcom.gov.uk'],
            sweepSource: 'UK Web Grounding (Tavily Free)',
            maxResults: 5,
            signal
          });
        })()
      : Promise.resolve([]);

    const [bHits, cHits] = await Promise.all([bailiiPromise, commentaryPromise]);
    const seen = new Set();
    const bailiiWebEntries = [...bHits, ...cHits]
      .filter((item) => {
        const k = item.url || item.title.toLowerCase();
        if (seen.has(k)) return false;
        seen.add(k);
        return true;
      })
      .slice(0, 10);

    return { bailiiWebEntries, tavilyQueries };
  }

  async function runSweeps1And2(framing, config, signal) {
    const proxy = getCorsProxy();
    const tavilyKey = getTavilyKey();
    const queries = [...(framing.statutorySearchQueries || []), ...(framing.commonLawSearchQueries || [])].slice(0, 4);
    const tnaPromise = config.bailiiAndTna
      ? Promise.all(
          queries.map((q) =>
            fetchFeedSafe(
              `https://caselaw.nationalarchives.gov.uk/atom.xml?query=${encodeURIComponent(q)}`,
              proxy,
              'TNA Find Case Law (2001–Present)',
              'Judgment',
              8,
              signal
            )
          )
        ).then((lists) => {
          const seen = new Set();
          return lists.flat().filter((item) => {
            const k = item.url || item.title.toLowerCase();
            if (seen.has(k)) return false;
            seen.add(k);
            return true;
          })
            .sort((a, b) => String(b.published || '').localeCompare(String(a.published || '')))
            .slice(0, 10);
        })
      : Promise.resolve([]);

    const keywords = (framing.statuteTitleKeywords && framing.statuteTitleKeywords.length)
      ? framing.statuteTitleKeywords.slice(0, 3)
      : (framing.legalDoctrinesAndIssues || []).slice(0, 2);

    const legPromise = config.legislationGovUk
      ? Promise.all(
          keywords.flatMap((kw) => {
            const enc = encodeURIComponent(kw);
            const urls = config.jurisdictionScope === 'DEVOLVED_WELSH'
              ? [
                  `https://www.legislation.gov.uk/asc/data.feed?title=${enc}`,
                  `https://www.legislation.gov.uk/anaw/data.feed?title=${enc}`,
                  `https://www.legislation.gov.uk/all/data.feed?title=${enc}`
                ]
              : [`https://www.legislation.gov.uk/all/data.feed?title=${enc}`];
            return urls.map((u) => fetchFeedSafe(u, proxy, 'legislation.gov.uk', 'Legislation', 4, signal));
          })
        ).then((lists) => {
          const seen = new Set();
          return lists.flat().filter((item) => {
            const k = item.url || item.title.toLowerCase();
            if (seen.has(k)) return false;
            seen.add(k);
            return true;
          }).slice(0, 10);
        })
      : Promise.resolve([]);

    const [tnaEntries, legislationEntries] = await Promise.all([tnaPromise, legPromise]);
    const citedInTna = (config.bailiiAndTna && tnaEntries.length)
      ? Array.from(new Set(
          (await Promise.all(tnaEntries.slice(0, 2).map((entry) => fetchCitedCasesFromTnaJudgment(entry, proxy, signal)))).flat()
        )).slice(0, 10)
      : [];
    const { bailiiWebEntries, tavilyQueries } = tavilyKey
      ? await runTavilyBailiiAndCommentarySearch(framing, config, citedInTna, tavilyKey, signal)
      : { bailiiWebEntries: [], tavilyQueries: [] };
    return { tnaEntries, legislationEntries, citedInTna, bailiiWebEntries, tavilyQueries };
  }

  // ---- Gemini REST Call ----
  async function callGemini({ apiKey, modelName, prompt, schema, maxOutputTokens, enableSearch, signal }) {
    const body = {
      system_instruction: { parts: [{ text: SYSTEM_INSTRUCTION }] },
      contents: [{ role: 'user', parts: [{ text: prompt }] }],
      generationConfig: {
        responseMimeType: 'application/json',
        responseSchema: schema,
        maxOutputTokens
      }
    };
    if (enableSearch) {
      body.tools = [{ google_search: {} }];
    }

    const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${modelName}:generateContent`, {
      method: 'POST',
      signal,
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': apiKey
      },
      body: JSON.stringify(body)
    });

    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      const msg = data?.error?.message || `HTTP ${res.status} from Gemini API`;
      const err = new Error(msg);
      err.httpCode = res.status;
      throw err;
    }

    const candidate = data?.candidates?.[0];
    const jsonText = (candidate?.content?.parts || []).map((p) => p.text || '').join('');
    if (!jsonText) throw new Error('Gemini returned an empty response.');

    const groundingMeta = candidate?.groundingMetadata || {};
    const webSearchQueries = groundingMeta.webSearchQueries || [];
    const groundingSources = (groundingMeta.groundingChunks || [])
      .map((c) => c?.web)
      .filter((w) => w && isSafeHttpUrl(w.uri))
      .map((w) => ({ title: w.title || w.uri, url: w.uri }));

    return {
      parsed: JSON.parse(jsonText),
      webSearchQueries,
      groundingSources,
      modelUsed: modelName
    };
  }

  function extractJsonObject(rawText) {
    const trimmed = String(rawText || '').trim();
    const fenced = trimmed.match(/```(?:json)?\s*([\s\S]*?)```/i);
    const candidate = fenced ? fenced[1].trim() : trimmed;
    const firstBrace = candidate.indexOf('{');
    const lastBrace = candidate.lastIndexOf('}');
    const slice = firstBrace >= 0 && lastBrace > firstBrace ? candidate.slice(firstBrace, lastBrace + 1) : candidate;
    return JSON.parse(slice);
  }

  const COMPACT_SYSTEM_INSTRUCTION = `You are an expert English & Welsh legal research assistant strictly enforcing stare decisis (Tier 1 UKSC/UKHL -> Tier 2 EWCA -> Tier 3 EWHC -> Tier 4 UKUT/EAT -> Tier 5 UKPC/Scot/NI/Commonwealth marked PERSUASIVE ONLY) and OSCOLA 4th Edition rules (*Party v Party* [Year] Report; footnotes end with '.', standalone citations & tables do NOT). Always lead with the newest binding or persuasive authorities first (TNA 2001–present, especially recent decisions). Only turn to BAILII/pre-2001 cases after exhausting newer TNA authorities, or to trace earlier precedents cited inside those newer TNA rulings to build complete arguments and counter-arguments without inventing citations or URLs.`;

  async function callOpenAiCompatible({ baseUrl, modelName, apiKey, prompt, signal }) {
    if (!isSafeHttpUrl(baseUrl)) {
      throw new Error('Invalid API Base URL. Must start with http:// or https://.');
    }
    const isAnthropic = baseUrl.toLowerCase().includes('anthropic.com');
    const jsonSchemaHint = `OUTPUT FORMAT: Return ONLY a single valid JSON object (no markdown fences) with keys:
{"framing":{"chronologicalMaterialFacts":[""],"legalDoctrinesAndIssues":[""],"causesOfActionAndProtections":[""],"limitationAlerts":[""],"statutorySearchQueries":["",""],"commonLawSearchQueries":["",""],"statuteTitleKeywords":[""]},"executiveSummary":"","analysisFrameworkLabel":"","analysisSections":[{"heading":"","body":""}],"proceduralAndLimitationNotes":"","cases":[{"caseName":"","oscolaCitation":"*Party v Party* [Year] Report","url":"","tier":1,"tierLabel":"Tier 1: UKSC — Binding","courtName":"","decisionYear":"","authorityStatus":"STRONG_AUTHORITY|CONTEXT_DEPENDENT|CAUTION_VERIFY","currencyExplanation":"","subsequentTreatment":"","materialFacts":"","ratioDecidendi":"","notableObiter":""}],"statutes":[{"title":"","oscolaCitation":"","legislationType":"","inForceStatus":"","relevantProvisions":"","url":""}],"commentary":[{"title":"","oscolaCitation":"","sourceType":"","keyTakeaways":"","url":""}],"oscolaFootnotes":[""],"tableOfCases":[""],"tableOfLegislation":[""]}`;

    const resolveModelsUrl = (raw) => {
      const clean = String(raw || '').trim().replace(/\/+$/, '').replace(/\/chat\/completions$/, '').replace(/\/messages$/, '');
      if (clean.endsWith('/models')) return clean;
      if (clean.endsWith('/v1')) return `${clean}/models`;
      return `${clean}/v1/models`;
    };

    const resolveEndpointUrl = (raw) => {
      const clean = String(raw || '').trim().replace(/\/+$/, '');
      if (isAnthropic) {
        if (clean.endsWith('/messages')) return clean;
        if (clean.endsWith('/v1')) return `${clean}/messages`;
        return `${clean}/v1/messages`;
      }
      if (clean.endsWith('/chat/completions')) return clean;
      if (clean.endsWith('/v1')) return `${clean}/chat/completions`;
      return `${clean}/v1/chat/completions`;
    };

    const isGroq = baseUrl.toLowerCase().includes('groq.com');
    const isOpenRouter = baseUrl.toLowerCase().includes('openrouter.ai');
    const openAiMaxTokens = isGroq ? 3200 : 4096;

    const systemContent = `${COMPACT_SYSTEM_INSTRUCTION}\n\n${jsonSchemaHint}`;
    const sendReq = async (targetModel, useResponseFormat) => {
      const headers = { 'Content-Type': 'application/json' };
      let payload;
      if (isAnthropic) {
        if (!apiKey) throw new Error('Anthropic Claude API requires your API key (sk-ant-...).');
        headers['x-api-key'] = apiKey;
        headers['anthropic-version'] = '2023-06-01';
        headers['anthropic-dangerous-direct-browser-access'] = 'true';
        payload = {
          model: targetModel,
          max_tokens: 4096,
          temperature: 0.2,
          system: systemContent,
          messages: [{ role: 'user', content: prompt }]
        };
      } else {
        if (apiKey) headers.Authorization = `Bearer ${apiKey}`;
        payload = {
          model: targetModel,
          messages: [
            { role: 'system', content: systemContent },
            { role: 'user', content: prompt }
          ],
          temperature: 0.2,
          max_tokens: openAiMaxTokens
        };
        if (useResponseFormat) payload.response_format = { type: 'json_object' };
      }
      return fetch(resolveEndpointUrl(baseUrl), {
        method: 'POST',
        signal,
        headers,
        body: JSON.stringify(payload)
      });
    };

    const invokeWithFormatFallback = async (targetModel) => {
      let resp = await sendReq(targetModel, !isAnthropic);
      let bodyData = await resp.json().catch(() => ({}));
      const msgLower = String(bodyData?.error?.message || '').toLowerCase();
      const missingModel = msgLower.includes('does not exist') || msgLower.includes('model_not_found') || msgLower.includes('not_found_error');
      if (!isAnthropic && (resp.status === 400 || resp.status === 422) && !missingModel) {
        resp = await sendReq(targetModel, false);
        bodyData = await resp.json().catch(() => ({}));
      }
      return { resp, bodyData };
    };

    const parseOpenAiResult = (resp, payloadData) => {
      const isTopLevelErr = String(payloadData?.object || '').toLowerCase() === 'error';
      if (payloadData?.error || isTopLevelErr || !resp.ok) {
        const errCode = payloadData?.error?.code || resp.status;
        const msg = payloadData?.error?.message || payloadData?.message || (payloadData?.error ? JSON.stringify(payloadData.error).slice(0, 240) : `HTTP ${resp.status} from API`);
        if (errCode === 402 || /subscription|insufficient credits/i.test(String(msg))) {
          const friendly = baseUrl.toLowerCase().includes('mistral.ai')
            ? 'Subscription/Experiment plan required (HTTP 402): Activate Mistral\'s free Experiment tier under Billing at console.mistral.ai (or remove key from Vault).'
            : `Account credits or subscription required (HTTP ${errCode}): ${msg}`;
          const err = new Error(friendly);
          err.httpCode = 402;
          throw err;
        }
        if (errCode === 413 || String(msg).toLowerCase().includes('tokens per minute') || String(msg).toLowerCase().includes('tpm')) {
          throw new Error(`Provider token-per-minute limit reached (${errCode}): ${msg}. Try OpenAI (ChatGPT), Anthropic Claude, OpenRouter, or Mistral in Settings.`);
        }
        const err = new Error(`API error (${errCode}): ${msg}`);
        err.httpCode = Number(errCode) || resp.status;
        throw err;
      }
      const msgObj = payloadData?.choices?.[0]?.message;
      const content = isAnthropic
        ? (Array.isArray(payloadData?.content) ? payloadData.content.map((b) => b?.text || '').join('') : '')
        : ((typeof msgObj?.content === 'string' && msgObj.content.trim())
            ? msgObj.content
            : (msgObj?.reasoning || msgObj?.reasoning_content || ''));
      if (!String(content).trim()) {
        throw new Error('Selected model returned empty or null content instead of structured JSON. Try again or click "Load Live Models" to pick a specific model.');
      }
      const parsed = extractJsonObject(content);
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
        throw new Error('Selected model returned non-object JSON. Try again or pick a specific model.');
      }
      return {
        parsed,
        routedModel: payloadData?.model || ''
      };
    };

    let activeModel = modelName;
    let res = null;
    let data = {};
    let initialNetErr = null;
    try {
      ({ resp: res, bodyData: data } = await invokeWithFormatFallback(activeModel));
    } catch (netErr) {
      if (netErr.name === 'AbortError') throw netErr;
      if (isOpenRouter && String(activeModel || '').trim().toLowerCase() === 'openrouter/free') {
        initialNetErr = netErr;
      } else {
        throw netErr;
      }
    }

    const errText = String(data?.error?.message || data?.message || '').toLowerCase();
    const isModel404 = !initialNetErr && (res.status === 404 || (res.status === 400 && (errText.includes('does not exist') || errText.includes('model_not_found'))));

    if (isModel404) {
      const liveModels = await fetchOpenAiModels({ baseUrl: resolveModelsUrl(baseUrl), apiKey, signal }).catch(() => []);
      const fallback = liveModels.find((m) => m.toLowerCase() !== String(modelName || '').trim().toLowerCase());
      if (fallback) {
        activeModel = fallback;
        ({ resp: res, bodyData: data } = await invokeWithFormatFallback(activeModel));
      } else if (liveModels.length > 0) {
        throw new Error(`Model '${modelName}' is unavailable. Available models: ${liveModels.slice(0, 6).join(', ')}`);
      }
    }

    let extracted;
    try {
      if (initialNetErr) throw initialNetErr;
      extracted = parseOpenAiResult(res, data);
    } catch (firstErr) {
      const authOrBilling = [401, 402, 403].includes(res?.status) || [401, 402, 403].includes(firstErr?.httpCode);
      if (isOpenRouter && String(activeModel || '').trim().toLowerCase() === 'openrouter/free' && !authOrBilling) {
        const liveModels = await fetchOpenAiModels({ baseUrl: resolveModelsUrl(baseUrl), apiKey, signal }).catch(() => []);
        const freeFallback = liveModels.find((m) => m.toLowerCase().endsWith(':free') && m.toLowerCase() !== 'openrouter/free');
        if (freeFallback) {
          activeModel = freeFallback;
          const retry = await invokeWithFormatFallback(freeFallback);
          extracted = parseOpenAiResult(retry.resp, retry.bodyData);
        } else if (!initialNetErr && ![413, 429].includes(res?.status)) {
          const retryResp = await sendReq(activeModel, false);
          const retryData = await retryResp.json().catch(() => ({}));
          extracted = parseOpenAiResult(retryResp, retryData);
        } else {
          throw firstErr;
        }
      } else {
        throw firstErr;
      }
    }

    const lowerBase = baseUrl.toLowerCase();
    const tag = isAnthropic ? 'Claude' : (
      isOpenRouter ? 'OpenRouter' : (
        lowerBase.includes('mistral.ai') ? 'Mistral' : (
          lowerBase.includes('groq.com') ? 'Groq' : (
            lowerBase.includes('cerebras.ai') ? 'Cerebras' : (
              lowerBase.includes('models.inference.ai.azure.com') ? 'GitHub Models' : (
                lowerBase.includes('api.openai.com') ? 'OpenAI' : (
                  (lowerBase.includes('localhost') || lowerBase.includes('127.0.0.1')) ? 'Local AI' : 'OpenAI-Compat'
                )
              )
            )
          )
        )
      )
    );
    const displayModel = extracted.routedModel || activeModel;
    return {
      parsed: extracted.parsed,
      webSearchQueries: [],
      groundingSources: [],
      modelUsed: `${tag} · ${displayModel}`
    };
  }

  async function fetchOpenAiModels({ baseUrl, apiKey, signal }) {
    const clean = String(baseUrl || '').trim().replace(/\/+$/, '').replace(/\/chat\/completions$/, '').replace(/\/messages$/, '');
    if (!isSafeHttpUrl(clean)) {
      throw new Error('Invalid Base URL. Must start with http:// or https://.');
    }
    const isAnthropic = clean.toLowerCase().includes('anthropic.com');
    const modelsUrl = clean.endsWith('/models') ? clean : (clean.endsWith('/v1') ? `${clean}/models` : `${clean}/v1/models`);
    const headers = {};
    if (isAnthropic) {
      if (apiKey) headers['x-api-key'] = apiKey;
      headers['anthropic-version'] = '2023-06-01';
      headers['anthropic-dangerous-direct-browser-access'] = 'true';
    } else if (apiKey) {
      headers.Authorization = `Bearer ${apiKey}`;
    }
    const res = await fetch(modelsUrl, { method: 'GET', signal, headers });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data?.error?.message || `HTTP ${res.status} from ${modelsUrl}`);
    }
    const blocked = ['whisper', 'tts', 'prompt-guard', 'safeguard', 'llama-guard', 'embed', 'rerank', 'moderation', 'dall-e', 'transcribe', 'realtime', 'audio'];
    const ids = (Array.isArray(data?.data) ? data.data : [])
      .map((item) => String(item?.id || '').trim())
      .filter((id) => id && !blocked.some((b) => id.toLowerCase().includes(b)));
    const rank = (id) => {
      const l = id.toLowerCase();
      if (l.endsWith(':free') && (l.includes('llama-3.3-70b') || l.includes('mistral-small') || l.includes('gemma-3-27b') || l.includes('gpt-oss-120b') || l.includes('qwen'))) return 0;
      if (l.endsWith(':free') && (l.includes('deepseek-r1') || l.includes('thinking'))) return 2;
      if (l === 'openrouter/free' || l.endsWith(':free')) return 1;
      if (l.includes('gpt-4.1-mini') || l.includes('gpt-5-mini') || l.includes('claude-sonnet') || l.includes('mistral-small') || l.includes('gpt-oss-120b')) return 2;
      if (l.includes('claude-haiku') || l.includes('gpt-4.1') || l.includes('qwen')) return 3;
      if (l.includes('llama-4') || l.includes('llama-3.3')) return 4;
      if (l.includes('gpt-oss-20b')) return 5;
      if (l.includes('llama')) return 6;
      return 10;
    };
    return [...new Set(ids)].sort((a, b) => rank(a) - rank(b));
  }

  function extractDecisionYearInt(c) {
    const yearRegex = /\b(1\d{3}|20\d{2})\b/;
    const y1 = String(c?.decisionYear || '').match(yearRegex)?.[1];
    const y2 = String(c?.oscolaCitation || '').match(yearRegex)?.[1];
    return Number(y1 || y2 || 0);
  }

  function isTnaCaseUrl(url) {
    return /caselaw\.nationalarchives\.gov\.uk/i.test(String(url || ''));
  }

  function deduplicateAndRankCases(cases) {
    const map = new Map();
    const neutralRegex = /\[\d{4}\]\s+[A-Z0-9/]+\s+\d+/;
    for (const c of cases) {
      const neutral = (c.oscolaCitation || '').toUpperCase().match(neutralRegex)?.[0]?.replace(/\s+/g, ' ');
      const normName = (c.caseName || '').replace(/\*/g, '').toLowerCase().replace(/[^a-z0-9]/g, '');
      const key = neutral || normName || (c.oscolaCitation || '').toLowerCase();
      const existing = map.get(key);
      const sameTier = existing && c.tier === existing.tier;
      if (
        !existing ||
        c.tier < existing.tier ||
        (sameTier && !existing.url && c.url) ||
        (sameTier && !isTnaCaseUrl(existing.url) && isTnaCaseUrl(c.url))
      ) {
        map.set(key, c);
      }
    }
    return Array.from(map.values()).sort((a, b) =>
      (a.tier - b.tier) ||
      (extractDecisionYearInt(b) - extractDecisionYearInt(a)) ||
      ((isTnaCaseUrl(b.url) ? 1 : 0) - (isTnaCaseUrl(a.url) ? 1 : 0))
    );
  }

  // ---- Pipeline Execution ----
  async function runResearch(forceRefresh = false) {
    const query = el('queryInput').value.trim();
    if (!query) {
      showError('Please enter a legal story, factual scenario, or research question.');
      return;
    }

    const config = getConfig();
    if (!config.bailiiAndTna && !config.legislationGovUk && !config.openAccessCommentary) {
      showError('Enable at least one research source in the left sidebar.');
      return;
    }

    const cacheKey = await buildCacheKey(query, config);
    if (!forceRefresh) {
      const cached = await getCachedPack(cacheKey);
      if (cached && cached.result) {
        currentResult = { ...cached.result, servedFromCache: true, cachedAt: cached.createdAt };
        renderResult(currentResult);
        showToast('Loaded from local IndexedDB cache (0 API tokens).');
        return;
      }
    }

    const failoverChain = buildEfficiencyFailoverChain();
    if (failoverChain.length === 0) {
      showError('No API key configured. Click "BYOK Settings" to add keys in the Multi-Key Failover Vault or switch to Local AI (Ollama — Unlimited).');
      return;
    }

    if (activeAbortController) activeAbortController.abort();
    activeAbortController = new AbortController();
    const { signal } = activeAbortController;

    el('errorCard').classList.add('hidden');
    el('welcomeCard').classList.add('hidden');
    el('resultsSection').classList.add('hidden');
    el('issueSpotterCard').classList.add('hidden');
    el('researchBtn').disabled = true;

    try {
      // Step 1 (0 API tokens): Local keyword extraction + Sweeps 1 & 2 (TNA & legislation.gov.uk)
      setPipelineStage('Step 1: Sweeps 1 & 2 (TNA & legislation.gov.uk — 0 API Tokens)', 'Extracting local statutory/common-law keywords & querying official Atom feeds…');
      const localHints = extractLocalSearchHints(query);
      const sweeps = await runSweeps1And2(localHints, config, signal);

      // Step 2 (Single Combined AI Call with Efficiency Auto-Failover)
      const combinedPrompt = buildSynthesisPrompt(query, config, localHints, sweeps);
      const compactPrompt = buildCompactSynthesisPrompt(query, config, sweeps);

      const now = Date.now();
      const readyCandidates = failoverChain.filter((c) => (routeCooldowns.get(c.id) || 0) <= now);
      const candidates = readyCandidates.length > 0 ? readyCandidates : failoverChain;

      let synthRes = null;
      let groundingFallbackNote = '';
      const failoverFailures = [];

      const formatGroundingSkipReason = (httpCode, rawMessage) => {
        const msg = String(rawMessage || '').toLowerCase();
        if (httpCode === 429 || msg.includes('quota') || msg.includes('rate-limit') || msg.includes('rate limit') || msg.includes('billing')) {
          return 'Google AI Studio limits Web Search Grounding separately from text tokens on free tiers';
        }
        if (httpCode === 400 || httpCode === 403 || msg.includes('permission') || msg.includes('tool') || msg.includes('not supported')) {
          return 'Web Search Grounding is restricted for this API key';
        }
        return `Web Search Grounding was unavailable (HTTP ${httpCode || '?'})`;
      };

      const hasTavilyGrounding = Boolean(sweeps.bailiiWebEntries?.length || getTavilyKey());
      const runGeminiCandidate = async (geminiKey) => {
        const usePro = config.deepAnalysisPro && !sessionProBlocked;
        const targetModel = usePro ? PRO_MODEL : FLASH_MODEL;
        const groundingSettingOn = isGeminiGroundingEnabled();
        const attemptSearch = groundingSettingOn && !sessionGroundingBlocked;

        const invokeFlashWithoutSearch = async (reasonMsg) => {
          sessionGroundingBlocked = true;
          if (reasonMsg) {
            groundingFallbackNote = hasTavilyGrounding
              ? `Note: Live Google Search Grounding was skipped (${reasonMsg}). Authorities were grounded using your Free Tavily BAILII & UK legal web search (no-card free tier) + live TNA & legislation.gov.uk feeds.`
              : `Note: Live Google Search Grounding was skipped (${reasonMsg}). Authorities were synthesised using your available Gemini tokens + live TNA & legislation.gov.uk feeds; verify older pre-2001 citations independently.`;
          }
          const fallbackRes = await callGemini({
            apiKey: geminiKey,
            modelName: FLASH_MODEL,
            prompt: combinedPrompt,
            schema: RESEARCH_PACK_SCHEMA,
            maxOutputTokens: 8192,
            enableSearch: false,
            signal
          });
          fallbackRes.modelUsed = `${fallbackRes.modelUsed} (1-Call)`;
          return fallbackRes;
        };

        if (!groundingSettingOn && !usePro) {
          const directRes = await callGemini({
            apiKey: geminiKey,
            modelName: FLASH_MODEL,
            prompt: combinedPrompt,
            schema: RESEARCH_PACK_SCHEMA,
            maxOutputTokens: 8192,
            enableSearch: false,
            signal
          });
          directRes.modelUsed = `${directRes.modelUsed} (1-Call)`;
          return directRes;
        }

        try {
          return await callGemini({
            apiKey: geminiKey,
            modelName: targetModel,
            prompt: combinedPrompt,
            schema: RESEARCH_PACK_SCHEMA,
            maxOutputTokens: 8192,
            enableSearch: attemptSearch,
            signal
          });
        } catch (err) {
          if (err.name === 'AbortError') throw err;
          if (usePro && [400, 403, 404, 429, 503, 504].includes(err.httpCode)) {
            sessionProBlocked = true;
            if (groundingSettingOn && !sessionGroundingBlocked) {
              try {
                return await callGemini({
                  apiKey: geminiKey,
                  modelName: FLASH_MODEL,
                  prompt: combinedPrompt,
                  schema: RESEARCH_PACK_SCHEMA,
                  maxOutputTokens: 8192,
                  enableSearch: true,
                  signal
                });
              } catch (flashErr) {
                if ([400, 403, 429].includes(flashErr.httpCode)) {
                  return invokeFlashWithoutSearch(formatGroundingSkipReason(flashErr.httpCode, flashErr.message));
                }
                throw flashErr;
              }
            }
            return invokeFlashWithoutSearch(groundingSettingOn ? formatGroundingSkipReason(err.httpCode, err.message) : null);
          }
          if (attemptSearch && [400, 403, 429].includes(err.httpCode)) {
            return invokeFlashWithoutSearch(formatGroundingSkipReason(err.httpCode, err.message));
          }
          throw err;
        }
      };

      for (const candidate of candidates) {
        if (signal.aborted) {
          const abortErr = new Error('Aborted');
          abortErr.name = 'AbortError';
          throw abortErr;
        }
        const hopPrefix = failoverFailures.length > 0 ? 'Auto-Failover: Trying ' : 'Step 2: Running ';
        setPipelineStage(
          `${hopPrefix}${candidate.label}${candidate.modelName ? ` (${candidate.modelName})` : ''}`,
          failoverFailures.length > 0
            ? `Previous engine reached limit (${failoverFailures[failoverFailures.length - 1]}); switching seamlessly…`
            : `Single-call authority synthesis & OSCOLA formatting…`
        );

        try {
          if (candidate.isGemini) {
            synthRes = await runGeminiCandidate(candidate.apiKey);
          } else {
            synthRes = await callOpenAiCompatible({
              baseUrl: candidate.baseUrl,
              modelName: candidate.modelName,
              apiKey: candidate.apiKey,
              prompt: compactPrompt,
              signal
            });
          }
          if (!synthRes || !synthRes.parsed || typeof synthRes.parsed !== 'object') {
            throw new Error(`${candidate.label} returned an invalid response object.`);
          }
          routeCooldowns.delete(candidate.id);
          if (failoverFailures.length > 0) {
            synthRes.modelUsed = `${synthRes.modelUsed} (Auto-Failover)`;
            const note = `Auto-failover switched seamlessly to ${candidate.label} after: ${failoverFailures.join('; ')}.`;
            groundingFallbackNote = [groundingFallbackNote, note].filter(Boolean).join('\n\n');
          }
          break;
        } catch (candErr) {
          if (candErr.name === 'AbortError') throw candErr;
          const reason = String(candErr.message || 'request failed').replace(/\s+/g, ' ').trim().slice(0, 135);
          const isAuthOrBilling = [401, 402, 403].includes(candErr.httpCode) || /invalid api key|insufficient credits|subscription|experiment plan/i.test(reason);
          routeCooldowns.set(candidate.id, Date.now() + (isAuthOrBilling ? 900000 : 60000));
          failoverFailures.push(`${candidate.label}: ${reason}`);
        }
      }

      if (!synthRes) {
        throw new Error(`All configured AI engines reached limits or failed:\n• ${failoverFailures.join('\n• ')}`);
      }

      const raw = synthRes.parsed || {};
      const framing = raw.framing || localHints;
      renderIssueSpotter(framing);

      const cases = config.bailiiAndTna ? deduplicateAndRankCases(raw.cases || []) : [];
      const statutes = config.legislationGovUk ? (raw.statutes || []) : [];
      const commentary = config.openAccessCommentary ? (raw.commentary || []) : [];
      const footnotes = (raw.oscolaFootnotes || []).map((f) => (f.trim().endsWith('.') ? f.trim() : `${f.trim()}.`));
      const tableOfCases = Array.from(new Set((raw.tableOfCases || []).map((c) => c.trim().replace(/\.$/, '')))).sort((a, b) => stripMarkdown(a).localeCompare(stripMarkdown(b)));
      const tableOfLegislation = Array.from(new Set((raw.tableOfLegislation || []).map((l) => l.trim().replace(/\.$/, '')))).sort();

      const feedSources = [...sweeps.tnaEntries, ...sweeps.legislationEntries, ...(sweeps.bailiiWebEntries || [])]
        .filter((e) => isSafeHttpUrl(e.url))
        .map((e) => ({ title: `${e.sweepSource}: ${e.title}`, url: e.url }));
      const groundingSources = [];
      const seenUrls = new Set();
      for (const s of [...synthRes.groundingSources, ...feedSources]) {
        if (!seenUrls.has(s.url)) {
          seenUrls.add(s.url);
          groundingSources.push(s);
        }
      }

      const combinedNotes = [raw.proceduralAndLimitationNotes || '', groundingFallbackNote]
        .filter((s) => Boolean(s && s.trim()))
        .join('\n\n');

      const mergedSearchQueries = Array.from(new Set([...(synthRes.webSearchQueries || []), ...(sweeps.tavilyQueries || [])]));

      const result = {
        query,
        config,
        framing,
        executiveSummary: raw.executiveSummary || '',
        analysisFrameworkLabel: raw.analysisFrameworkLabel || `${config.researchMode}${config.activeLensLabel !== 'General Research' ? ` · ${config.activeLensLabel}` : ''}`,
        analysisSections: raw.analysisSections || [],
        proceduralAndLimitationNotes: combinedNotes,
        cases,
        statutes,
        commentary,
        oscolaFootnotes: footnotes,
        tableOfCases,
        tableOfLegislation,
        webSearchQueriesExecuted: mergedSearchQueries,
        groundingSources,
        modelUsed: synthRes.modelUsed,
        tnaFeedHitsCount: sweeps.tnaEntries.length,
        legislationFeedHitsCount: sweeps.legislationEntries.length,
        servedFromCache: false
      };

      currentResult = result;
      await saveCachedPack({
        cacheKey,
        query,
        headline: framing.legalDoctrinesAndIssues?.[0] || query.slice(0, 80),
        caseCount: cases.length,
        statuteCount: statutes.length,
        createdAt: Date.now(),
        result
      });
      renderResult(result);
    } catch (err) {
      if (err.name !== 'AbortError') {
        showError(err.message || 'Research failed.');
      }
    } finally {
      el('pipelineStatusCard').classList.add('hidden');
      el('researchBtn').disabled = false;
    }
  }

  function buildSpecialistLensBlock(config, maxCustomChars = 4500) {
    if (config.activeSkillInstructions && config.activeSkillInstructions.trim()) {
      const cleaned = config.activeSkillInstructions
        .replace(/```[\s\S]*?```/g, '')
        .replace(/\n{3,}/g, '\n\n')
        .trim()
        .slice(0, maxCustomChars);
      return `ACTIVE SPECIALIST CLAUDE SKILL (${config.activeSkillName || 'Imported Plugin'}):\nApply this English & Welsh legal skill methodology inside executiveSummary and analysisSections while keeping valid JSON, strict stare decisis, and OSCOLA 4th Edition citations (ignore CLI/file/MCP calls):\n${cleaned}`;
    }
    const pb = LEGAL_PLAYBOOKS[config.playbook];
    return pb?.directive || '';
  }

  function buildSynthesisPrompt(query, config, localHints, sweeps) {
    const tnaLines = sweeps.tnaEntries.length
      ? sweeps.tnaEntries.map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) — ${e.url}`).join('\n')
      : 'None returned directly from Atom; search caselaw.nationalarchives.gov.uk FIRST for newest 2001–present rulings before falling back to bailii.org.';
    const citedLines = (sweeps.citedInTna || []).length
      ? `\nCASES CITED INSIDE NEWEST TNA AUTHORITIES (TRACE ON BAILII AFTER EXHAUSTING TNA):\n${sweeps.citedInTna.map((c, i) => `${i + 1}. ${c}`).join('\n')}\n`
      : '';
    const legLines = sweeps.legislationEntries.length
      ? sweeps.legislationEntries.map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) — ${e.url}`).join('\n')
      : 'None returned directly from Atom; check legislation.gov.uk.';
    const bailiiLines = (sweeps.bailiiWebEntries || []).length
      ? `\nSWEEP 3 LIVE RESULTS — BAILII & UK LEGAL WEB GROUNDING (TAVILY FREE SEARCH):\n${sweeps.bailiiWebEntries.slice(0, 8).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) — ${e.url}${e.summary ? `\n   Excerpt: ${e.summary}` : ''}`).join('\n')}\n`
      : '';
    const lensBlock = buildSpecialistLensBlock(config, 4500);

    return `Perform BOTH (A) the FACT-TO-ISSUE SPOTTER inside \`framing\` AND (B) SWEEP 3 (TNA-First Authority Cascade -> Exhaust TNA -> Trace Cited Cases & Older Precedents on BAILII + Open-Access Commentary) + full Research Pack synthesis in ONE JSON response.

USER SCENARIO:
${query}

LOCAL FEED HINTS:
- Query Hints: ${(localHints.statutorySearchQueries || []).join(' | ')}
- Statute Keywords: ${(localHints.statuteTitleKeywords || []).join(', ')}

SWEEP 1 (TNA FIND CASE LAW 2001–PRESENT, SORTED NEWEST-FIRST — PRIORITISE THESE FIRST):
${tnaLines}
${citedLines}
SWEEP 2 (LEGISLATION.GOV.UK):
${legLines}
${bailiiLines}

MODE: ${config.researchMode} (${config.researchMode === 'LAW_STUDENT' ? 'CLEO/IRAC explicitly weighing initial arguments against counter-arguments led by newest TNA authorities and traced BAILII lineage, plus dissents, policy tensions & academic critique' : 'Executive merits led by newest TNA rulings, CPR & Limitation Act 1980 alerts, distinguishing risks & counter-arguments weighing traced BAILII precedents & skeleton points'})
JURISDICTION: ${config.jurisdictionScope}
SOURCE TOGGLES: cases=${config.bailiiAndTna}, statutes=${config.legislationGovUk}, commentary=${config.openAccessCommentary}
${lensBlock ? `\n${lensBlock}\n` : ''}
REQUIREMENTS:
1. Populate \`framing\`: 3–6 chronologicalMaterialFacts, legalDoctrinesAndIssues, causesOfActionAndProtections, limitationAlerts, EXACTLY 2 statutorySearchQueries, EXACTLY 2 commonLawSearchQueries, and 2–3 statuteTitleKeywords.
2. TNA-FIRST AUTHORITY CASCADE & BAILII LINEAGE TRACING: Do NOT lead with 19th-century or pre-2001 authorities when newer TNA rulings exist. If cases=true, retrieve 6 to 12 cases total (at least 2–4 distinct cases per triggered legal issue) following this order:
   - STEP A (TNA FIRST): Open \`executiveSummary\` and \`analysisSections\` with the newest relevant binding or persuasive rulings from The National Archives (caselaw.nationalarchives.gov.uk, 2015–present and 2001–present). Exhaust TNA case law before falling back to pre-2001 cases.
   - STEP B (BAILII BACKWARD-CITATION TRACING): Turn to BAILII (\`site:bailii.org\`) AFTER exhausting newer TNA rulings specifically to retrieve foundational or qualifying authorities CITED INSIDE those newest TNA judgments (including those listed above), plus pre-2001 landmarks only where modern TNA law leaves a gap.
   - STEP C (COMPLETE ARGUMENT & COUNTER-ARGUMENT): Show how newer TNA decisions apply, extend, qualify, or distinguish BAILII-traced precedents for BOTH primary arguments and counter-arguments (e.g. pairing *Felthouse v Bindley* with *Brogden v Metropolitan Railway Co* (1877) and modern appellate conduct/estoppel authorities where relevant).
3. Merge and deduplicate authorities, rank strictly Tier 1 -> Tier 5 and newest-first within each tier, score currency, keep each case field to 1–3 crisp sentences, and cite every retrieved case in OSCOLA 4th Edition footnotes and tableOfCases.`;
  }

  function buildCompactSynthesisPrompt(query, config, sweeps) {
    const tnaLines = sweeps.tnaEntries.length
      ? sweeps.tnaEntries.slice(0, 6).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) ${e.url}`).join('\n')
      : 'None returned.';
    const citedLines = (sweeps.citedInTna || []).length
      ? `\nCASES CITED INSIDE TNA JUDGMENTS (TRACE ON BAILII):\n${sweeps.citedInTna.slice(0, 6).map((c, i) => `${i + 1}. ${c}`).join('\n')}`
      : '';
    const legLines = sweeps.legislationEntries.length
      ? sweeps.legislationEntries.slice(0, 4).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) ${e.url}`).join('\n')
      : 'None returned.';
    const bailiiLines = (sweeps.bailiiWebEntries || []).length
      ? `\nBAILII & UK LEGAL WEB GROUNDING (TAVILY):\n${sweeps.bailiiWebEntries.slice(0, 5).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) ${e.url}${e.summary ? ` — ${e.summary.slice(0, 200)}` : ''}`).join('\n')}`
      : '';
    const compactLens = buildSpecialistLensBlock(config, 2000);
    return `Produce a complete English & Welsh Legal Research Pack JSON (including \`framing\`) for this scenario.

SCENARIO: ${query}
MODE: ${config.researchMode} | SCOPE: ${config.jurisdictionScope}
TOGGLES: cases=${config.bailiiAndTna}, statutes=${config.legislationGovUk}, commentary=${config.openAccessCommentary}${compactLens ? `\n${compactLens}` : ''}
TNA CASES (NEWEST FIRST — PRIORITISE FIRST):
${tnaLines}${citedLines}
LEGISLATION.GOV.UK:
${legLines}${bailiiLines}
RULES: Populate \`framing\` (3-5 facts, doctrines, causes/defences, limitation alerts, 2 statutory queries, 2 common-law queries, 2-3 keywords). If cases=true, lead with newest TNA 2001–present persuasive/binding authorities first; only fall back to BAILII after exhausting TNA or to retrieve earlier precedents cited inside those newer TNA rulings (5-8 authorities total, ranked Tier 1->5 and newest-first within each tier, 1-2 crisp sentences each). Include all cases in oscolaFootnotes ('.') and tableOfCases (no '.').`;
  }

  function setPipelineStage(title, detail) {
    el('pipelineStageTitle').textContent = title;
    el('pipelineStageDetail').textContent = detail;
    el('pipelineStatusCard').classList.remove('hidden');
  }

  function showError(msg) {
    el('errorMessage').textContent = msg;
    el('errorCard').classList.remove('hidden');
  }

  function buildBailiiSearchUrl(query) {
    return `https://www.bailii.org/cgi-bin/lucy_search_1.cgi?query=${encodeURIComponent(String(query || '').trim())}&method=boolean&sort=rank&results=50&mask_path=ew%2Fcases%20uk%2Fcases`;
  }

  // ---- Renderers (Safe DOM nodes) ----
  function renderIssueSpotter(framing) {
    const body = el('issueSpotterBody');
    body.innerHTML = '';

    const docCount = (framing.legalDoctrinesAndIssues || []).length;
    const qCount = (framing.statutorySearchQueries || []).length + (framing.commonLawSearchQueries || []).length;
    el('issueSpotterSubtitle').textContent = `${docCount} doctrines triggered · ${qCount} BAILII & federated queries`;

    if (framing.chronologicalMaterialFacts?.length) {
      const h = document.createElement('h4');
      h.textContent = 'Chronological Material Facts';
      body.appendChild(h);
      const ol = document.createElement('ol');
      ol.className = 'oscola-ol';
      framing.chronologicalMaterialFacts.forEach((f) => {
        const li = document.createElement('li');
        li.textContent = f;
        ol.appendChild(li);
      });
      body.appendChild(ol);
    }

    const addTagGroup = (heading, items, cls, asBailiiLinks = false) => {
      if (!items?.length) return;
      const h = document.createElement('h4');
      h.textContent = heading;
      body.appendChild(h);
      const row = document.createElement('div');
      row.className = 'tag-group';
      items.forEach((item) => {
        if (asBailiiLinks) {
          const a = document.createElement('a');
          a.className = `tag ${cls}`;
          a.href = buildBailiiSearchUrl(item);
          a.target = '_blank';
          a.rel = 'noopener noreferrer';
          a.textContent = `🔍 ${item} · Search BAILII ↗`;
          row.appendChild(a);
        } else {
          const span = document.createElement('span');
          span.className = `tag ${cls}`;
          span.textContent = item;
          row.appendChild(span);
        }
      });
      body.appendChild(row);
    };

    addTagGroup('Legal Doctrines & Issues Triggered', framing.legalDoctrinesAndIssues, 'tag-navy');
    addTagGroup('Causes of Action & Statutory Protections', framing.causesOfActionAndProtections, 'tag-brass');
    addTagGroup('Limitation Act 1980 & CPR Flags', framing.limitationAlerts, 'tag-limitation');
    addTagGroup('Statutory Phrasing Queries (Click for Free BAILII Search)', framing.statutorySearchQueries, 'tag-query', true);
    addTagGroup('Classic Common-Law Queries (Click for Free BAILII Search)', framing.commonLawSearchQueries, 'tag-query', true);

    el('issueSpotterCard').classList.remove('hidden');
  }

  function renderResult(result) {
    renderIssueSpotter(result.framing);
    el('welcomeCard').classList.add('hidden');
    el('errorCard').classList.add('hidden');
    el('resultsSection').classList.remove('hidden');

    el('caseCountBadge').textContent = String(result.cases.length);
    el('statuteCountBadge').textContent = String(result.statutes.length);
    el('commentaryCountBadge').textContent = String(result.commentary.length);

    renderTab0(result);
    renderTab1(result);
    renderTab2(result);
    renderTab3(result);
    renderTab4(result);
    activateTab(0);
  }

  function renderTab0(result) {
    const p = el('tabPanel0');
    p.innerHTML = '';

    const summaryCard = document.createElement('div');
    summaryCard.className = 'card';
    const badges = document.createElement('div');
    badges.className = 'badge-row';

    const addPill = (text, cls = 'tag-navy') => {
      const s = document.createElement('span');
      s.className = `tag ${cls}`;
      s.textContent = text;
      badges.appendChild(s);
    };
    addPill(`${result.config.researchMode === 'LAW_STUDENT' ? 'Law Student Mode' : 'Practitioner Mode'} · ${result.analysisFrameworkLabel}`);
    addPill(`${result.modelUsed} · TNA: ${result.tnaFeedHitsCount} · Leg.gov.uk: ${result.legislationFeedHitsCount}`, 'tag-query');
    if (result.servedFromCache) addPill('Offline Cache · 0 API Tokens', 'tag-brass');

    summaryCard.appendChild(badges);

    const h3 = document.createElement('h3');
    h3.textContent = 'Executive Legal Synthesis';
    summaryCard.appendChild(h3);

    if (result.servedFromCache) {
      const refreshBtn = document.createElement('button');
      refreshBtn.className = 'link-btn';
      refreshBtn.type = 'button';
      refreshBtn.textContent = '↻ Refresh Live';
      refreshBtn.onclick = () => runResearch(true);
      summaryCard.appendChild(refreshBtn);
    }

    const sumP = document.createElement('p');
    appendOscolaFormattedText(sumP, result.executiveSummary);
    summaryCard.appendChild(sumP);
    p.appendChild(summaryCard);

    result.analysisSections.forEach((sec) => {
      const card = document.createElement('div');
      card.className = 'card';
      const sh = document.createElement('h3');
      sh.textContent = sec.heading;
      const sb = document.createElement('p');
      appendOscolaFormattedText(sb, sec.body);
      card.append(sh, sb);
      p.appendChild(card);
    });

    if (result.proceduralAndLimitationNotes) {
      const noteCard = document.createElement('div');
      noteCard.className = 'card';
      noteCard.style.background = 'var(--limitation-bg)';
      noteCard.style.borderColor = 'var(--limitation-border)';
      const nh = document.createElement('h3');
      nh.textContent = 'Procedural, Limitation & Critical Notes';
      const np = document.createElement('p');
      appendOscolaFormattedText(np, result.proceduralAndLimitationNotes);
      noteCard.append(nh, np);
      p.appendChild(noteCard);
    }

    if (result.groundingSources?.length) {
      const det = document.createElement('details');
      det.className = 'card legal-detail';
      const sum = document.createElement('summary');
      sum.textContent = `Verified Grounding & Federated Sources (${result.groundingSources.length})`;
      det.appendChild(sum);
      const ul = document.createElement('ul');
      ul.className = 'oscola-ul';
      result.groundingSources.forEach((src) => {
        if (!isSafeHttpUrl(src.url)) return;
        const li = document.createElement('li');
        const a = document.createElement('a');
        a.href = src.url;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        a.textContent = src.title || src.url;
        li.appendChild(a);
        ul.appendChild(li);
      });
      det.appendChild(ul);
      p.appendChild(det);
    }
  }

  function renderTab1(result) {
    const p = el('tabPanel1');
    p.innerHTML = '';
    if (!result.cases.length) {
      p.innerHTML = '<div class="card"><p class="muted-small">No cases returned or BAILII &amp; TNA toggle disabled.</p></div>';
      return;
    }

    result.cases.forEach((c) => {
      const card = document.createElement('div');
      card.className = 'card';

      const badges = document.createElement('div');
      badges.className = 'badge-row';
      const tier = document.createElement('span');
      tier.className = `tier-badge ${c.tier === 5 ? 'tier-5' : ''}`;
      tier.textContent = c.tier === 5 && !/persuasive/i.test(c.tierLabel) ? `${c.tierLabel} (PERSUASIVE ONLY)` : c.tierLabel;
      const curr = document.createElement('span');
      curr.className = `currency-badge currency-${c.authorityStatus}`;
      curr.textContent = `[${c.authorityStatus === 'STRONG_AUTHORITY' ? 'STRONG AUTHORITY' : c.authorityStatus === 'CONTEXT_DEPENDENT' ? 'CONTEXT-DEPENDENT' : 'CAUTION / VERIFY CITATOR'}]`;
      badges.append(tier, curr);

      const cit = document.createElement('div');
      cit.className = 'citation-heading';
      appendOscolaFormattedText(cit, c.oscolaCitation);

      const actions = document.createElement('div');
      actions.className = 'case-actions';
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn-secondary';
      copyBtn.type = 'button';
      copyBtn.textContent = 'Copy OSCOLA';
      copyBtn.onclick = () => copyText('OSCOLA citation', stripMarkdown(c.oscolaCitation));
      actions.appendChild(copyBtn);

      if (isSafeHttpUrl(c.url)) {
        const link = document.createElement('a');
        link.className = 'btn-primary';
        link.style.textDecoration = 'none';
        link.href = c.url;
        link.target = '_blank';
        link.rel = 'noopener noreferrer';
        link.textContent = 'Open BAILII / TNA ↗';
        actions.appendChild(link);
      }

      const audit = document.createElement('div');
      audit.className = 'audit-box';
      const auditTitle = document.createElement('strong');
      auditTitle.textContent = 'Currency & Subsequent Treatment: ';
      audit.appendChild(auditTitle);
      audit.appendChild(document.createTextNode(`${c.currencyExplanation}${c.subsequentTreatment ? ` (${c.subsequentTreatment})` : ''}`));

      card.append(badges, cit, actions, audit);

      const addSub = (title, bodyText, openByDefault = false) => {
        if (!bodyText) return;
        const d = document.createElement('details');
        d.className = 'legal-detail';
        if (openByDefault) d.open = true;
        const s = document.createElement('summary');
        s.textContent = title;
        const para = document.createElement('p');
        appendOscolaFormattedText(para, bodyText);
        d.append(s, para);
        card.appendChild(d);
      };

      addSub('Material Facts', c.materialFacts, false);
      addSub('Ratio Decidendi (Binding Principle)', c.ratioDecidendi, true);
      addSub('Notable Obiter Dicta', c.notableObiter, false);
      p.appendChild(card);
    });
  }

  function renderTab2(result) {
    const p = el('tabPanel2');
    p.innerHTML = '';
    if (!result.statutes.length) {
      p.innerHTML = '<div class="card"><p class="muted-small">No statutes returned or Legislation.gov.uk toggle disabled.</p></div>';
      return;
    }

    result.statutes.forEach((s) => {
      const card = document.createElement('div');
      card.className = 'card';
      const badges = document.createElement('div');
      badges.className = 'badge-row';
      const t = document.createElement('span');
      t.className = 'tag tag-navy';
      t.textContent = s.legislationType;
      const st = document.createElement('span');
      st.className = 'currency-badge currency-STRONG_AUTHORITY';
      st.textContent = s.inForceStatus;
      badges.append(t, st);

      const h = document.createElement('div');
      h.className = 'citation-heading';
      h.textContent = s.oscolaCitation;

      const prov = document.createElement('p');
      appendOscolaFormattedText(prov, s.relevantProvisions);

      const actions = document.createElement('div');
      actions.className = 'case-actions';
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn-secondary';
      copyBtn.type = 'button';
      copyBtn.textContent = 'Copy OSCOLA';
      copyBtn.onclick = () => copyText('statute citation', stripMarkdown(s.oscolaCitation));
      actions.appendChild(copyBtn);

      if (isSafeHttpUrl(s.url)) {
        const link = document.createElement('a');
        link.className = 'btn-primary';
        link.style.textDecoration = 'none';
        link.href = s.url;
        link.target = '_blank';
        link.rel = 'noopener noreferrer';
        link.textContent = 'legislation.gov.uk ↗';
        actions.appendChild(link);
      }

      card.append(badges, h, prov, actions);
      p.appendChild(card);
    });
  }

  function renderTab3(result) {
    const p = el('tabPanel3');
    p.innerHTML = '';
    if (!result.commentary.length) {
      p.innerHTML = '<div class="card"><p class="muted-small">No commentary returned or Open-Access Commentary toggle disabled.</p></div>';
      return;
    }

    result.commentary.forEach((item) => {
      const card = document.createElement('div');
      card.className = 'card';
      const badge = document.createElement('span');
      badge.className = 'tag tag-brass';
      badge.textContent = item.sourceType;

      const h = document.createElement('div');
      h.className = 'citation-heading';
      h.textContent = item.title;

      const citBox = document.createElement('div');
      citBox.className = 'audit-box';
      appendOscolaFormattedText(citBox, item.oscolaCitation);

      const body = document.createElement('p');
      appendOscolaFormattedText(body, item.keyTakeaways);

      const actions = document.createElement('div');
      actions.className = 'case-actions';
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn-secondary';
      copyBtn.type = 'button';
      copyBtn.textContent = 'Copy OSCOLA';
      copyBtn.onclick = () => copyText('commentary citation', stripMarkdown(item.oscolaCitation));
      actions.appendChild(copyBtn);

      if (isSafeHttpUrl(item.url)) {
        const link = document.createElement('a');
        link.className = 'btn-primary';
        link.style.textDecoration = 'none';
        link.href = item.url;
        link.target = '_blank';
        link.rel = 'noopener noreferrer';
        link.textContent = 'Open Source ↗';
        actions.appendChild(link);
      }

      card.append(badge, h, citBox, body, actions);
      p.appendChild(card);
    });
  }

  function renderTab4(result) {
    const p = el('tabPanel4');
    p.innerHTML = '';

    const actions = document.createElement('div');
    actions.className = 'case-actions';

    const copyAllBtn = document.createElement('button');
    copyAllBtn.className = 'btn-primary';
    copyAllBtn.type = 'button';
    copyAllBtn.textContent = 'Copy All OSCOLA Tables';
    copyAllBtn.onclick = () => copyText('OSCOLA Footnotes & Tables', buildTablesClipboardText(result));

    const dlBtn = document.createElement('button');
    dlBtn.className = 'btn-secondary';
    dlBtn.type = 'button';
    dlBtn.textContent = 'Download Research Pack (.md)';
    dlBtn.onclick = () => downloadMarkdown(result);

    actions.append(copyAllBtn, dlBtn);
    p.appendChild(actions);

    const addBlock = (title, items, ordered) => {
      const card = document.createElement('div');
      card.className = 'card';
      const h = document.createElement('h3');
      h.textContent = title;
      card.appendChild(h);

      if (!items.length) {
        const empty = document.createElement('p');
        empty.className = 'muted-small';
        empty.textContent = 'None generated for this query.';
        card.appendChild(empty);
      } else {
        const list = document.createElement(ordered ? 'ol' : 'ul');
        list.className = ordered ? 'oscola-ol' : 'oscola-ul';
        items.forEach((item) => {
          const li = document.createElement('li');
          appendOscolaFormattedText(li, item);
          list.appendChild(li);
        });
        card.appendChild(list);
      }
      p.appendChild(card);
    };

    addBlock('1. Numbered OSCOLA Footnotes', result.oscolaFootnotes, true);
    addBlock('2. Alphabetical Table of Cases', result.tableOfCases, false);
    addBlock('3. Alphabetical Table of Legislation', result.tableOfLegislation, false);
  }

  function buildTablesClipboardText(result) {
    return [
      'NUMBERED OSCOLA FOOTNOTES',
      ...result.oscolaFootnotes.map((f, i) => `${i + 1}. ${stripMarkdown(f)}`),
      '',
      'TABLE OF CASES',
      ...result.tableOfCases.map(stripMarkdown),
      '',
      'TABLE OF LEGISLATION',
      ...result.tableOfLegislation.map(stripMarkdown)
    ].join('\n');
  }

  function downloadMarkdown(result) {
    const md = [
      '# English & Welsh Legal Research Pack',
      '',
      '> **Disclaimer:** AI-assisted legal research tool. Always verify citations, subsequent judicial treatment, and statutory currency against official law reports before relying on them in court or formal academic submissions.',
      '',
      `- **Query:** ${result.query}`,
      `- **Mode:** ${result.config.researchMode}`,
      `- **Jurisdiction:** ${result.config.jurisdictionScope}`,
      `- **Model:** ${result.modelUsed}`,
      '',
      '## Executive Summary',
      result.executiveSummary,
      '',
      ...result.analysisSections.flatMap((s) => [`### ${s.heading}`, s.body, '']),
      '## Hierarchical Authorities',
      ...result.cases.flatMap((c) => [
        `### ${c.oscolaCitation}`,
        `- **Tier:** ${c.tierLabel}`,
        `- **Status:** [${c.authorityStatus}] — ${c.currencyExplanation}`,
        `- **Material Facts:** ${c.materialFacts}`,
        `- **Ratio Decidendi:** ${c.ratioDecidendi}`,
        `- **Notable Obiter:** ${c.notableObiter}`,
        ''
      ]),
      '## Applicable Legislation',
      ...result.statutes.map((s) => `- **${s.oscolaCitation}** (${s.inForceStatus}) — ${s.relevantProvisions}`),
      '',
      '## Commentary & Law Reform',
      ...result.commentary.map((c) => `- **${c.oscolaCitation}** — ${c.keyTakeaways}`),
      '',
      '## OSCOLA Footnotes',
      ...result.oscolaFootnotes.map((f, i) => `${i + 1}. ${f}`),
      '',
      '## Table of Cases',
      ...result.tableOfCases.map((c) => `- ${c}`),
      '',
      '## Table of Legislation',
      ...result.tableOfLegislation.map((l) => `- ${l}`)
    ].join('\n');

    const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'ew-legal-research-pack.md';
    a.click();
    URL.revokeObjectURL(url);
    showToast('Downloaded ew-legal-research-pack.md.');
  }

  function activateTab(idx) {
    document.querySelectorAll('.tab-btn').forEach((b, i) => b.classList.toggle('active', i === idx));
    for (let i = 0; i < 5; i++) {
      el(`tabPanel${i}`).classList.toggle('hidden', i !== idx);
    }
  }

  async function renderRecentSearches() {
    const container = el('recentSearchesList');
    const items = await listCachedPacks();
    container.innerHTML = '';
    if (!items.length) {
      container.innerHTML = '<p class="muted-small">No cached research packs yet.</p>';
      return;
    }
    items.forEach((item) => {
      const row = document.createElement('div');
      row.className = 'recent-item';
      const info = document.createElement('div');
      const title = document.createElement('div');
      title.className = 'recent-title';
      title.textContent = item.headline;
      const meta = document.createElement('div');
      meta.className = 'recent-meta';
      meta.textContent = `${item.caseCount} cases · ${item.statuteCount} statutes · 0 tokens`;
      info.append(title, meta);
      info.onclick = () => {
        el('queryInput').value = item.query;
        currentResult = { ...item.result, servedFromCache: true, cachedAt: item.createdAt };
        renderResult(currentResult);
        showToast('Restored cached research pack.');
      };

      const del = document.createElement('button');
      del.className = 'link-btn';
      del.type = 'button';
      del.textContent = '✕';
      del.ariaLabel = 'Delete cached search';
      del.onclick = (e) => {
        e.stopPropagation();
        deleteCachedPack(item.cacheKey);
      };

      row.append(info, del);
      container.appendChild(row);
    });
  }

  // ---- Wire Events ----
  document.addEventListener('DOMContentLoaded', () => {
    loadWorkspacePrefs();
    renderRecentSearches();

    el('mobileControlsBtn').onclick = () => el('sidebarControls').classList.toggle('open');
    document.querySelectorAll('input[name="researchMode"], input[name="jurisdictionScope"], #toggleBailiiTna, #toggleLegislation, #toggleCommentary, #deepAnalysisToggle')
      .forEach((ctrl) => ctrl.addEventListener('change', saveWorkspacePrefs));

    document.querySelectorAll('.chip-btn').forEach((btn) => {
      btn.addEventListener('click', () => {
        const idx = Number(btn.dataset.sample);
        if (SAMPLE_SCENARIOS[idx]) el('queryInput').value = SAMPLE_SCENARIOS[idx];
      });
    });

    el('researchBtn').onclick = () => runResearch(false);
    el('clearQueryBtn').onclick = () => { el('queryInput').value = ''; };
    el('cancelResearchBtn').onclick = () => {
      if (activeAbortController) activeAbortController.abort();
      el('pipelineStatusCard').classList.add('hidden');
      el('researchBtn').disabled = false;
    };

    el('issueSpotterToggle').onclick = () => {
      const body = el('issueSpotterBody');
      const isHidden = body.classList.toggle('hidden');
      el('issueSpotterToggle').setAttribute('aria-expanded', String(!isHidden));
      el('issueSpotterChevron').textContent = isHidden ? '▼' : '▲';
    };

    document.querySelectorAll('.tab-btn').forEach((btn) => {
      btn.addEventListener('click', () => activateTab(Number(btn.dataset.tab)));
    });

    const syncProviderVisibility = (provider) => {
      el('geminiProviderFields').classList.toggle('hidden', provider !== 'gemini');
      el('openAiProviderFields').classList.toggle('hidden', provider !== 'openai_compat');
      el('vaultProviderFields').classList.toggle('hidden', provider !== 'vault');
    };

    const updateFailoverPreview = () => {
      const selectedView = el('apiProviderSelect').value;
      const effectiveProvider = selectedView === 'openai_compat' ? 'openai_compat' : 'gemini';
      const draftChain = buildEfficiencyFailoverChain({
        provider: effectiveProvider,
        geminiKey: el('byokApiKeyInput').value,
        autoFailover: el('autoFailoverToggle').checked,
        oai: {
          baseUrl: el('openAiBaseUrlInput').value,
          model: el('openAiModelInput').value,
          apiKey: el('openAiApiKeyInput').value
        },
        vault: {
          mistral: el('vaultMistralKeyInput').value,
          openrouter: el('vaultOpenRouterKeyInput').value,
          cerebras: el('vaultCerebrasKeyInput').value,
          groq: el('vaultGroqKeyInput').value,
          github: el('vaultGithubKeyInput').value,
          openai: el('vaultOpenAiPaidKeyInput').value,
          anthropic: el('vaultClaudePaidKeyInput').value
        }
      });
      el('failoverOrderPreview').textContent = draftChain.length === 0
        ? 'Add keys below to seamlessly switch when tokens run out.'
        : `Active order (${draftChain.length}): ${draftChain.map((c) => c.label).join(' → ')}`;
    };

    el('byokApiKeyInput').addEventListener('input', () => {
      el('vaultGeminiKeyInput').value = el('byokApiKeyInput').value;
      updateFailoverPreview();
    });
    el('vaultGeminiKeyInput').addEventListener('input', () => {
      el('byokApiKeyInput').value = el('vaultGeminiKeyInput').value;
      updateFailoverPreview();
    });
    [
      'autoFailoverToggle', 'openAiBaseUrlInput', 'openAiModelInput', 'openAiApiKeyInput',
      'vaultMistralKeyInput', 'vaultOpenRouterKeyInput', 'vaultCerebrasKeyInput',
      'vaultGroqKeyInput', 'vaultGithubKeyInput', 'vaultOpenAiPaidKeyInput', 'vaultClaudePaidKeyInput'
    ].forEach((id) => {
      el(id).addEventListener('input', updateFailoverPreview);
      el(id).addEventListener('change', updateFailoverPreview);
    });

    el('apiProviderSelect').onchange = () => {
      syncProviderVisibility(el('apiProviderSelect').value);
      updateFailoverPreview();
    };
    el('presetOpenAiBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://api.openai.com/v1';
      el('openAiModelInput').value = 'gpt-4.1-mini';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetClaudeBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://api.anthropic.com/v1';
      el('openAiModelInput').value = 'claude-sonnet-5-5';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetOpenRouterBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://openrouter.ai/api/v1';
      el('openAiModelInput').value = 'openrouter/free';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetMistralBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://api.mistral.ai/v1';
      el('openAiModelInput').value = 'mistral-small-latest';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetOllamaBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'http://localhost:11434/v1';
      el('openAiModelInput').value = 'llama3.1:8b';
      el('openAiApiKeyInput').value = '';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetLmStudioBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'http://localhost:1234/v1';
      el('openAiModelInput').value = 'local-model';
      el('openAiApiKeyInput').value = '';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetGroqBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://api.groq.com/openai/v1';
      el('openAiModelInput').value = 'openai/gpt-oss-120b';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('loadOpenAiModelsBtn').onclick = async () => {
      const btn = el('loadOpenAiModelsBtn');
      const row = el('liveOpenAiModelsRow');
      btn.disabled = true;
      btn.textContent = 'Loading...';
      row.innerHTML = '';
      try {
        const models = await fetchOpenAiModels({
          baseUrl: el('openAiBaseUrlInput').value.trim(),
          apiKey: el('openAiApiKeyInput').value.trim()
        });
        if (models.length === 0) {
          showToast('No chat models returned from /models.');
        } else {
          if (!models.includes(el('openAiModelInput').value.trim())) {
            el('openAiModelInput').value = models[0];
          }
          models.slice(0, 8).forEach((modelId) => {
            const chip = document.createElement('button');
            chip.type = 'button';
            chip.className = 'chip-btn';
            chip.textContent = modelId;
            chip.onclick = () => { el('openAiModelInput').value = modelId; updateFailoverPreview(); };
            row.appendChild(chip);
          });
        }
      } catch (err) {
        showToast(err.message || 'Failed to load models.');
      } finally {
        btn.disabled = false;
        btn.textContent = 'Load Live Models';
      }
    };

    const openModal = () => {
      const provider = getProvider();
      const oai = getOpenAiConfig();
      const vault = getKeyVault();
      el('apiProviderSelect').value = provider;
      syncProviderVisibility(provider);
      el('autoFailoverToggle').checked = isAutoFailoverEnabled();
      el('geminiGroundingToggle').checked = isGeminiGroundingEnabled();
      el('byokApiKeyInput').value = getByokKey();
      el('vaultGeminiKeyInput').value = getByokKey();
      el('vaultMistralKeyInput').value = vault.mistral;
      el('vaultOpenRouterKeyInput').value = vault.openrouter;
      el('vaultCerebrasKeyInput').value = vault.cerebras;
      el('vaultGroqKeyInput').value = vault.groq;
      el('vaultGithubKeyInput').value = vault.github;
      el('vaultOpenAiPaidKeyInput').value = vault.openai;
      el('vaultClaudePaidKeyInput').value = vault.anthropic;
      el('openAiBaseUrlInput').value = oai.baseUrl;
      el('openAiModelInput').value = oai.model;
      el('openAiApiKeyInput').value = oai.apiKey;
      el('tavilyApiKeyInput').value = getTavilyKey();
      el('corsProxyInput').value = getCorsProxy();
      updateFailoverPreview();
      el('settingsModalBackdrop').classList.remove('hidden');
    };
    el('openSettingsBtn').onclick = openModal;
    el('openSettingsFromErrorBtn').onclick = openModal;
    el('closeSettingsBtn').onclick = () => el('settingsModalBackdrop').classList.add('hidden');
    el('cancelSettingsBtn').onclick = () => el('settingsModalBackdrop').classList.add('hidden');
    el('saveSettingsBtn').onclick = () => {
      const selectedMode = el('apiProviderSelect').value;
      const savedProvider = selectedMode === 'openai_compat' ? 'openai_compat' : 'gemini';
      localStorage.setItem(STORAGE_KEY_PROVIDER, savedProvider);
      localStorage.setItem(STORAGE_KEY_AUTO_FAILOVER, String(el('autoFailoverToggle').checked));
      localStorage.setItem(STORAGE_KEY_GEMINI_GROUNDING, String(el('geminiGroundingToggle').checked));
      localStorage.setItem(STORAGE_KEY_API, el('byokApiKeyInput').value.trim());
      localStorage.setItem(STORAGE_KEY_VAULT, JSON.stringify({
        mistral: el('vaultMistralKeyInput').value.trim(),
        openrouter: el('vaultOpenRouterKeyInput').value.trim(),
        cerebras: el('vaultCerebrasKeyInput').value.trim(),
        groq: el('vaultGroqKeyInput').value.trim(),
        github: el('vaultGithubKeyInput').value.trim(),
        openai: el('vaultOpenAiPaidKeyInput').value.trim(),
        anthropic: el('vaultClaudePaidKeyInput').value.trim()
      }));
      localStorage.setItem(STORAGE_KEY_OAI_BASE, el('openAiBaseUrlInput').value.trim());
      localStorage.setItem(STORAGE_KEY_OAI_MODEL, el('openAiModelInput').value.trim());
      localStorage.setItem(STORAGE_KEY_OAI_KEY, el('openAiApiKeyInput').value.trim());
      localStorage.setItem(STORAGE_KEY_TAVILY, el('tavilyApiKeyInput').value.trim());
      localStorage.setItem(STORAGE_KEY_PROXY, el('corsProxyInput').value.trim());
      sessionGroundingBlocked = false;
      sessionProBlocked = false;
      routeCooldowns.clear();
      updateStatusPill();
      el('settingsModalBackdrop').classList.add('hidden');
      showToast('Settings & Failover Vault saved locally.');
    };

    el('clearCacheBtn').onclick = () => {
      clearAllCachedPacks();
      showToast('Cleared offline IndexedDB cache.');
    };

    // ---- Playbooks, GitHub uk-legal-skills Browser & Document Loader ----
    const normalizeGitHubRawUrl = (rawUrl) => {
      const trimmed = String(rawUrl || '').trim();
      const match = trimmed.match(/^https?:\/\/github\.com\/([^/]+\/[^/]+)\/blob\/([^/]+)\/(.+)$/i);
      return match ? `https://raw.githubusercontent.com/${match[1]}/${match[2]}/${match[3]}` : trimmed;
    };

    const formatSkillTitle = (raw) => String(raw || '')
      .replace(/_/g, '-')
      .split('-')
      .filter(Boolean)
      .map((p) => p.charAt(0).toUpperCase() + p.slice(1))
      .join(' ');

    const parseSkillMarkdown = (rawMarkdown, fallbackName, sourceUrl = '', idOverride = '') => {
      const normalized = String(rawMarkdown || '').replace(/\r\n/g, '\n').trim();
      if (!normalized) throw new Error('Skill markdown file is empty.');
      let fmName = '';
      let fmDesc = '';
      let body = normalized;
      if (normalized.startsWith('---\n')) {
        const endIdx = normalized.indexOf('\n---', 4);
        if (endIdx > 0) {
          const block = normalized.slice(4, endIdx);
          block.split('\n').forEach((line) => {
            const c = line.indexOf(':');
            if (c > 0) {
              const k = line.slice(0, c).trim().toLowerCase();
              const v = line.slice(c + 1).trim().replace(/^["']|["']$/g, '');
              if ((k === 'name' || k === 'title') && !fmName) fmName = v;
              if ((k === 'description' || k === 'summary') && !fmDesc) fmDesc = v;
            }
          });
          body = normalized.slice(endIdx + 4).trim() || normalized;
        }
      }
      const h1 = (body.split('\n').find((l) => l.trim().startsWith('#')) || '').replace(/^#+\s*/, '').trim();
      const name = (fmName || fallbackName || h1 || 'Imported UK Legal Skill').slice(0, 64);
      const description = fmDesc || (body.split('\n').find((l) => {
        const t = l.trim();
        return t && !t.startsWith('#') && !t.startsWith('```');
      }) || '').slice(0, 140);
      const slug = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
      return {
        id: idOverride || `skill:${slug || Date.now()}`,
        name,
        description,
        sourceUrl,
        markdownBody: body.slice(0, 12000)
      };
    };

    const installSkillAndActivate = (skill) => {
      const updated = [skill, ...getImportedSkills().filter((s) => s.id !== skill.id)];
      saveImportedSkills(updated);
      setActiveSkillId(skill.id);
      updateStatusPill();
      renderSavedSkillsList();
      showToast(`Activated Claude skill: ${skill.name}`);
    };

    const renderSavedSkillsList = () => {
      const container = el('savedSkillsList');
      const list = getImportedSkills();
      const activeId = getActiveSkillId();
      container.innerHTML = '';
      if (!list.length) {
        container.innerHTML = '<p class="muted-small">No custom Claude SKILL.md plugins imported yet.</p>';
        return;
      }
      list.forEach((skill) => {
        const isActive = skill.id === activeId;
        const row = document.createElement('div');
        row.className = 'recent-item';
        if (isActive) row.style.borderColor = 'var(--navy)';
        const info = document.createElement('div');
        info.style.flex = '1';
        const title = document.createElement('div');
        title.className = 'recent-title';
        title.textContent = isActive ? `✓ ${skill.name} (Active)` : skill.name;
        const desc = document.createElement('div');
        desc.className = 'recent-meta';
        desc.textContent = skill.description || skill.sourceUrl || 'Imported SKILL.md';
        info.append(title, desc);
        info.onclick = () => {
          setActiveSkillId(isActive ? '' : skill.id);
          updateStatusPill();
          renderSavedSkillsList();
        };
        const del = document.createElement('button');
        del.type = 'button';
        del.className = 'link-btn';
        del.textContent = '✕';
        del.onclick = (e) => {
          e.stopPropagation();
          saveImportedSkills(getImportedSkills().filter((s) => s.id !== skill.id));
          if (getActiveSkillId() === skill.id) setActiveSkillId('');
          updateStatusPill();
          renderSavedSkillsList();
        };
        row.append(info, del);
        container.appendChild(row);
      });
    };

    const renderGithubCatalog = (items) => {
      const container = el('githubSkillsCatalogList');
      const q = (el('skillsFilterInput').value || '').trim().toLowerCase();
      container.innerHTML = '';
      const filtered = items.filter((it) =>
        !q || it.name.toLowerCase().includes(q) || it.path.toLowerCase().includes(q) || (it.description || '').toLowerCase().includes(q)
      );
      if (!filtered.length) {
        container.innerHTML = '<p class="muted-small">No matching skills found.</p>';
        return;
      }
      filtered.slice(0, 30).forEach((entry) => {
        const row = document.createElement('div');
        row.className = 'recent-item';
        const info = document.createElement('div');
        info.style.flex = '1';
        const title = document.createElement('div');
        title.className = 'recent-title';
        title.textContent = `${entry.name} (${entry.category})`;
        const desc = document.createElement('div');
        desc.className = 'recent-meta';
        desc.textContent = entry.description || entry.path;
        info.append(title, desc);

        const useBtn = document.createElement('button');
        useBtn.type = 'button';
        useBtn.className = 'chip-btn';
        useBtn.textContent = 'Use';
        useBtn.onclick = async () => {
          useBtn.disabled = true;
          useBtn.textContent = '…';
          try {
            const resp = await fetch(entry.rawUrl);
            if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
            const md = await resp.text();
            installSkillAndActivate(parseSkillMarkdown(md, entry.name, entry.rawUrl, entry.id));
          } catch (err) {
            showToast(err.message || 'Failed to download skill.');
          } finally {
            useBtn.disabled = false;
            useBtn.textContent = 'Use';
          }
        };
        row.append(info, useBtn);
        container.appendChild(row);
      });
    };

    el('playbookSelect').onchange = () => {
      setActiveSkillId('');
      saveWorkspacePrefs();
      renderSavedSkillsList();
    };

    const openSkillsModal = () => {
      renderSavedSkillsList();
      el('skillsModalBackdrop').classList.remove('hidden');
    };
    el('openSkillsBtn').onclick = openSkillsModal;
    el('sidebarOpenSkillsBtn').onclick = openSkillsModal;
    el('closeSkillsBtn').onclick = () => el('skillsModalBackdrop').classList.add('hidden');
    el('doneSkillsBtn').onclick = () => el('skillsModalBackdrop').classList.add('hidden');

    el('deactivateCustomSkillBtn').onclick = () => {
      setActiveSkillId('');
      updateStatusPill();
      renderSavedSkillsList();
      showToast('Switched back to built-in playbook.');
    };

    el('skillsFilterInput').oninput = () => renderGithubCatalog(cachedGithubCatalog);

    el('fetchGithubSkillsBtn').onclick = async () => {
      const btn = el('fetchGithubSkillsBtn');
      const repoSlug = (el('githubSkillsRepoInput').value || 'davendra/uk-legal-skills').trim().replace(/^\/+|\/+$/g, '');
      btn.disabled = true;
      btn.textContent = 'Loading…';
      try {
        let catalog = [];
        const regResp = await fetch(`https://raw.githubusercontent.com/${repoSlug}/main/registry/skill-registry.json`).catch(() => null);
        if (regResp && regResp.ok) {
          const reg = await regResp.json().catch(() => null);
          const buckets = [
            ...(Array.isArray(reg) ? reg.map((x) => ({ ...x, _cat: 'Skill' })) : []),
            ...((reg?.skills || []).map((x) => ({ ...x, _cat: 'Skill' }))),
            ...((reg?.commands || []).map((x) => ({ ...x, _cat: 'Command' }))),
            ...((reg?.agents || []).map((x) => ({ ...x, _cat: 'Agent' }))),
            ...((reg?.entries || []).map((x) => ({ ...x, _cat: 'Skill' })))
          ];
          catalog = buckets.map((obj) => {
            const p = String(obj.path || obj.file || obj.skillPath || '').trim().replace(/^\/+/, '');
            const slug = String(obj.id || obj.slug || obj.command || obj.name || '').replace(/^\/legal\s+/, '').trim();
            const resolvedPath = p.toLowerCase().endsWith('.md') ? p : (slug ? `skills/${slug}/SKILL.md` : '');
            if (!resolvedPath) return null;
            return {
              id: `gh:${repoSlug}:${resolvedPath}`,
              name: obj.title || obj.name || formatSkillTitle(slug || resolvedPath),
              category: obj.category || obj._cat,
              path: resolvedPath,
              rawUrl: `https://raw.githubusercontent.com/${repoSlug}/main/${resolvedPath}`,
              description: obj.description || obj.summary || ''
            };
          }).filter(Boolean);
        }
        if (catalog.length < 3) {
          const treeResp = await fetch(`https://api.github.com/repos/${repoSlug}/git/trees/main?recursive=1`);
          const treeJson = await treeResp.json().catch(() => ({}));
          if (!treeResp.ok) throw new Error(treeJson?.message || `HTTP ${treeResp.status}`);
          catalog = (treeJson.tree || [])
            .filter((n) => n.type === 'blob' && /\.md$/i.test(n.path || ''))
            .map((n) => {
              const p = n.path;
              let cat = '';
              if (/^skills\/.*\/SKILL\.md$/i.test(p)) cat = 'Skill';
              else if (/^(?:\.claude\/)?commands\//i.test(p)) cat = 'Command';
              else if (/^agents\//i.test(p)) cat = 'Agent';
              else if (/^legal\/SKILL\.md$/i.test(p)) cat = 'Router';
              else return null;
              const rawName = /\/SKILL\.md$/i.test(p) ? p.replace(/\/SKILL\.md$/i, '').split('/').pop() : p.split('/').pop().replace(/\.md$/i, '');
              return {
                id: `gh:${repoSlug}:${p}`,
                name: formatSkillTitle(rawName),
                category: cat,
                path: p,
                rawUrl: `https://raw.githubusercontent.com/${repoSlug}/main/${p}`,
                description: `/legal ${rawName.toLowerCase()} (${cat})`
              };
            })
            .filter(Boolean);
        }
        cachedGithubCatalog = catalog;
        el('skillsFilterInput').classList.remove('hidden');
        renderGithubCatalog(catalog);
        showToast(`Loaded ${catalog.length} plugins from ${repoSlug}.`);
      } catch (err) {
        showToast(err.message || 'Failed to load GitHub skills.');
      } finally {
        btn.disabled = false;
        btn.textContent = 'Fetch Skills';
      }
    };

    el('importSkillUrlBtn').onclick = async () => {
      const rawUrl = normalizeGitHubRawUrl(el('customSkillUrlInput').value);
      if (!isSafeHttpUrl(rawUrl)) {
        showToast('Enter a valid https:// GitHub or raw markdown URL.');
        return;
      }
      const btn = el('importSkillUrlBtn');
      btn.disabled = true;
      try {
        const resp = await fetch(rawUrl);
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        const md = await resp.text();
        const fallback = formatSkillTitle(rawUrl.split('/').filter(Boolean).pop()?.replace(/\.md$/i, '') || 'Custom Skill');
        installSkillAndActivate(parseSkillMarkdown(md, fallback, rawUrl));
        el('customSkillUrlInput').value = '';
      } catch (err) {
        showToast(err.message || 'Failed to import URL.');
      } finally {
        btn.disabled = false;
      }
    };

    el('importSkillFileBtn').onclick = () => el('importSkillFileInput').click();
    el('importSkillFileInput').onchange = async (ev) => {
      const file = ev.target.files?.[0];
      ev.target.value = '';
      if (!file) return;
      try {
        const text = await file.text();
        const fallback = formatSkillTitle(file.name.replace(/\.(md|markdown|txt)$/i, ''));
        installSkillAndActivate(parseSkillMarkdown(text, fallback, `file:${file.name}`));
      } catch (err) {
        showToast(err.message || 'Unable to read markdown file.');
      }
    };

    el('loadDocBtn').onclick = () => el('loadDocFileInput').click();
    el('loadDocFileInput').onchange = async (ev) => {
      const file = ev.target.files?.[0];
      ev.target.value = '';
      if (!file) return;
      try {
        const text = (await file.text()).trim();
        if (!text) {
          showToast('Selected document is empty.');
          return;
        }
        el('queryInput').value = text.slice(0, 24000);
        showToast(`Loaded ${file.name} into query box.`);
      } catch {
        showToast('Unable to read document file.');
      }
    };
  });
})();
