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
  const STORAGE_KEY_PRIORITISE_LOCAL = 'ew_legal_prioritise_local_corpus';
  const DB_NAME = 'ew_legal_research_db';
  const DB_STORE = 'research_packs';
  const DB_CORPUS_STORE = 'local_case_law_corpus';
  const LEXLMS_UK_COURTS_URL = 'https://huggingface.co/datasets/lexlms/lex_files/resolve/main/uk_courts_cases.zip';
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
- Prioritise locally indexed Open Research Corpora & cached offline rulings supplied in STEP 0 first to minimise redundant external web lookups.
- Only cite cases, statutes, paragraph numbers, and URLs relevant to the scenario and verified by supplied STEP 0 local corpora, TNA / GOV.UK Tribunals / Judiciary.uk / legislation.gov.uk feeds, Google Search Grounding, or established English & Welsh authority. Never invent citations, volume numbers, page numbers, or URLs.
- Prioritise caselaw.nationalarchives.gov.uk (newest 2001–present rulings), GOV.UK Tribunals, Courts & Tribunals Judiciary, and legislation.gov.uk first, then bailii.org for older cited precedents and commentary.`;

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

  // ---- IndexedDB Local Cache & Open Research Corpora Vault ----
  function openCacheDb() {
    return new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, 2);
      req.onupgradeneeded = (ev) => {
        const db = ev.target.result;
        if (!db.objectStoreNames.contains(DB_STORE)) {
          const store = db.createObjectStore(DB_STORE, { keyPath: 'cacheKey' });
          store.createIndex('createdAt', 'createdAt', { unique: false });
        }
        if (!db.objectStoreNames.contains(DB_CORPUS_STORE)) {
          const cStore = db.createObjectStore(DB_CORPUS_STORE, { keyPath: 'docKey' });
          cStore.createIndex('corpusName', 'corpusName', { unique: false });
          cStore.createIndex('isUserCorpus', 'isUserCorpus', { unique: false });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  function isPrioritiseLocalCorpusEnabled() {
    const raw = localStorage.getItem(STORAGE_KEY_PRIORITISE_LOCAL);
    return raw === null ? true : raw === 'true';
  }

  function extractYearIntFromText(text) {
    const matches = String(text || '').match(/\b(1[6-9]\d{2}|20[0-2]\d)\b/g);
    if (!matches || !matches.length) return 0;
    return Math.max(...matches.map((m) => parseInt(m, 10) || 0));
  }

  async function computeShortHash(input) {
    try {
      const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(String(input || '')));
      return Array.from(new Uint8Array(buf)).slice(0, 12).map((b) => b.toString(16).padStart(2, '0')).join('');
    } catch {
      let h = 2166136261;
      const s = String(input || '');
      for (let i = 0; i < s.length; i++) {
        h ^= s.charCodeAt(i);
        h = Math.imul(h, 16777619);
      }
      return (h >>> 0).toString(16);
    }
  }

  async function upsertLocalCorpusRecords(records, isUserCorpus) {
    if (!Array.isArray(records) || !records.length) return 0;
    try {
      const db = await openCacheDb();
      const prepared = [];
      for (const rec of records) {
        const cleanTitle = String(rec.title || '').trim().slice(0, 260);
        const cleanExcerpt = String(rec.fullTextExcerpt || '').trim().slice(0, 8000);
        const cleanSummary = String(rec.summary || '').trim().slice(0, 480);
        if (!cleanTitle && !cleanExcerpt) continue;
        const resolvedTitle = cleanTitle || (cleanExcerpt.split(/\r?\n/).find((l) => l.trim()) || 'Untitled Case').slice(0, 120);
        const corpusName = String(rec.corpusName || 'Open Research Corpus').trim().slice(0, 100);
        const citation = String(rec.citation || '').trim().slice(0, 240);
        const url = String(rec.url || '').trim().slice(0, 400);
        const docKey = rec.docKey || await computeShortHash(`${corpusName}|${url}|${resolvedTitle}|${citation}`);
        const decisionYear = Number(rec.decisionYear) > 0
          ? Number(rec.decisionYear)
          : extractYearIntFromText(`${resolvedTitle} ${citation} ${rec.publishedDate || ''}`);
        prepared.push({
          docKey,
          corpusName,
          title: resolvedTitle,
          citation,
          court: String(rec.court || '').trim().slice(0, 120),
          decisionYear,
          publishedDate: String(rec.publishedDate || '').trim().slice(0, 32),
          url,
          summary: cleanSummary || cleanExcerpt.slice(0, 320),
          fullTextExcerpt: cleanExcerpt || resolvedTitle,
          citedCases: String(rec.citedCases || '').trim().slice(0, 500),
          isUserCorpus: Boolean(isUserCorpus),
          addedAtMillis: Date.now()
        });
      }
      if (!prepared.length) return 0;
      await new Promise((resolve, reject) => {
        const tx = db.transaction(DB_CORPUS_STORE, 'readwrite');
        const store = tx.objectStore(DB_CORPUS_STORE);
        prepared.forEach((item) => store.put(item));
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
      });
      return prepared.length;
    } catch {
      return 0;
    }
  }

  async function getLocalCorpusStats() {
    try {
      const db = await openCacheDb();
      const rows = await new Promise((resolve) => {
        const tx = db.transaction(DB_CORPUS_STORE, 'readonly');
        const req = tx.objectStore(DB_CORPUS_STORE).getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      });
      const map = new Map();
      let userCorpusCount = 0;
      let autoCachedCount = 0;
      rows.forEach((r) => {
        if (r.isUserCorpus) userCorpusCount++;
        else autoCachedCount++;
        const prev = map.get(r.corpusName) || { corpusName: r.corpusName, count: 0, isUserCorpus: false };
        prev.count += 1;
        prev.isUserCorpus = prev.isUserCorpus || Boolean(r.isUserCorpus);
        map.set(r.corpusName, prev);
      });
      const buckets = Array.from(map.values()).sort((a, b) =>
        (Number(b.isUserCorpus) - Number(a.isUserCorpus)) || (b.count - a.count) || a.corpusName.localeCompare(b.corpusName)
      );
      return { totalCount: rows.length, userCorpusCount, autoCachedCount, buckets };
    } catch {
      return { totalCount: 0, userCorpusCount: 0, autoCachedCount: 0, buckets: [] };
    }
  }

  function extractFocusedSnippet(text, queryTokens) {
    const clean = String(text || '').replace(/\s+/g, ' ').trim();
    if (clean.length <= 380) return clean;
    const lower = clean.toLowerCase();
    let bestIdx = -1;
    for (const tok of queryTokens) {
      const idx = lower.indexOf(tok.toLowerCase());
      if (idx >= 0 && (bestIdx === -1 || idx < bestIdx)) bestIdx = idx;
    }
    const start = bestIdx > 80 ? bestIdx - 80 : 0;
    const end = Math.min(clean.length, start + 380);
    return `${start > 0 ? '…' : ''}${clean.slice(start, end)}${end < clean.length ? '…' : ''}`;
  }

  async function searchLocalCorpus(queries, maxResults = 6) {
    const stop = new Set(['what', 'when', 'where', 'which', 'would', 'could', 'should', 'under', 'about', 'there', 'their', 'these', 'those', 'england', 'wales', 'claim', 'court']);
    const tokens = Array.from(new Set(
      (queries || [])
        .join(' ')
        .replace(/[^A-Za-z0-9\s]/g, ' ')
        .split(/\s+/)
        .map((t) => t.trim().toLowerCase())
        .filter((t) => t.length >= 3 && !stop.has(t))
    )).slice(0, 12);
    if (!tokens.length) return [];

    try {
      const db = await openCacheDb();
      const rows = await new Promise((resolve) => {
        const tx = db.transaction(DB_CORPUS_STORE, 'readonly');
        const req = tx.objectStore(DB_CORPUS_STORE).getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      });
      if (!rows.length) return [];

      const scored = [];
      for (const r of rows) {
        const haystack = `${r.title} ${r.citation} ${r.court} ${r.summary} ${r.fullTextExcerpt}`.toLowerCase();
        let hits = 0;
        let titleHits = 0;
        const titleLower = `${r.title} ${r.citation}`.toLowerCase();
        for (const tok of tokens) {
          if (haystack.includes(tok)) hits += 1;
          if (titleLower.includes(tok)) titleHits += 2;
        }
        if (hits === 0) continue;
        const score = hits * 3 + titleHits + (r.isUserCorpus ? 4 : 0) + (r.decisionYear >= 2015 ? 2 : 0);
        const snippet = r.summary && r.summary.length >= 80
          ? extractFocusedSnippet(r.summary, tokens)
          : extractFocusedSnippet(r.fullTextExcerpt, tokens);
        const metaParts = [
          r.citation,
          r.court || 'Local Case-Law Corpus',
          r.citedCases ? `Cites: ${r.citedCases.slice(0, 120)}` : ''
        ].filter(Boolean);
        scored.push({
          score,
          decisionYear: r.decisionYear || 0,
          entry: {
            sweepSource: `Local Corpus (${r.corpusName})`,
            title: r.citation && !r.title.includes(r.citation) ? `${r.title} ${r.citation}` : r.title,
            url: r.url || `local://corpus/${encodeURIComponent(r.docKey)}`,
            courtOrType: metaParts.join(' · '),
            published: r.publishedDate || (r.decisionYear > 0 ? String(r.decisionYear) : ''),
            summary: snippet
          }
        });
      }

      scored.sort((a, b) => (b.score - a.score) || (b.decisionYear - a.decisionYear));
      return scored.slice(0, maxResults).map((s) => s.entry);
    } catch {
      return [];
    }
  }

  async function clearLocalCorpusBucket(corpusName = null) {
    try {
      const db = await openCacheDb();
      await new Promise((resolve) => {
        const tx = db.transaction(DB_CORPUS_STORE, 'readwrite');
        const store = tx.objectStore(DB_CORPUS_STORE);
        if (!corpusName) {
          store.clear();
        } else {
          const idx = store.index('corpusName');
          const req = idx.openCursor(IDBKeyRange.only(corpusName));
          req.onsuccess = (ev) => {
            const cursor = ev.target.result;
            if (cursor) {
              cursor.delete();
              cursor.continue();
            }
          };
        }
        tx.oncomplete = () => resolve();
        tx.onerror = () => resolve();
      });
    } catch {
      // Ignore storage deletion failure
    }
  }

  async function parseZipEntries(arrayBuffer) {
    const bytes = new Uint8Array(arrayBuffer);
    const view = new DataView(arrayBuffer);
    const minOff = Math.max(0, bytes.length - 65557);
    let eocdOff = -1;
    for (let i = bytes.length - 22; i >= minOff; i--) {
      if (bytes[i] === 0x50 && bytes[i + 1] === 0x4b && bytes[i + 2] === 0x05 && bytes[i + 3] === 0x06) {
        eocdOff = i;
        break;
      }
    }
    if (eocdOff < 0) throw new Error('Invalid ZIP archive (End of Central Directory not found).');
    const totalEntries = view.getUint16(eocdOff + 10, true);
    let cdOff = view.getUint32(eocdOff + 16, true);
    const decoder = new TextDecoder('utf-8', { fatal: false });
    const out = [];

    for (let n = 0; n < totalEntries && cdOff + 46 <= bytes.length; n++) {
      if (view.getUint32(cdOff, true) !== 0x02014b50) break;
      const method = view.getUint16(cdOff + 10, true);
      const compSize = view.getUint32(cdOff + 20, true);
      const nameLen = view.getUint16(cdOff + 28, true);
      const extraLen = view.getUint16(cdOff + 30, true);
      const commentLen = view.getUint16(cdOff + 32, true);
      const localOff = view.getUint32(cdOff + 42, true);
      const entryName = decoder.decode(bytes.subarray(cdOff + 46, cdOff + 46 + nameLen));
      cdOff += 46 + nameLen + extraLen + commentLen;

      if (entryName.endsWith('/') || !/\.(jsonl|ndjson|json|xml|txt)$/i.test(entryName)) continue;
      if (localOff + 30 > bytes.length || view.getUint32(localOff, true) !== 0x04034b50) continue;
      const lNameLen = view.getUint16(localOff + 26, true);
      const lExtraLen = view.getUint16(localOff + 28, true);
      const dataStart = localOff + 30 + lNameLen + lExtraLen;
      const slice = bytes.subarray(dataStart, Math.min(bytes.length, dataStart + compSize));

      let text = '';
      if (method === 0) {
        text = decoder.decode(slice);
      } else if (method === 8) {
        if (typeof DecompressionStream === 'undefined') {
          throw new Error('This browser lacks DecompressionStream for compressed ZIP entries. Pick an unzipped .jsonl/.json/.xml file.');
        }
        const decompressed = await new Response(new Blob([slice]).stream().pipeThrough(new DecompressionStream('deflate-raw'))).arrayBuffer();
        text = decoder.decode(decompressed);
      } else {
        continue;
      }
      out.push({ name: entryName, text });
    }
    return out;
  }

  function mapJsonObjToCorpusRecord(obj, corpusName, defaultCourt) {
    if (!obj || typeof obj !== 'object') return null;
    const pick = (...keys) => {
      for (const k of keys) {
        const v = obj[k];
        if (v !== undefined && v !== null && String(v).trim() !== '' && String(v) !== 'null') {
          return String(v).trim();
        }
      }
      return '';
    };
    const rawBody = pick('text', 'judgment', 'body', 'full_text', 'content', 'facts', 'summary', 'outcome');
    const cleanBody = rawBody.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
    const rawTitle = pick('title', 'case_name', 'caseName', 'name', 'header', 'case_id', 'id');
    const citation = pick('citation', 'neutral_citation', 'oscolaCitation', 'ref');
    const court = pick('court', 'court_name', 'tribunal', 'jurisdiction', 'source') || defaultCourt;
    const pubDate = pick('date', 'decision_date', 'published_date', 'published');
    const url = pick('url', 'uri', 'link');
    const yearVal = parseInt(pick('year', 'decision_year', 'decisionYear'), 10) || extractYearIntFromText(`${rawTitle} ${citation} ${pubDate}`);
    const citedArr = Array.isArray(obj.cases) ? obj.cases.join('; ') : pick('cited_cases', 'citedCases', 'cases');
    const resolvedTitle = rawTitle || (cleanBody.split(/[.!?\n]/)[0] || '').trim().slice(0, 140);
    if (!resolvedTitle && !cleanBody) return null;
    return {
      corpusName,
      title: resolvedTitle.slice(0, 260),
      citation,
      court,
      decisionYear: yearVal,
      publishedDate: pubDate,
      url,
      summary: cleanBody.slice(0, 420),
      fullTextExcerpt: cleanBody.slice(0, 8000) || resolvedTitle,
      citedCases: citedArr,
      isUserCorpus: true
    };
  }

  function parseCorpusRecordsFromText(text, fileName, corpusName, maxRemaining = 1500) {
    const records = [];
    const lowerName = String(fileName || '').toLowerCase();
    const trimmed = String(text || '').trim();
    if (!trimmed) return records;

    if (lowerName.endsWith('.xml') || trimmed.startsWith('<?xml') || trimmed.includes('<akomaNtoso')) {
      const titleMatch = trimmed.match(/<title\b[^>]*>([\s\S]*?)<\/title>/i) || trimmed.match(/<FRBRname\b[^>]*value=["']([^"']+)["']/i);
      const dateMatch = trimmed.match(/<FRBRdate\b[^>]*date=["']([^"']+)["']/i);
      const courtMatch = trimmed.match(/<uk:court\b[^>]*>([\s\S]*?)<\/uk:court>/i);
      const plain = trimmed.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
      const title = (titleMatch?.[1] || fileName.split('/').pop() || 'LegalDocML Judgment').replace(/<[^>]+>/g, '').trim();
      const cited = extractCitedCasesFromTnaXml(trimmed, title).join('; ');
      records.push({
        corpusName,
        title,
        citation: '',
        court: courtMatch?.[1]?.trim() || 'UK Judgment (LegalDocML XML)',
        decisionYear: extractYearIntFromText(`${title} ${dateMatch?.[1] || ''}`),
        publishedDate: (dateMatch?.[1] || '').slice(0, 10),
        url: '',
        summary: plain.slice(0, 420),
        fullTextExcerpt: plain.slice(0, 8000),
        citedCases: cited,
        isUserCorpus: true
      });
      return records;
    }

    if ((lowerName.endsWith('.json') && (trimmed.startsWith('{') || trimmed.startsWith('['))) || trimmed.startsWith('[')) {
      try {
        const parsed = JSON.parse(trimmed);
        const arr = Array.isArray(parsed)
          ? parsed
          : (parsed.cases || parsed.data || parsed.records || parsed.items || parsed.results || [parsed]);
        for (const item of arr) {
          if (records.length >= maxRemaining) break;
          const mapped = mapJsonObjToCorpusRecord(item, corpusName, 'UK Open Research Corpus');
          if (mapped) records.push(mapped);
        }
        if (records.length) return records;
      } catch {
        // Fall through to JSONL line-by-line parsing
      }
    }

    if (lowerName.endsWith('.jsonl') || lowerName.endsWith('.ndjson') || trimmed.includes('\n{')) {
      const lines = trimmed.split(/\r?\n/);
      for (const line of lines) {
        if (records.length >= maxRemaining) break;
        const s = line.trim();
        if (!s || !s.startsWith('{')) continue;
        try {
          const obj = JSON.parse(s);
          const mapped = mapJsonObjToCorpusRecord(obj, corpusName, 'UK Open Research Corpus');
          if (mapped) records.push(mapped);
        } catch {
          // Skip malformed JSONL line
        }
      }
      if (records.length) return records;
    }

    // Plain-text judgment fallback
    const lines = trimmed.split(/\r?\n/).filter((l) => l.trim());
    const heading = (lines[0] || fileName.split('/').pop() || 'Local Case Document').trim().slice(0, 180);
    const plain = trimmed.replace(/\s+/g, ' ').trim();
    records.push({
      corpusName,
      title: heading,
      citation: '',
      court: 'Local Case Text',
      decisionYear: extractYearIntFromText(heading),
      publishedDate: '',
      url: '',
      summary: plain.slice(0, 420),
      fullTextExcerpt: plain.slice(0, 8000),
      citedCases: '',
      isUserCorpus: true
    });
    return records;
  }

  async function importCorpusFromArrayBuffer(buffer, fileName, corpusName) {
    const cleanName = String(corpusName || 'UK Open Research Corpus').trim() || 'UK Open Research Corpus';
    const allRecords = [];
    const maxBatch = 1500;
    let truncated = false;

    if (String(fileName || '').toLowerCase().endsWith('.zip')) {
      const entries = await parseZipEntries(buffer);
      for (const ent of entries) {
        if (allRecords.length >= maxBatch) {
          truncated = true;
          break;
        }
        const recs = parseCorpusRecordsFromText(ent.text, ent.name, cleanName, maxBatch - allRecords.length);
        allRecords.push(...recs);
      }
    } else {
      const text = new TextDecoder('utf-8', { fatal: false }).decode(buffer);
      const recs = parseCorpusRecordsFromText(text, fileName, cleanName, maxBatch);
      if (recs.length >= maxBatch) truncated = true;
      allRecords.push(...recs);
    }

    const inserted = await upsertLocalCorpusRecords(allRecords, true);
    return { importedCount: inserted, corpusName: cleanName, truncated };
  }

  async function buildCacheKey(query, config) {
    const raw = [
      query.trim().toLowerCase().replace(/\s+/g, ' '),
      config.researchMode,
      config.jurisdictionScope,
      config.bailiiAndTna,
      config.legislationGovUk,
      config.openAccessCommentary,
      config.ukOfficialDatabases !== false,
      config.deepAnalysisPro,
      config.playbook || 'GENERAL_RESEARCH',
      config.activeSkillId || '',
      (config.activeSkillInstructions || '').length,
      String(config.pointInTimeDate || '').trim(),
      Boolean(config.twoStepIssueSpotter)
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
    const rawPit = (el('pointInTimeDateInput')?.value || '').trim();
    const pointInTimeDate = /^\d{4}-\d{2}-\d{2}$/.test(rawPit) ? rawPit : '';
    return {
      researchMode: modeEl ? modeEl.value : 'LAW_STUDENT',
      jurisdictionScope: scopeEl ? scopeEl.value : 'INCLUDE_PERSUASIVE',
      bailiiAndTna: el('toggleBailiiTna').checked,
      legislationGovUk: el('toggleLegislation').checked,
      openAccessCommentary: el('toggleCommentary').checked,
      ukOfficialDatabases: el('toggleUkOfficial') ? el('toggleUkOfficial').checked : true,
      pointInTimeDate,
      deepAnalysisPro: el('deepAnalysisToggle').checked,
      twoStepIssueSpotter: Boolean(el('twoStepIssueSpotterToggle')?.checked),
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
      ukOfficialDatabases: cfg.ukOfficialDatabases,
      pointInTimeDate: (el('pointInTimeDateInput')?.value || '').trim(),
      deepAnalysisPro: cfg.deepAnalysisPro,
      twoStepIssueSpotter: cfg.twoStepIssueSpotter,
      playbook: cfg.playbook
    }));
    updateStatusPill();
    syncWelcomeTileStates();
  }

  function syncWelcomeTileStates() {
    const pitDate = (el('pointInTimeDateInput')?.value || '').trim();
    const pitBtn = el('welcomeTilePitBtn');
    const pitBadge = el('welcomeTilePitBadge');
    if (pitBtn && pitBadge) {
      pitBtn.classList.toggle('selected', Boolean(pitDate));
      pitBadge.textContent = pitDate ? `As at ${pitDate}` : 'Current';
    }
    const ukOfficialChecked = el('toggleUkOfficial') ? el('toggleUkOfficial').checked : true;
    const ukBtn = el('welcomeTileUkOfficialBtn');
    const ukBadge = el('welcomeTileUkOfficialBadge');
    if (ukBtn && ukBadge) {
      ukBtn.classList.toggle('selected', ukOfficialChecked);
      ukBtn.setAttribute('aria-pressed', String(ukOfficialChecked));
      ukBadge.textContent = ukOfficialChecked ? 'Selected' : 'Off';
    }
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
      if (typeof saved.ukOfficialDatabases === 'boolean' && el('toggleUkOfficial')) {
        el('toggleUkOfficial').checked = saved.ukOfficialDatabases;
      }
      if (typeof saved.pointInTimeDate === 'string' && el('pointInTimeDateInput')) {
        el('pointInTimeDateInput').value = saved.pointInTimeDate;
      }
      if (typeof saved.deepAnalysisPro === 'boolean') el('deepAnalysisToggle').checked = saved.deepAnalysisPro;
      if (typeof saved.twoStepIssueSpotter === 'boolean' && el('twoStepIssueSpotterToggle')) {
        el('twoStepIssueSpotterToggle').checked = saved.twoStepIssueSpotter;
      }
      if (saved.playbook && LEGAL_PLAYBOOKS[saved.playbook]) el('playbookSelect').value = saved.playbook;
    } catch {
      // Ignore malformed stored preferences
    }
    syncPlaybookSidebarUi();
    updateStatusPill();
    syncWelcomeTileStates();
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
        openrouter: String(parsed.openrouter || '').trim(),
        nvidia: String(parsed.nvidia || '').trim(),
        cloudflareAccountId: String(parsed.cloudflareAccountId || '').trim(),
        cloudflareToken: String(parsed.cloudflareToken || '').trim(),
        groq: String(parsed.groq || '').trim()
      };
    } catch {
      return { openrouter: '', nvidia: '', cloudflareAccountId: '', cloudflareToken: '', groq: '' };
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

    addCandidate({ id: 'gemini', label: 'Google AI Studio', isGemini: true, apiKey: geminiKey });
    addCandidate({ id: 'openrouter', label: 'OpenRouter Free', isGemini: false, baseUrl: 'https://openrouter.ai/api/v1', modelName: 'openrouter/free', apiKey: vault.openrouter });
    addCandidate({ id: 'nvidia_nim', label: 'NVIDIA NIM', isGemini: false, baseUrl: 'https://integrate.api.nvidia.com/v1', modelName: 'meta/llama-3.3-70b-instruct', apiKey: vault.nvidia });
    if (vault.cloudflareAccountId && vault.cloudflareToken) {
      addCandidate({
        id: 'cloudflare_ai',
        label: 'Cloudflare Workers AI',
        isGemini: false,
        baseUrl: `https://api.cloudflare.com/client/v4/accounts/${vault.cloudflareAccountId.trim()}/ai/v1`,
        modelName: '@cf/meta/llama-3.3-70b-instruct-fp8-fast',
        apiKey: vault.cloudflareToken
      });
    }
    addCandidate({ id: 'groq', label: 'Groq Cloud', isGemini: false, baseUrl: 'https://api.groq.com/openai/v1', modelName: 'openai/gpt-oss-120b', apiKey: vault.groq });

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
    const explicitActKeywords = Array.from(new Set(actMatches.map((a) => a.replace(/\s+Act\s+\d{4}$/i, '').trim()).filter(Boolean))).slice(0, 3);
    const lower = query.toLowerCase();

    const matchesLegalTrigger = (lowerText, trigger) => {
      const isPrefix = trigger.endsWith('*');
      const clean = isPrefix ? trigger.slice(0, -1) : trigger;
      const escaped = clean.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      const re = new RegExp(isPrefix ? `\\b${escaped}` : `\\b${escaped}\\b`, 'i');
      return re.test(lowerText);
    };

    const synonymRules = [
      {
        triggers: ['tenancy deposit', 'rental deposit', 'deposit protection', 'landlord', 'tenant', 'tenancy', 'rent', 'evict*', 'section 21', 's 21', 'changed the locks', 'locked out'],
        doctrine: 'Residential tenancy & deposit protection',
        cause: 'Housing Act 2004 ss 213–215; Protection from Eviction Act 1977',
        statQuery: 'Housing Act 2004 tenancy deposit Protection from Eviction',
        commonQuery: 'Street v Mountford residential tenancy unlawful eviction',
        keywords: ['Housing', 'Protection from Eviction', 'Tenant Fees']
      },
      {
        triggers: ['mould', 'mold', 'damp', 'disrepair', 'leak', 'boiler', 'unfit', 'habitation'],
        doctrine: 'Housing disrepair & fitness for human habitation',
        cause: 'Homes (Fitness for Human Habitation) Act 2018; Landlord and Tenant Act 1985 s 11',
        statQuery: 'Landlord and Tenant Act 1985 fitness human habitation',
        commonQuery: 'Southwark LBC v Mills repairing covenant disrepair',
        keywords: ['Landlord and Tenant', 'Homes (Fitness for Human Habitation)']
      },
      {
        triggers: ['fired', 'sacked', 'dismiss*', 'redundant', 'redundancy', 'whistleblow*', 'employment tribunal', 'constructive dismissal', 'resign*'],
        doctrine: 'Unfair dismissal & workplace protections',
        cause: 'Employment Rights Act 1996 unfair dismissal / s 43A whistleblowing',
        statQuery: 'Employment Rights Act 1996 unfair dismissal whistleblowing',
        commonQuery: 'Malik v BCCI constructive dismissal trust and confidence',
        keywords: ['Employment Rights'],
        limitation: 'Employment Tribunal: 3 months less 1 day (ACAS early conciliation required)'
      },
      {
        triggers: ['discriminat*', 'harass*', 'disability', 'reasonable adjustment*', 'pregnant', 'maternity', 'race discrimination', 'racial', 'sex discrimination', 'age discrimination', 'equal pay', 'protected characteristic*', 'equality act'],
        doctrine: 'Equality & unlawful discrimination',
        cause: 'Equality Act 2010 direct/indirect discrimination & s 20 adjustments',
        statQuery: 'Equality Act 2010 discrimination reasonable adjustments',
        commonQuery: 'Chief Constable of West Yorkshire v Khan Equality Act',
        keywords: ['Equality'],
        limitation: 'Equality Act claim: 3 months (ET) or 6 months (County Court)'
      },
      {
        triggers: ['contractor', 'ir35', 'freelance*', 'personal service company', 'substitution', 'self-employed', 'gig economy', 'off-payroll'],
        doctrine: 'Employment status & off-payroll IR35',
        cause: 'ITEPA 2003 Pt 2 Ch 8/10; Employment Rights Act 1996 s 230',
        statQuery: 'ITEPA 2003 off-payroll employment status substitution',
        commonQuery: 'Autoclenz Ready Mixed Concrete Uber BV v Aslam',
        keywords: ['Income Tax (Earnings and Pensions)', 'Employment Rights']
      },
      {
        triggers: ['faulty', 'refund', 'defective goods', 'defective product', 'defective item', 'satisfactory quality', 'fit for purpose', 'not as described', 'warranty', 'consumer rights', 'refused to repair', 'repair or replacement'],
        doctrine: 'Consumer goods & statutory implied quality',
        cause: 'Consumer Rights Act 2015 ss 9–11, 20–24, 49, 62',
        statQuery: 'Consumer Rights Act 2015 satisfactory quality refund',
        commonQuery: 'Cavendish Square Holding Makdessi unfair contract terms',
        keywords: ['Consumer Rights']
      },
      {
        triggers: ['unsolicited', 'silence', 'invoice', 'inertia selling', 'offer*', 'accept*', 'postal rule', 'revocation', 'counter-offer'],
        doctrine: 'Contract formation, acceptance by silence & inertia selling',
        cause: 'Consumer Contracts Regulations 2013; Consumer Rights Act 2015',
        statQuery: 'Consumer Contracts Regulations inertia selling unsolicited goods',
        commonQuery: 'Felthouse v Bindley Brogden acceptance by conduct silence',
        keywords: ['Consumer Rights', 'Consumer Contracts']
      },
      {
        triggers: ['indemnity', 'liability cap', 'exclusion clause', 'limitation of liability', 'penalty clause', 'liquidated damages', 'auto-renew*', 'misrepresent*', 'misleading', 'false statement'],
        doctrine: 'Contractual risk allocation, exclusion clauses & misrepresentation',
        cause: 'Unfair Contract Terms Act 1977; Misrepresentation Act 1967',
        statQuery: 'Unfair Contract Terms Act 1977 Misrepresentation Act 1967',
        commonQuery: 'Triple Point Technology Makdessi penalty exclusion clause',
        keywords: ['Unfair Contract Terms', 'Misrepresentation']
      },
      {
        triggers: ['negligen*', 'dry rot', 'surveyor', 'valuer', 'slipped', 'tripped', 'fell over', 'trip hazard', 'slip hazard', 'personal injury', 'injured', 'duty of care', 'medical negligence', 'clinical negligence'],
        doctrine: "Negligence, occupiers' liability & duty of care",
        cause: "Occupiers' Liability Act 1957; Latent Damage Act 1986",
        statQuery: 'Occupiers Liability Act 1957 Limitation Act 1980 latent damage',
        commonQuery: 'Caparo Robinson v Chief Constable duty of care negligence',
        keywords: ["Occupiers' Liability", 'Limitation'],
        limitation: 'Limitation Act 1980: 3 yrs personal injury (s 11); 6 yrs tort / 3 yrs latent knowledge (ss 2, 14A)'
      },
      {
        triggers: ['gdpr', 'data breach', 'personal data', 'privacy', 'ico', 'leaked', 'cctv', 'surveillance', 'dsar'],
        doctrine: 'Data protection & misuse of private information',
        cause: 'UK GDPR; Data Protection Act 2018 s 168',
        statQuery: 'Data Protection Act 2018 UK GDPR compensation breach',
        commonQuery: 'Lloyd v Google Vidal-Hall misuse of private information',
        keywords: ['Data Protection']
      },
      {
        triggers: ['defam*', 'libel', 'slander', 'reputation', 'defamatory review', 'fake review', 'online accusation'],
        doctrine: 'Defamation & serious harm threshold',
        cause: 'Defamation Act 2013 ss 1–4',
        statQuery: 'Defamation Act 2013 serious harm honest opinion',
        commonQuery: 'Lachaux v Independent Print serious harm defamation',
        keywords: ['Defamation'],
        limitation: 'Limitation Act 1980 s 4A: 1 year strict limitation for defamation'
      },
      {
        triggers: ['council', 'local authority', 'home office', 'secretary of state', 'judicial review', 'planning permission', 'planning appeal', 'unlawful decision', 'ultra vires'],
        doctrine: 'Public law judicial review & procedural fairness',
        cause: 'Senior Courts Act 1981 s 31; Human Rights Act 1998',
        statQuery: 'Senior Courts Act 1981 judicial review Human Rights Act',
        commonQuery: 'Wednesbury GCHQ Padfield judicial review illegality',
        keywords: ['Senior Courts', 'Human Rights'],
        limitation: 'CPR r 54.5: Judicial review must be filed promptly and within 3 months (6 weeks planning)'
      },
      {
        triggers: ['noise', 'smell', 'boundary', 'fence', 'right of way', 'easement', 'trespass*', 'neighbour', 'neighbor', 'overhang*'],
        doctrine: 'Private nuisance, trespass & easements',
        cause: 'Law of Property Act 1925 s 62; common law nuisance',
        statQuery: 'Law of Property Act 1925 easement boundary nuisance',
        commonQuery: 'Fearn v Tate Gallery Coventry v Lawrence private nuisance',
        keywords: ['Law of Property']
      },
      {
        triggers: ['last will', 'under a will', 'in the will', 'made a will', 'make a will', 'wills', 'probate', 'deceased estate', "deceased's estate", 'residuary estate', 'net estate', 'inherit*', 'executor', 'dependant', 'disinherit*', 'intestacy', 'intestate', 'testamentary'],
        doctrine: 'Succession, wills & family provision',
        cause: 'Inheritance (Provision for Family and Dependants) Act 1975',
        statQuery: 'Inheritance Provision for Family and Dependants Act 1975',
        commonQuery: 'Ilott v The Blue Cross testamentary freedom family provision',
        keywords: ['Inheritance (Provision for Family and Dependants)', 'Wills'],
        limitation: '1975 Act s 4: 6 months from grant of probate/representation'
      },
      {
        triggers: ['divorce', 'matrimonial', 'spouse', 'maintenance', 'custody', 'child arrangements', 'prenup*'],
        doctrine: 'Matrimonial financial remedies & family law',
        cause: 'Matrimonial Causes Act 1973 s 25; Children Act 1989',
        statQuery: 'Matrimonial Causes Act 1973 financial remedy sharing',
        commonQuery: 'White v White Miller Radmacher financial provision',
        keywords: ['Matrimonial Causes', 'Children']
      },
      {
        triggers: ['bankrupt*', 'insolven*', 'winding up', 'statutory demand', 'liquidat*', 'administrator', 'creditor'],
        doctrine: 'Insolvency & corporate rescue',
        cause: 'Insolvency Act 1986',
        statQuery: 'Insolvency Act 1986 statutory demand winding up',
        commonQuery: 'Sequana BTI 2014 creditor duty insolvency',
        keywords: ['Insolvency']
      },
      {
        triggers: ['arrest*', 'police', 'assault', 'self-defence', 'self defence', 'theft', 'stolen', 'fraud', 'stop and search'],
        doctrine: 'Criminal liability, police powers & defences',
        cause: 'PACE 1984; Offences Against the Person Act 1861; Theft Act 1968',
        statQuery: 'Police and Criminal Evidence Act 1984 Theft Act 1968',
        commonQuery: 'Ivey v Genting R v Ghosh R v Ireland dishonesty assault',
        keywords: ['Police and Criminal Evidence', 'Theft', 'Fraud']
      },
      {
        triggers: ['wales', 'welsh', 'cardiff', 'swansea', 'senedd', 'occupation contract', 'renting homes'],
        doctrine: 'Devolved Welsh housing & Senedd legislation',
        cause: 'Renting Homes (Wales) Act 2016',
        statQuery: 'Renting Homes Wales Act 2016 occupation contract',
        commonQuery: 'Renting Homes Wales Act possession notice written statement',
        keywords: ['Renting Homes (Wales)']
      }
    ];

    const matchedRules = synonymRules.filter((rule) => rule.triggers.some((t) => matchesLegalTrigger(lower, t)));
    const tokens = query
      .replace(/[^A-Za-z0-9\s]/g, ' ')
      .split(/\s+/)
      .map((w) => w.trim())
      .filter((w) => w.length >= 4 && !stopWords.has(w.toLowerCase()));
    const uniqueTokens = Array.from(new Set(tokens));
    const rawQ1 = uniqueTokens.slice(0, 5).join(' ') || query.slice(0, 60);
    const rawQ2 = uniqueTokens.slice(3, 8).join(' ');
    const statutorySearchQueries = Array.from(new Set([...matchedRules.map((r) => r.statQuery), rawQ1].filter(Boolean))).slice(0, 2);
    const commonLawSearchQueries = Array.from(new Set([...matchedRules.map((r) => r.commonQuery), rawQ2].filter(Boolean))).slice(0, 2);
    const mergedKw = Array.from(new Set([...explicitActKeywords, ...matchedRules.flatMap((r) => r.keywords)]));
    const statuteTitleKeywords = (mergedKw.length ? mergedKw : uniqueTokens.slice(0, 2)).slice(0, 4);

    return {
      chronologicalMaterialFacts: [],
      legalDoctrinesAndIssues: Array.from(new Set(matchedRules.map((r) => r.doctrine))).slice(0, 4),
      causesOfActionAndProtections: Array.from(new Set(matchedRules.map((r) => r.cause).filter(Boolean))).slice(0, 4),
      limitationAlerts: Array.from(new Set(matchedRules.map((r) => r.limitation).filter(Boolean))).slice(0, 3),
      statutorySearchQueries,
      commonLawSearchQueries,
      statuteTitleKeywords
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

  function parseGovUkSearchJson(data, courtLabel) {
    const arr = Array.isArray(data?.results) ? data.results : [];
    return arr
      .map((item) => {
        const title = String(item?.title || '').trim();
        if (!title) return null;
        const rawLink = String(item?.link || '').trim();
        const url = /^https?:\/\//i.test(rawLink) ? rawLink : (rawLink.startsWith('/') ? `https://www.gov.uk${rawLink}` : '');
        const desc = String(item?.description || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 320);
        const ts = String(item?.public_timestamp || '').slice(0, 10);
        return {
          sweepSource: 'GOV.UK Official Tribunals API',
          title,
          url,
          courtOrType: courtLabel,
          published: ts,
          summary: desc
        };
      })
      .filter(Boolean);
  }

  async function fetchGovUkTribunalDecisions(query, proxy, signal, countPerType = 3) {
    const cleaned = String(query || '').trim().slice(0, 80);
    const docTypes = [
      ['employment_tribunal_decision', 'Employment Tribunal (GOV.UK)'],
      ['tax_tribunal_decision', 'Tax & Chancery Tribunal (GOV.UK)'],
      ['utaac_decision', 'Upper Tribunal (Administrative Appeals)']
    ];
    try {
      const lists = await Promise.all(
        docTypes.map(async ([docType, label]) => {
          const base = `https://www.gov.uk/api/search.json?filter_content_store_document_type=${docType}&count=${countPerType}`;
          const target = cleaned
            ? `${base}&q=${encodeURIComponent(cleaned)}`
            : `${base}&order=-public_timestamp`;
          const res = await fetch(applyProxy(target, proxy), { signal, headers: { Accept: 'application/json' } }).catch(() => null);
          if (!res || !res.ok) return [];
          const json = await res.json().catch(() => null);
          return json ? parseGovUkSearchJson(json, label) : [];
        })
      );
      const seen = new Set();
      return lists.flat().filter((item) => {
        const k = item.url || item.title.toLowerCase();
        if (seen.has(k)) return false;
        seen.add(k);
        return true;
      }).slice(0, cleaned ? 6 : 45);
    } catch {
      return [];
    }
  }

  function parseJudiciaryWpJson(arr) {
    if (!Array.isArray(arr)) return [];
    return arr
      .map((obj) => {
        const rawTitle = String(obj?.title?.rendered || '');
        const title = rawTitle.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
        const link = String(obj?.link || '').trim();
        if (!title || !link) return null;
        const date = String(obj?.date || '').slice(0, 10);
        const rawExcerpt = String(obj?.excerpt?.rendered || '');
        const summary = rawExcerpt.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 320);
        return {
          sweepSource: 'Courts & Tribunals Judiciary',
          title,
          url: link,
          courtOrType: 'Judiciary.uk Judgment / Practice Note',
          published: date,
          summary
        };
      })
      .filter(Boolean);
  }

  async function fetchJudiciaryUkDecisions(query, proxy, signal, perPage = 4) {
    const cleaned = String(query || '').trim().slice(0, 70);
    const target = cleaned
      ? `https://www.judiciary.uk/wp-json/wp/v2/posts?search=${encodeURIComponent(cleaned)}&per_page=${perPage}`
      : `https://www.judiciary.uk/wp-json/wp/v2/posts?per_page=${perPage}`;
    try {
      const res = await fetch(applyProxy(target, proxy), { signal, headers: { Accept: 'application/json' } }).catch(() => null);
      if (!res || !res.ok) return [];
      const arr = await res.json().catch(() => []);
      return parseJudiciaryWpJson(arr);
    } catch {
      return [];
    }
  }

  async function fetchEurLexRetainedEuIfRelevant(framing, scope, proxy, signal) {
    if (scope !== 'INCLUDE_PERSUASIVE') return [];
    const combined = [...(framing.statutorySearchQueries || []), ...(framing.commonLawSearchQueries || []), ...(framing.legalDoctrinesAndIssues || [])]
      .join(' ')
      .toLowerCase();
    const euTerms = ['gdpr', 'regulation', 'directive', 'cjeu', 'ecj', 'retained', 'assimilated', 'rome', 'brussels', 'data protection', 'european'];
    if (!euTerms.some((t) => combined.includes(t))) return [];
    const kw = (String(framing.statutorySearchQueries?.[0] || '').replace(/[^A-Za-z0-9\s]/g, ' ').split(/\s+/).find((w) => w.length >= 4) || '').toLowerCase();
    if (!kw) return [];

    const sparql = `PREFIX cdm: <http://publications.europa.eu/ontology/cdm#>\nSELECT ?work ?title ?date WHERE {\n  ?work cdm:work_date_document ?date .\n  ?exp cdm:expression_belongs_to_work ?work .\n  ?exp cdm:expression_uses_language <http://publications.europa.eu/resource/authority/language/ENG> .\n  ?exp cdm:expression_title ?title .\n  FILTER(CONTAINS(LCASE(STR(?title)), "${kw}"))\n}\nORDER BY DESC(?date)\nLIMIT 4`;
    try {
      const url = `https://publications.europa.eu/webapi/rdf/sparql?query=${encodeURIComponent(sparql)}&format=application%2Fsparql-results%2Bjson`;
      const res = await fetch(applyProxy(url, proxy), { signal, headers: { Accept: 'application/sparql-results+json, application/json' } }).catch(() => null);
      if (!res || !res.ok) return [];
      const data = await res.json().catch(() => null);
      const bindings = Array.isArray(data?.results?.bindings) ? data.results.bindings : [];
      return bindings
        .map((b) => {
          const workUri = String(b?.work?.value || '').trim();
          const title = String(b?.title?.value || '').trim().slice(0, 220);
          const date = String(b?.date?.value || '').slice(0, 10);
          if (!title || !workUri) return null;
          return {
            sweepSource: 'EUR-Lex SPARQL (Tier 5 Persuasive / Retained EU)',
            title,
            url: workUri,
            courtOrType: 'EU / CJEU (Persuasive / REULA 2023)',
            published: date,
            summary: 'Retained / pre-2021 EU source (assess under Retained EU Law (Revocation and Reform) Act 2023).'
          };
        })
        .filter(Boolean);
    } catch {
      return [];
    }
  }

  function shouldQueryHmrc(lowerText) {
    const terms = ['tax', 'hmrc', 'ir35', 'vat', 'paye', 'income', 'capital gain', 'inheritance', 'stamp duty', 'off-payroll', 'itepa', 'contractor', 'self-employed', 'employment status', 'revenue'];
    return terms.some((t) => lowerText.includes(t));
  }

  function shouldQueryGazette(lowerText) {
    const terms = ['insolvency', 'bankrupt', 'winding up', 'winding-up', 'liquidation', 'liquidator', 'administrator', 'creditor', 'statutory demand', 'probate', 'gazette', 'dissolved', 'receivership'];
    return terms.some((t) => lowerText.includes(t));
  }

  async function fetchHmrcManuals(query, proxy, signal) {
    const cleaned = String(query || '').trim().slice(0, 75);
    if (!cleaned) return [];
    const url = `https://www.gov.uk/api/search.json?q=${encodeURIComponent(cleaned)}&filter_format=hmrc_manual&filter_format=hmrc_manual_section&count=4`;
    try {
      const res = await fetch(applyProxy(url, proxy), { signal, headers: { Accept: 'application/json' } }).catch(() => null);
      if (!res || !res.ok) return [];
      const json = await res.json().catch(() => null);
      return json
        ? parseGovUkSearchJson(json, 'HMRC Internal Manual (GOV.UK)').map((e) => ({ ...e, sweepSource: 'HMRC Internal Manuals API' }))
        : [];
    } catch {
      return [];
    }
  }

  function parseHansardJson(data) {
    const arr = Array.isArray(data) ? data : (Array.isArray(data?.Results) ? data.Results : (Array.isArray(data?.results) ? data.results : []));
    return arr
      .map((item) => {
        const debateTitle = String(item?.DebateSection || item?.Title || '').trim();
        const member = String(item?.MemberName || item?.AttributedTo || '').trim();
        const house = String(item?.House || '').trim();
        const date = String(item?.SittingDate || '').slice(0, 10);
        const rawText = String(item?.ContributionTextFull || item?.ContributionText || item?.Value || '');
        const cleanExcerpt = rawText.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 300);
        const extId = String(item?.DebateSectionExtId || '').trim();
        const rawUrl = String(item?.Url || '').trim();
        const resolvedUrl = isSafeHttpUrl(rawUrl)
          ? rawUrl
          : (extId && date.length === 10
              ? `https://hansard.parliament.uk/${/^lords$/i.test(house) ? 'Lords' : 'Commons'}/${date}/debates/${extId}`
              : 'https://hansard.parliament.uk/');
        const title = [debateTitle, member ? `(${member})` : ''].filter(Boolean).join(' ').trim() || 'Hansard Parliamentary Contribution';
        if (!cleanExcerpt && !debateTitle) return null;
        return {
          sweepSource: 'UK Parliament Hansard (Spoken Debates)',
          title,
          url: resolvedUrl,
          courtOrType: house ? `Hansard · House of ${house}` : 'UK Parliament Hansard',
          published: date,
          summary: cleanExcerpt
        };
      })
      .filter(Boolean)
      .slice(0, 5);
  }

  async function fetchHansardDebates(query, proxy, signal) {
    const cleaned = String(query || '').trim().slice(0, 70);
    if (!cleaned) return [];
    const url = `https://hansard-api.parliament.uk/search/contributions/Spoken.json?queryParameters.searchTerm=${encodeURIComponent(cleaned)}&queryParameters.take=5&queryParameters.orderBy=SittingDateDesc`;
    try {
      const res = await fetch(applyProxy(url, proxy), { signal, headers: { Accept: 'application/json' } }).catch(() => null);
      if (!res || !res.ok) return [];
      const json = await res.json().catch(() => null);
      return json ? parseHansardJson(json) : [];
    } catch {
      return [];
    }
  }

  function parseWrittenStatementsJson(data) {
    const arr = Array.isArray(data) ? data : (Array.isArray(data?.results) ? data.results : (Array.isArray(data?.Results) ? data.Results : []));
    return arr
      .map((wrapper) => {
        const item = wrapper?.value || wrapper;
        if (!item) return null;
        const rawTitle = String(item.title || '').trim();
        const uin = String(item.uin || '').trim();
        const id = Number(item.id || 0);
        const house = String(item.house || '').trim();
        const date = String(item.dateMade || '').slice(0, 10);
        const memberName = String(item.answeringMember?.name || item.memberName || '').trim();
        const cleanText = String(item.statementText || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 300);
        const resolvedUrl = (uin && date.length === 10)
          ? `https://questions-statements.parliament.uk/written-statements/detail/${date}/${uin}`
          : (id > 0 ? `https://questions-statements-api.parliament.uk/api/writtenstatements/statements/${id}` : 'https://questions-statements.parliament.uk/');
        const title = [rawTitle, uin ? `[${uin}]` : '', memberName ? `(${memberName})` : ''].filter(Boolean).join(' ').trim() || 'Parliamentary Written Ministerial Statement';
        if (!rawTitle && !cleanText) return null;
        return {
          sweepSource: 'UK Parliament Written Statements',
          title,
          url: resolvedUrl,
          courtOrType: house ? `Written Statement · ${house}` : 'UK Parliament Written Statement',
          published: date,
          summary: cleanText
        };
      })
      .filter(Boolean)
      .slice(0, 3);
  }

  async function fetchWrittenStatements(query, proxy, signal) {
    const cleaned = String(query || '').trim().slice(0, 70);
    if (!cleaned) return [];
    const url = `https://questions-statements-api.parliament.uk/api/writtenstatements/statements?searchTerm=${encodeURIComponent(cleaned)}&take=3`;
    try {
      const res = await fetch(applyProxy(url, proxy), { signal, headers: { Accept: 'application/json' } }).catch(() => null);
      if (!res || !res.ok) return [];
      const json = await res.json().catch(() => null);
      return json ? parseWrittenStatementsJson(json) : [];
    } catch {
      return [];
    }
  }

  async function fetchGazetteNotices(query, proxy, signal) {
    const cleaned = String(query || '').trim().slice(0, 70);
    if (!cleaned) return [];
    const url = `https://www.thegazette.co.uk/all-notices/notice.data.feed?text=${encodeURIComponent(cleaned)}`;
    return fetchFeedSafe(url, proxy, 'The Gazette Official Notices', 'Official Statutory Notice', 3, signal);
  }

  function buildLegislationPointInTimeUrls(baseUrl, date) {
    const cleanDate = String(date || '').trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(cleanDate)) return null;
    const m = String(baseUrl || '').trim().match(/legislation\.gov\.uk\/([a-z]+)\/(\d{4})\/(\d+)/i);
    if (!m) return null;
    const htmlUrl = `https://www.legislation.gov.uk/${m[1].toLowerCase()}/${m[2]}/${m[3]}/${cleanDate}`;
    return { htmlUrl, xmlUrl: `${htmlUrl}/data.xml` };
  }

  async function enrichLegislationAtPointInTime(entries, date, proxy, signal) {
    return Promise.all(
      entries.map(async (entry, idx) => {
        if (idx >= 3) return entry;
        const urls = buildLegislationPointInTimeUrls(entry.url, date);
        if (!urls) return entry;
        try {
          const res = await fetch(applyProxy(urls.xmlUrl, proxy), { signal, headers: { Accept: 'application/xml, text/xml' } }).catch(() => null);
          if (!res || !res.ok) return entry;
          const xml = await res.text();
          const excerpt = xml.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 420);
          return {
            ...entry,
            title: `${entry.title} [As at ${date}]`,
            url: urls.htmlUrl,
            published: date,
            summary: excerpt ? `Point-in-time snapshot (${date}): ${excerpt}` : entry.summary
          };
        } catch {
          return entry;
        }
      })
    );
  }

  async function fetchPointInTimeStatuteSnapshot(statuteUrl, date, proxy) {
    const urls = buildLegislationPointInTimeUrls(statuteUrl, date);
    if (!urls) return null;
    try {
      const res = await fetch(applyProxy(urls.xmlUrl, proxy), { headers: { Accept: 'application/xml, text/xml' } }).catch(() => null);
      if (!res || !res.ok) return null;
      const xml = await res.text();
      const text = xml.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 1600);
      return { htmlUrl: urls.htmlUrl, excerpt: text };
    } catch {
      return null;
    }
  }

  function classifyCitationContext(snippet) {
    const lower = String(snippet || '').toLowerCase();
    const adverse = ['overruled', 'not followed', 'declined to follow', 'disapproved', 'no longer good law', 'doubted', 'departed from', 'per incuriam', 'superseded'];
    const qualified = ['distinguished', 'confined', 'explained', 'qualified', 'questioned', 'modified'];
    const positive = ['applied', 'followed', 'affirmed', 'approved', 'endorsed', 'reaffirmed', 'upheld'];
    if (adverse.some((t) => lower.includes(t))) return { tag: 'Adverse / Overruled Signal', severity: 3 };
    if (qualified.some((t) => lower.includes(t))) return { tag: 'Distinguished / Qualified', severity: 2 };
    if (positive.some((t) => lower.includes(t))) return { tag: 'Applied / Followed', severity: 1 };
    return { tag: 'Cited', severity: 0 };
  }

  function resolveOverallCitatorStatus(citingCases) {
    if (!citingCases.length) return { code: 'NO_ADVERSE_FOUND', label: 'NO ADVERSE TNA SIGNAL FOUND', tone: 'good' };
    const maxSev = Math.max(...citingCases.map((c) => classifyCitationContext(`${c.treatmentTag} ${c.contextSnippet}`).severity));
    if (maxSev >= 3) return { code: 'ADVERSE_SIGNAL_CAUTION', label: 'CAUTION — OVERRULED / DOUBTED SIGNAL', tone: 'adverse' };
    if (maxSev === 2) return { code: 'DISTINGUISHED_OR_QUALIFIED', label: 'DISTINGUISHED / QUALIFIED', tone: 'warn' };
    if (maxSev === 1) return { code: 'APPLIED_OR_FOLLOWED', label: 'APPLIED / GOOD LAW', tone: 'good' };
    return { code: 'CITED_NEUTRAL', label: 'CITED IN LATER RULINGS', tone: 'neutral' };
  }

  async function findLocalReverseCitations(needle, maxResults = 4) {
    const clean = String(needle || '').trim().toLowerCase();
    if (clean.length < 4) return [];
    try {
      const db = await openCacheDb();
      const rows = await new Promise((resolve) => {
        const tx = db.transaction(DB_CORPUS_STORE, 'readonly');
        const req = tx.objectStore(DB_CORPUS_STORE).getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      });
      const selfPrefix = clean.slice(0, 24);
      const matches = rows
        .filter((r) => {
          const titleLower = String(r.title || '').toLowerCase();
          if (selfPrefix && titleLower.includes(selfPrefix)) return false;
          const citedLower = String(r.citedCases || '').toLowerCase();
          const excerptLower = String(r.fullTextExcerpt || '').toLowerCase();
          return citedLower.includes(clean) || excerptLower.includes(clean);
        })
        .sort((a, b) => (Number(b.isUserCorpus) - Number(a.isUserCorpus)) || ((b.decisionYear || 0) - (a.decisionYear || 0)))
        .slice(0, maxResults);

      return matches.map((r) => {
        const excerpt = String(r.fullTextExcerpt || '');
        const idx = excerpt.toLowerCase().indexOf(clean);
        const contextSnippet = idx >= 0
          ? `${idx > 90 ? '…' : ''}${excerpt.slice(Math.max(0, idx - 90), Math.min(excerpt.length, idx + clean.length + 170)).trim()}…`
          : (r.summary || `Cites ${needle}`);
        return {
          title: r.citation && !r.title.includes(r.citation) ? `${r.title} ${r.citation}` : r.title,
          url: r.url || '',
          sourceLabel: `Local Vault (${r.corpusName})`,
          publishedDate: r.publishedDate || (r.decisionYear ? String(r.decisionYear) : ''),
          contextSnippet
        };
      });
    } catch {
      return [];
    }
  }

  async function verifyCaseCitationTreatment(caseItem) {
    const oscolaCitation = String(caseItem?.oscolaCitation || '');
    const cleanName = String(caseItem?.caseName || '').replace(/\*/g, '').trim();
    const neutralMatch = oscolaCitation.match(/\[\d{4}]\s+[A-Z]{2,}(?:\s+[A-Za-z0-9()]+)?\s+\d+/)?.[0]
      || cleanName.match(/\[\d{4}]\s+[A-Z]{2,}(?:\s+[A-Za-z0-9()]+)?\s+\d+/)?.[0]
      || '';
    const reportMatch = oscolaCitation.match(/(?:\[\d{4}]|\(\d{4}\))\s+(?:\d+\s+)?[A-Z][A-Za-z.\s]{1,12}\d+/)?.[0] || '';
    const lookupNeedle = (neutralMatch || reportMatch || cleanName.slice(0, 60)).trim();
    const proxy = getCorsProxy();

    // 1. Offline Local Vault first
    let localHits = await findLocalReverseCitations(lookupNeedle, 4);
    if (!localHits.length && cleanName && lookupNeedle.toLowerCase() !== cleanName.toLowerCase()) {
      localHits = await findLocalReverseCitations(cleanName.slice(0, 40), 4);
    }

    // 2. Live TNA Find Case Law Atom reverse-citation lookup
    const queryParam = (neutralMatch || reportMatch) ? `"${lookupNeedle}"` : lookupNeedle;
    const rawTna = await fetchFeedSafe(
      `https://caselaw.nationalarchives.gov.uk/atom.xml?query=${encodeURIComponent(queryParam)}`,
      proxy,
      'TNA Reverse-Citation Lookup',
      'Judgment',
      6,
      undefined
    );
    const filteredTna = rawTna.filter((hit) => {
      if (!neutralMatch) return true;
      const t = hit.title.toLowerCase();
      return !(t.startsWith(cleanName.slice(0, 20).toLowerCase()) && t.includes(neutralMatch.toLowerCase()));
    }).slice(0, 4);

    const enrichedLive = await Promise.all(
      filteredTna.map(async (hit) => {
        let snippet = hit.summary || '';
        if (/^https:\/\/caselaw\.nationalarchives\.gov\.uk\//i.test(hit.url)) {
          const base = hit.url.replace(/\/+$/, '');
          const xmlUrl = /\/data\.xml$/i.test(base) ? base : `${base}/data.xml`;
          try {
            const res = await fetch(applyProxy(xmlUrl, proxy), { headers: { Accept: 'application/xml, text/xml' } }).catch(() => null);
            if (res && res.ok) {
              const xml = await res.text();
              const plain = xml.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');
              const needle = neutralMatch || cleanName.split('[')[0].trim().slice(0, 28);
              const idx = plain.toLowerCase().indexOf(needle.toLowerCase());
              if (idx >= 0) {
                snippet = `…${plain.slice(Math.max(0, idx - 100), Math.min(plain.length, idx + needle.length + 180)).trim()}…`;
              }
            }
          } catch {
            // Keep Atom summary if XML inspection fails
          }
        }
        const cls = classifyCitationContext(snippet);
        return {
          title: hit.title,
          url: hit.url,
          sourceLabel: 'TNA Find Case Law (2001–Present)',
          publishedDate: hit.published || '',
          treatmentTag: cls.tag,
          contextSnippet: snippet
        };
      })
    );

    const localMapped = localHits.map((hit) => {
      const cls = classifyCitationContext(hit.contextSnippet);
      return {
        ...hit,
        treatmentTag: cls.tag
      };
    });

    const seen = new Set();
    const citingCases = [...localMapped, ...enrichedLive].filter((item) => {
      const k = item.url || item.title.toLowerCase();
      if (seen.has(k)) return false;
      seen.add(k);
      return true;
    }).slice(0, 6);

    const statusObj = resolveOverallCitatorStatus(citingCases);
    const summary = !citingCases.length
      ? `No subsequent TNA or Local Vault rulings matched "${lookupNeedle}". Verify older pre-2001 reporters on BAILII.`
      : statusObj.code === 'ADVERSE_SIGNAL_CAUTION'
        ? `Found ${citingCases.length} citing judgment(s) including adverse/overruling language near "${lookupNeedle}". Review excerpts before relying.`
        : statusObj.code === 'DISTINGUISHED_OR_QUALIFIED'
          ? `Found ${citingCases.length} citing judgment(s) including distinguishing/qualifying remarks on "${lookupNeedle}".`
          : statusObj.code === 'APPLIED_OR_FOLLOWED'
            ? `Found ${citingCases.length} citing judgment(s) applying or following "${lookupNeedle}" with no adverse TNA treatment detected.`
            : `Found ${citingCases.length} citing judgment(s) referencing "${lookupNeedle}" in TNA / Local Vault.`;

    return {
      targetQuery: lookupNeedle,
      status: statusObj,
      summary,
      citingCases
    };
  }

  function feedEntryToCorpusRecord(e, corpusName, isUserCorpus, citedCases = '') {
    return {
      corpusName,
      title: e.title,
      citation: '',
      court: e.courtOrType,
      publishedDate: e.published,
      url: e.url,
      summary: e.summary,
      fullTextExcerpt: `${e.title}. ${e.summary}`,
      citedCases,
      isUserCorpus
    };
  }

  function collectAllSweepEntries(sweeps) {
    return [
      ...(sweeps.localCorpusEntries || []),
      ...(sweeps.tnaEntries || []),
      ...(sweeps.govUkTribunalEntries || []),
      ...(sweeps.judiciaryEntries || []),
      ...(sweeps.eurLexEntries || []),
      ...(sweeps.hmrcEntries || []),
      ...(sweeps.hansardEntries || []),
      ...(sweeps.gazetteEntries || []),
      ...(sweeps.legislationEntries || []),
      ...(sweeps.bailiiWebEntries || [])
    ];
  }

  async function syncLiveDatabaseToLocal(sourceType) {
    const proxy = getCorsProxy();
    let records = [];
    if (sourceType === 'tna') {
      const entries = await fetchFeedSafe('https://caselaw.nationalarchives.gov.uk/atom.xml', proxy, 'TNA Find Case Law (2001–Present)', 'Judgment', 25, undefined);
      records = entries.map((e) => feedEntryToCorpusRecord(e, 'TNA Latest Judgments (Offline Mirror)', true));
    } else if (sourceType === 'govuk') {
      const entries = await fetchGovUkTribunalDecisions('', proxy, undefined, 15);
      records = entries.map((e) => feedEntryToCorpusRecord(e, 'GOV.UK Tribunals Decisions', true));
    } else if (sourceType === 'judiciary') {
      const entries = await fetchJudiciaryUkDecisions('', proxy, undefined, 20);
      records = entries.map((e) => feedEntryToCorpusRecord(e, 'Courts & Tribunals Judiciary (UK)', true));
    }
    if (!records.length) return 0;
    return upsertLocalCorpusRecords(records, true);
  }

  function normalizeSweepUrlKey(rawUrl) {
    const cleaned = String(rawUrl || '').trim().toLowerCase()
      .replace(/\/data\.(xml|akn)$/i, '')
      .replace(/\/+$/, '');
    return /^https?:\/\//i.test(cleaned) ? cleaned : '';
  }

  function extractSweepNeutralKey(title) {
    const m = String(title || '').toUpperCase().match(/\[\d{4}\]\s+[A-Z]{2,}(?:\s+[A-Za-z0-9()]+)?\s+\d+/);
    return m ? m[0].replace(/\s+/g, ' ').trim() : '';
  }

  function normalizeSweepTitleKey(title) {
    const stripped = String(title || '')
      .replace(/\[\d{4}\]\s+[A-Z]{2,}(?:\s+[A-Za-z0-9()]+)?\s+\d+/gi, ' ')
      .replace(/(?:\[\d{4}\]|\(\d{4}\))\s+(?:\d+\s+)?[A-Z][A-Za-z.\s]{1,12}\d+/g, ' ')
      .replace(/\([^)]*\)|\[[^\]]*\]/g, ' ')
      .toLowerCase()
      .replace(/[^a-z0-9]/g, '');
    return stripped.length >= 6 ? stripped : '';
  }

  function deduplicateAgainstLocalCorpus(localEntries, liveEntries) {
    if (!localEntries.length || !liveEntries.length) {
      return { enrichedLocal: localEntries, uncovered: liveEntries, skippedCount: 0 };
    }
    const enrichedLocal = localEntries.map((e) => ({ ...e }));
    const urlIdx = new Map();
    const neutralIdx = new Map();
    const titleIdx = new Map();

    enrichedLocal.forEach((e, idx) => {
      const uk = normalizeSweepUrlKey(e.url);
      if (uk && !urlIdx.has(uk)) urlIdx.set(uk, idx);
      const nk = extractSweepNeutralKey(e.title);
      if (nk && !neutralIdx.has(nk)) neutralIdx.set(nk, idx);
      const tk = normalizeSweepTitleKey(e.title);
      if (tk && !titleIdx.has(tk)) titleIdx.set(tk, idx);
    });

    const uncovered = [];
    let skippedCount = 0;
    for (const live of liveEntries) {
      const uk = normalizeSweepUrlKey(live.url);
      const nk = extractSweepNeutralKey(live.title);
      const tk = normalizeSweepTitleKey(live.title);
      const matchIdx = (uk && urlIdx.has(uk)) ? urlIdx.get(uk)
        : (nk && neutralIdx.has(nk)) ? neutralIdx.get(nk)
          : (tk && titleIdx.has(tk)) ? titleIdx.get(tk)
            : undefined;
      if (matchIdx !== undefined) {
        skippedCount += 1;
        const existing = enrichedLocal[matchIdx];
        const canUpgradeUrl = /^https?:\/\//i.test(String(live.url || '')) && (
          !existing.url ||
          (!/caselaw\.nationalarchives\.gov\.uk/i.test(existing.url) && /caselaw\.nationalarchives\.gov\.uk/i.test(live.url))
        );
        if (canUpgradeUrl) {
          existing.url = live.url;
          const upgradedKey = normalizeSweepUrlKey(live.url);
          if (upgradedKey) urlIdx.set(upgradedKey, matchIdx);
        }
      } else {
        uncovered.push(live);
      }
    }
    return { enrichedLocal, uncovered, skippedCount };
  }

  async function runSweeps1And2(framing, config, signal) {
    const proxy = getCorsProxy();
    const tavilyKey = getTavilyKey();
    const prioritiseLocal = isPrioritiseLocalCorpusEnabled();
    const allQueries = [...(framing.statutorySearchQueries || []), ...(framing.commonLawSearchQueries || [])];

    // Step 0: Search Local Open Research Corpora & Cached Judgments FIRST (0 API tokens)
    const initialLocalEntries = (prioritiseLocal && config.bailiiAndTna && allQueries.length)
      ? await searchLocalCorpus(allQueries, 6)
      : [];

    const queries = allQueries.slice(0, 4);
    const primaryQuery = allQueries[0] || '';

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

    const govUkPromise = (config.bailiiAndTna && primaryQuery)
      ? fetchGovUkTribunalDecisions(primaryQuery, proxy, signal, 3)
      : Promise.resolve([]);

    const judiciaryPromise = (config.bailiiAndTna && primaryQuery)
      ? fetchJudiciaryUkDecisions(primaryQuery, proxy, signal, 4)
      : Promise.resolve([]);

    const eurLexPromise = config.bailiiAndTna
      ? fetchEurLexRetainedEuIfRelevant(framing, config.jurisdictionScope, proxy, signal)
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

    const combinedContext = [...allQueries, ...(framing.legalDoctrinesAndIssues || []), ...(framing.statuteTitleKeywords || [])].join(' ').toLowerCase();
    const hmrcPromise = (config.ukOfficialDatabases !== false && primaryQuery && shouldQueryHmrc(combinedContext))
      ? fetchHmrcManuals(primaryQuery, proxy, signal)
      : Promise.resolve([]);
    const actKeyword = framing.statuteTitleKeywords?.[0]?.includes(' ') && framing.statuteTitleKeywords[0].length >= 6
      ? framing.statuteTitleKeywords[0]
      : '';
    const hansardQuery = actKeyword || primaryQuery;
    const hansardPromise = (config.ukOfficialDatabases !== false && hansardQuery)
      ? Promise.all([
          fetchHansardDebates(hansardQuery, proxy, signal),
          fetchWrittenStatements(hansardQuery, proxy, signal)
        ]).then(([spoken, written]) => {
          const seen = new Set();
          return [...spoken, ...written].filter((item) => {
            const k = item.url || item.title.toLowerCase();
            if (seen.has(k)) return false;
            seen.add(k);
            return true;
          });
        })
      : Promise.resolve([]);
    const gazettePromise = (config.ukOfficialDatabases !== false && primaryQuery && shouldQueryGazette(combinedContext))
      ? fetchGazetteNotices(primaryQuery, proxy, signal)
      : Promise.resolve([]);

    const [rawTnaEntries, rawGovUkEntries, rawJudiciaryEntries, rawEurLexEntries, rawLegEntries, hmrcEntries, hansardEntries, gazetteEntries] = await Promise.all([
      tnaPromise,
      govUkPromise,
      judiciaryPromise,
      eurLexPromise,
      legPromise,
      hmrcPromise,
      hansardPromise,
      gazettePromise
    ]);

    const validPitDate = /^\d{4}-\d{2}-\d{2}$/.test(String(config.pointInTimeDate || '').trim())
      ? String(config.pointInTimeDate).trim()
      : '';
    const legislationEntries = (validPitDate && rawLegEntries.length)
      ? await enrichLegislationAtPointInTime(rawLegEntries, validPitDate, proxy, signal)
      : rawLegEntries;

    // Deduplicate already-uncovered Local Corpus cases out of live sweeps BEFORE fetching XML or sending tokens to AI
    const d1 = deduplicateAgainstLocalCorpus(initialLocalEntries, rawTnaEntries);
    const tnaEntries = d1.uncovered;
    const d2 = deduplicateAgainstLocalCorpus(d1.enrichedLocal, rawGovUkEntries);
    const govUkTribunalEntries = d2.uncovered;
    const d3 = deduplicateAgainstLocalCorpus(d2.enrichedLocal, rawJudiciaryEntries);
    const judiciaryEntries = d3.uncovered;
    const d4 = deduplicateAgainstLocalCorpus(d3.enrichedLocal, rawEurLexEntries);
    const eurLexEntries = d4.uncovered;

    const citedInTna = (config.bailiiAndTna && tnaEntries.length)
      ? Array.from(new Set(
          (await Promise.all(tnaEntries.slice(0, 2).map((entry) => fetchCitedCasesFromTnaJudgment(entry, proxy, signal)))).flat()
        )).slice(0, 10)
      : [];

    // Auto-cache only newly uncovered live rulings offline for future 0-token searches
    const citedSummary = citedInTna.slice(0, 5).join('; ');
    const autoRecords = [
      ...tnaEntries.slice(0, 6).map((e) => feedEntryToCorpusRecord(e, 'Auto-Cached TNA Rulings', false, citedSummary)),
      ...govUkTribunalEntries.slice(0, 6).map((e) => feedEntryToCorpusRecord(e, 'Auto-Cached GOV.UK Tribunals', false)),
      ...judiciaryEntries.slice(0, 4).map((e) => feedEntryToCorpusRecord(e, 'Auto-Cached Judiciary.uk', false))
    ];
    if (autoRecords.length) {
      await upsertLocalCorpusRecords(autoRecords, false);
    }

    // Always run Tavily when a key is provided so additional BAILII & commentary authorities are found alongside local hits
    const { bailiiWebEntries: rawBailiiWebEntries, tavilyQueries } = tavilyKey
      ? await runTavilyBailiiAndCommentarySearch(framing, config, citedInTna, tavilyKey, signal)
      : { bailiiWebEntries: [], tavilyQueries: [] };
    const d5 = deduplicateAgainstLocalCorpus(d4.enrichedLocal, rawBailiiWebEntries);

    return {
      localCorpusEntries: d5.enrichedLocal,
      tnaEntries,
      govUkTribunalEntries,
      judiciaryEntries,
      eurLexEntries,
      hmrcEntries,
      hansardEntries,
      gazetteEntries,
      legislationEntries,
      pointInTimeDateUsed: validPitDate,
      citedInTna,
      bailiiWebEntries: d5.uncovered,
      tavilyQueries,
      skippedExternalGroundingForLocalSavings: false,
      localDedupSkippedCount: d1.skippedCount + d2.skippedCount + d3.skippedCount + d4.skippedCount + d5.skippedCount
    };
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
    const cleaned = String(rawText || '')
      .replace(/<think>[\s\S]*?(?:<\/think>|$)/gi, '')
      .trim();
    const fenced = cleaned.match(/```(?:json)?\s*([\s\S]*?)```/i);
    const candidate = fenced ? fenced[1].trim() : cleaned;
    const firstBrace = candidate.indexOf('{');
    const lastBrace = candidate.lastIndexOf('}');
    const slice = firstBrace >= 0 && lastBrace > firstBrace ? candidate.slice(firstBrace, lastBrace + 1) : candidate;
    return JSON.parse(slice);
  }

  const COMPACT_SYSTEM_INSTRUCTION = `You are an expert English & Welsh legal research assistant strictly enforcing stare decisis (Tier 1 UKSC/UKHL -> Tier 2 EWCA -> Tier 3 EWHC -> Tier 4 UKUT/EAT -> Tier 5 UKPC/Scot/NI/Commonwealth marked PERSUASIVE ONLY) and OSCOLA 4th Edition rules (*Party v Party* [Year] Report; footnotes end with '.', standalone citations & tables do NOT). Always lead with the newest binding or persuasive authorities first (TNA 2001–present, especially recent decisions). Only turn to BAILII/pre-2001 cases after exhausting newer TNA authorities, or to trace earlier precedents cited inside those newer TNA rulings to build complete arguments and counter-arguments without inventing citations or URLs. MULTI-ISSUE COMPLETENESS: Break every scenario into ALL distinct transactions or separate clauses (e.g. 'Separately...') and address EVERY limb explicitly in framing, analysisSections, cases, and statutes (including acceptance by silence, unsolicited goods / inertia selling, and statutory consumer protections)—never drop a limb just because retrieved Step 0 hits focus on another limb.`;

  const CLOUDFLARE_FREE_CHAT_MODELS = [
    '@cf/meta/llama-3.3-70b-instruct-fp8-fast',
    '@cf/qwen/qwen2.5-72b-instruct',
    '@cf/meta/llama-3.1-8b-instruct-fp8'
  ];

  function isBrowserCorsSensitiveHost(url) {
    const lower = String(url || '').toLowerCase();
    return lower.includes('integrate.api.nvidia.com') || lower.includes('api.cloudflare.com');
  }

  function resolveBrowserAiUrl(targetUrl) {
    const proxy = getCorsProxy();
    return (proxy && isBrowserCorsSensitiveHost(targetUrl)) ? applyProxy(targetUrl, proxy) : targetUrl;
  }

  async function callOpenAiCompatible({ baseUrl, modelName, apiKey, prompt, signal, schemaHintOverride, maxTokensOverride }) {
    if (!isSafeHttpUrl(baseUrl)) {
      throw new Error('Invalid API Base URL. Must start with http:// or https://.');
    }
    const jsonSchemaHint = schemaHintOverride || `OUTPUT FORMAT: Return ONLY a single valid JSON object (no markdown fences) with keys:
{"framing":{"chronologicalMaterialFacts":[""],"legalDoctrinesAndIssues":[""],"causesOfActionAndProtections":[""],"limitationAlerts":[""],"statutorySearchQueries":["",""],"commonLawSearchQueries":["",""],"statuteTitleKeywords":[""]},"executiveSummary":"","analysisFrameworkLabel":"","analysisSections":[{"heading":"","body":""}],"proceduralAndLimitationNotes":"","cases":[{"caseName":"","oscolaCitation":"*Party v Party* [Year] Report","url":"","tier":1,"tierLabel":"Tier 1: UKSC — Binding","courtName":"","decisionYear":"","authorityStatus":"STRONG_AUTHORITY|CONTEXT_DEPENDENT|CAUTION_VERIFY","currencyExplanation":"","subsequentTreatment":"","materialFacts":"","ratioDecidendi":"","notableObiter":""}],"statutes":[{"title":"","oscolaCitation":"","legislationType":"","inForceStatus":"","relevantProvisions":"","url":""}],"commentary":[{"title":"","oscolaCitation":"","sourceType":"","keyTakeaways":"","url":""}],"oscolaFootnotes":[""],"tableOfCases":[""],"tableOfLegislation":[""]}`;

    const resolveModelsUrl = (raw) => {
      const clean = String(raw || '').trim().replace(/\/+$/, '').replace(/\/chat\/completions$/, '');
      if (clean.endsWith('/models')) return clean;
      if (clean.endsWith('/v1')) return `${clean}/models`;
      return `${clean}/v1/models`;
    };

    const resolveEndpointUrl = (raw) => {
      const clean = String(raw || '').trim().replace(/\/+$/, '');
      if (clean.endsWith('/chat/completions')) return clean;
      if (clean.endsWith('/v1')) return `${clean}/chat/completions`;
      return `${clean}/v1/chat/completions`;
    };

    const lowerBase = baseUrl.toLowerCase();
    const isGroq = lowerBase.includes('groq.com');
    const isOpenRouter = lowerBase.includes('openrouter.ai');
    const openAiMaxTokens = maxTokensOverride || (isGroq ? 3200 : 4096);

    const systemContent = `${COMPACT_SYSTEM_INSTRUCTION}\n\n${jsonSchemaHint}`;
    const sendReq = async (targetModel, useResponseFormat) => {
      const headers = { 'Content-Type': 'application/json' };
      if (apiKey) headers.Authorization = `Bearer ${apiKey}`;
      if (isOpenRouter) {
        headers['HTTP-Referer'] = 'https://ewlegal.app';
        headers['X-Title'] = 'EW Legal Research';
      }
      const payload = {
        model: targetModel,
        messages: [
          { role: 'system', content: systemContent },
          { role: 'user', content: prompt }
        ],
        temperature: 0.2,
        max_tokens: openAiMaxTokens
      };
      if (useResponseFormat) payload.response_format = { type: 'json_object' };
      const rawUrl = resolveEndpointUrl(baseUrl);
      try {
        return await fetch(resolveBrowserAiUrl(rawUrl), {
          method: 'POST',
          signal,
          headers,
          body: JSON.stringify(payload)
        });
      } catch (err) {
        if (err.name === 'AbortError') throw err;
        if (isBrowserCorsSensitiveHost(rawUrl) && !getCorsProxy()) {
          throw new Error(`Browser CORS blocked direct request to ${rawUrl}. Configure a CORS Proxy URL in Settings (or point Cloudflare to a workers.dev proxy / use the Android app).`);
        }
        throw err;
      }
    };

    const invokeWithFormatFallback = async (targetModel) => {
      let resp = await sendReq(targetModel, true);
      let bodyData = await resp.json().catch(() => ({}));
      const msgLower = String(bodyData?.error?.message || '').toLowerCase();
      const missingModel = msgLower.includes('does not exist') || msgLower.includes('model_not_found') || msgLower.includes('not_found_error');
      if ((resp.status === 400 || resp.status === 422) && !missingModel) {
        resp = await sendReq(targetModel, false);
        bodyData = await resp.json().catch(() => ({}));
      }
      return { resp, bodyData };
    };

    const parseOpenAiResult = (resp, payloadData) => {
      const cfErrObj = Array.isArray(payloadData?.errors) ? payloadData.errors[0] : null;
      const isTopLevelErr = String(payloadData?.object || '').toLowerCase() === 'error' ||
        Boolean(cfErrObj && payloadData?.success === false);
      if (payloadData?.error || isTopLevelErr || !resp.ok) {
        const errCode = payloadData?.error?.code || cfErrObj?.code || resp.status;
        const msg = payloadData?.error?.message ||
          cfErrObj?.message ||
          payloadData?.message ||
          (payloadData?.error ? JSON.stringify(payloadData.error).slice(0, 240) : `HTTP ${resp.status} from API`);
        if (errCode === 402 || /subscription|insufficient credits/i.test(String(msg))) {
          const err = new Error(`Account credits or quota required (HTTP ${errCode}): ${msg}`);
          err.httpCode = 402;
          throw err;
        }
        if (errCode === 413 || String(msg).toLowerCase().includes('tokens per minute') || String(msg).toLowerCase().includes('tpm')) {
          throw new Error(`Provider token-per-minute limit reached (${errCode}): ${msg}. Failover will try Google AI Studio, OpenRouter, NVIDIA NIM, or Cloudflare Workers AI if configured.`);
        }
        const err = new Error(`API error (${errCode}): ${msg}`);
        err.httpCode = Number(errCode) || resp.status;
        throw err;
      }
      const msgObj = payloadData?.choices?.[0]?.message;
      const content = (typeof msgObj?.content === 'string' && msgObj.content.trim())
        ? msgObj.content
        : (msgObj?.reasoning || msgObj?.reasoning_content || '');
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

    const errText = String(data?.error?.message || data?.detail || data?.message || '').toLowerCase();
    const isModelUnavailable = !initialNetErr && (
      res.status === 404 ||
      res.status === 410 ||
      errText.includes('end of life') ||
      errText.includes('no longer available') ||
      errText.includes('decommissioned') ||
      errText.includes('not_found_error') ||
      errText.includes('does not exist') ||
      errText.includes('model_not_found') ||
      errText.includes('unknown model') ||
      errText.includes('no endpoints found')
    );

    if (isModelUnavailable) {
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
        const freeFallbacks = liveModels
          .filter((m) => {
            const lower = m.toLowerCase();
            return lower.endsWith(':free') && lower !== 'openrouter/free' && !lower.includes('thinking') && !lower.includes('deepseek-r1');
          })
          .slice(0, 2);
        let recovered = null;
        let lastFallbackErr = firstErr;
        for (const candidateModel of freeFallbacks) {
          try {
            activeModel = candidateModel;
            const retry = await invokeWithFormatFallback(candidateModel);
            recovered = parseOpenAiResult(retry.resp, retry.bodyData);
            break;
          } catch (fallbackErr) {
            if (fallbackErr.name === 'AbortError') throw fallbackErr;
            lastFallbackErr = fallbackErr;
          }
        }
        if (recovered) {
          extracted = recovered;
        } else if (freeFallbacks.length === 0 && !initialNetErr && ![413, 429].includes(res?.status)) {
          const retryResp = await sendReq(activeModel, false);
          const retryData = await retryResp.json().catch(() => ({}));
          extracted = parseOpenAiResult(retryResp, retryData);
        } else {
          throw lastFallbackErr;
        }
      } else {
        throw firstErr;
      }
    }

    const tag = isOpenRouter ? 'OpenRouter' : (
      (lowerBase.includes('integrate.api.nvidia.com') || lowerBase.includes('nvidia.com')) ? 'NVIDIA NIM' : (
        (lowerBase.includes('api.cloudflare.com') || lowerBase.includes('workers.dev')) ? 'Cloudflare AI' : (
          isGroq ? 'Groq' : (
            (lowerBase.includes('localhost') || lowerBase.includes('127.0.0.1')) ? 'Local AI' : 'OpenAI-Compat'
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
    const clean = String(baseUrl || '').trim().replace(/\/+$/, '').replace(/\/chat\/completions$/, '');
    if (!isSafeHttpUrl(clean)) {
      throw new Error('Invalid Base URL. Must start with http:// or https://.');
    }
    const modelsUrl = clean.endsWith('/models') ? clean : (clean.endsWith('/v1') ? `${clean}/models` : `${clean}/v1/models`);
    const headers = {};
    if (apiKey) headers.Authorization = `Bearer ${apiKey}`;
    let res;
    try {
      res = await fetch(resolveBrowserAiUrl(modelsUrl), { method: 'GET', signal, headers });
    } catch (err) {
      if (err.name === 'AbortError') throw err;
      if (isBrowserCorsSensitiveHost(modelsUrl) && !getCorsProxy()) {
        if (clean.toLowerCase().includes('api.cloudflare.com')) return CLOUDFLARE_FREE_CHAT_MODELS;
        throw new Error(`Browser CORS blocked /models request to ${modelsUrl}. Configure a CORS Proxy URL in Settings first.`);
      }
      throw err;
    }
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      if (clean.toLowerCase().includes('api.cloudflare.com')) {
        return CLOUDFLARE_FREE_CHAT_MODELS;
      }
      throw new Error(data?.error?.message || `HTTP ${res.status} from ${modelsUrl}`);
    }
    const blocked = ['whisper', 'tts', 'prompt-guard', 'safeguard', 'llama-guard', 'embed', 'rerank', 'moderation', 'dall-e', 'transcribe', 'realtime', 'audio'];
    const rawList = Array.isArray(data?.data)
      ? data.data.map((item) => String(item?.id || '').trim())
      : (clean.toLowerCase().includes('api.cloudflare.com') ? CLOUDFLARE_FREE_CHAT_MODELS : []);
    const ids = rawList.filter((id) => id && !blocked.some((b) => id.toLowerCase().includes(b)));
    const rank = (id) => {
      const l = id.toLowerCase();
      if (l.includes('deepseek-r1') || l.includes('thinking')) return 8;
      if (l.endsWith(':free') && (l.includes('llama-3.3-70b') || l.includes('mistral-small') || l.includes('gemma-3-27b') || l.includes('gpt-oss-120b') || l.includes('qwen'))) return 0;
      if (l === 'openrouter/free' || l.endsWith(':free')) return 1;
      if (l.includes('meta/llama-3.3-70b-instruct') || l.includes('@cf/meta/llama-3.3-70b')) return 1;
      if (l.includes('gpt-oss-120b') || l.includes('nemotron-3.5-super') || l.includes('nemotron')) return 2;
      if (l.includes('qwen')) return 3;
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

  async function runStageAIssueSpotter(query, config, localFallbackHints, failoverChain, signal) {
    const lens = buildSpecialistLensBlock(config, 1200);
    const prompt = `Translate this real-life English & Welsh legal scenario into structured search framing BEFORE database lookup.
Jurisdiction: ${config.jurisdictionScope} | Mode: ${config.researchMode}
${lens ? `${lens}\n` : ''}
SCENARIO:
${query.slice(0, 6000)}

REQUIREMENTS:
- Extract 3-6 concise chronologicalMaterialFacts.
- Identify specific legalDoctrinesAndIssues and causesOfActionAndProtections (including statutory regimes and defences not explicitly named).
- Flag Limitation Act 1980 / Employment Tribunal / CPR limitationAlerts where dates or time-bars arise.
- Generate EXACTLY 2 statutorySearchQueries (modern Act/section phrasing for TNA/GOV.UK) and EXACTLY 2 commonLawSearchQueries (leading case names & doctrinal phrasing for BAILII/Local Vault).
- Provide 2-3 short statuteTitleKeywords (Act short names without years, e.g. 'Housing', 'Protection from Eviction', 'Employment Rights').`;
    const stageASchemaHint = `OUTPUT FORMAT: Return ONLY a single valid JSON object with keys: {"chronologicalMaterialFacts":[""],"legalDoctrinesAndIssues":[""],"causesOfActionAndProtections":[""],"limitationAlerts":[""],"statutorySearchQueries":["",""],"commonLawSearchQueries":["",""],"statuteTitleKeywords":[""]}`;

    const now = Date.now();
    const ready = failoverChain.filter((c) => (routeCooldowns.get(c.id) || 0) <= now);
    const candidates = ready.length > 0 ? ready : failoverChain;

    for (const candidate of candidates) {
      if (signal.aborted) break;
      try {
        const res = candidate.isGemini
          ? await callGemini({
              apiKey: candidate.apiKey,
              modelName: FLASH_MODEL,
              prompt,
              schema: ISSUE_SPOTTER_SCHEMA,
              maxOutputTokens: 1400,
              enableSearch: false,
              signal
            })
          : await callOpenAiCompatible({
              baseUrl: candidate.baseUrl,
              modelName: candidate.modelName,
              apiKey: candidate.apiKey,
              prompt,
              signal,
              schemaHintOverride: stageASchemaHint,
              maxTokensOverride: 1400
            });
        const obj = res?.parsed;
        if (obj && typeof obj === 'object') {
          const mergedKw = Array.from(new Set([
            ...(Array.isArray(obj.statuteTitleKeywords) ? obj.statuteTitleKeywords : []),
            ...(localFallbackHints.statuteTitleKeywords || [])
          ])).filter(Boolean).slice(0, 4);
          return {
            chronologicalMaterialFacts: Array.isArray(obj.chronologicalMaterialFacts) ? obj.chronologicalMaterialFacts : [],
            legalDoctrinesAndIssues: (Array.isArray(obj.legalDoctrinesAndIssues) && obj.legalDoctrinesAndIssues.length)
              ? obj.legalDoctrinesAndIssues
              : (localFallbackHints.legalDoctrinesAndIssues || []),
            causesOfActionAndProtections: (Array.isArray(obj.causesOfActionAndProtections) && obj.causesOfActionAndProtections.length)
              ? obj.causesOfActionAndProtections
              : (localFallbackHints.causesOfActionAndProtections || []),
            limitationAlerts: (Array.isArray(obj.limitationAlerts) && obj.limitationAlerts.length)
              ? obj.limitationAlerts
              : (localFallbackHints.limitationAlerts || []),
            statutorySearchQueries: (Array.isArray(obj.statutorySearchQueries) && obj.statutorySearchQueries.length)
              ? obj.statutorySearchQueries.slice(0, 2)
              : (localFallbackHints.statutorySearchQueries || []),
            commonLawSearchQueries: (Array.isArray(obj.commonLawSearchQueries) && obj.commonLawSearchQueries.length)
              ? obj.commonLawSearchQueries.slice(0, 2)
              : (localFallbackHints.commonLawSearchQueries || []),
            statuteTitleKeywords: mergedKw
          };
        }
      } catch (err) {
        if (err.name === 'AbortError') throw err;
      }
    }
    return localFallbackHints;
  }

  // ---- Pipeline Execution ----
  async function runResearch(forceRefresh = false) {
    const query = el('queryInput').value.trim();
    if (!query) {
      showError('Please enter a legal story, factual scenario, or research question.');
      return;
    }

    const config = getConfig();
    if (!config.bailiiAndTna && !config.legislationGovUk && !config.openAccessCommentary && !config.ukOfficialDatabases) {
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
      // Step 0: Zero-token legal synonym extraction (+ optional 2-Step AI Issue Spotter)
      const zeroTokenHints = extractLocalSearchHints(query);
      let activeFraming = zeroTokenHints;
      if (config.twoStepIssueSpotter) {
        setPipelineStage('Step 0.5: 2-Step AI Issue Spotter', 'Translating your real-life scenario into E&W legal doctrines, statutory queries & limitation flags before sweeping databases…');
        activeFraming = await runStageAIssueSpotter(query, config, zeroTokenHints, failoverChain, signal);
        renderIssueSpotter(activeFraming);
      }

      // Step 1 (0 API tokens): Local Open Corpora FIRST -> Official free UK databases
      setPipelineStage('Step 1: Local Corpora Vault + Free UK Legal Feeds (0 API Tokens)', 'Searching local offline case-law corpora first to save tokens, then TNA, GOV.UK, Judiciary & legislation.gov.uk…');
      const sweeps = await runSweeps1And2(activeFraming, config, signal);

      // Step 2 (Combined AI Synthesis with Efficiency Auto-Failover)
      const combinedPrompt = buildSynthesisPrompt(query, config, activeFraming, sweeps);
      const compactPrompt = buildCompactSynthesisPrompt(query, config, sweeps, activeFraming);

      const now = Date.now();
      const readyCandidates = failoverChain.filter((c) => (routeCooldowns.get(c.id) || 0) <= now);
      const candidates = readyCandidates.length > 0 ? readyCandidates : failoverChain;

      let synthRes = null;
      const tavilyHitCount = sweeps.bailiiWebEntries?.length || 0;
      const localCorpusCount = (sweeps.localCorpusEntries || []).length;
      const localDedupBanner = localCorpusCount > 0
        ? (sweeps.localDedupSkippedCount > 0
            ? `Local Corpus Priority: Grounded ${localCorpusCount} matching case(s) locally first and skipped re-fetching/re-sending ${sweeps.localDedupSkippedCount} duplicate live hit(s) while searching all other relevant authorities.`
            : `Local Corpus Priority: Included ${localCorpusCount} local corpus match(es) alongside live TNA, GOV.UK & Tavily searches, ranked by stare decisis authority.`)
        : '';
      let groundingFallbackNote = [localDedupBanner, suppressGeminiSearchForTavily
        ? `Tavily-First Grounding: Retrieved ${tavilyHitCount} live BAILII/UK web hit(s) via Tavily first and skipped redundant Google Search Grounding to preserve your Gemini search quota.`
        : ''].filter(Boolean).join('\n\n');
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

      const hasTavilyGrounding = Boolean(tavilyHitCount || getTavilyKey());
      const runGeminiCandidate = async (geminiKey) => {
        const usePro = config.deepAnalysisPro && !sessionProBlocked;
        const targetModel = usePro ? PRO_MODEL : FLASH_MODEL;
        const groundingSettingOn = isGeminiGroundingEnabled() &&
          !sweeps.skippedExternalGroundingForLocalSavings &&
          tavilyHitCount === 0;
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
      const framing = raw.framing || activeFraming;
      renderIssueSpotter(framing);

      const cases = config.bailiiAndTna ? deduplicateAndRankCases(raw.cases || []) : [];
      const statutes = config.legislationGovUk ? (raw.statutes || []) : [];
      const commentary = config.openAccessCommentary ? (raw.commentary || []) : [];
      const footnotes = (raw.oscolaFootnotes || []).map((f) => (f.trim().endsWith('.') ? f.trim() : `${f.trim()}.`));
      const tableOfCases = Array.from(new Set((raw.tableOfCases || []).map((c) => c.trim().replace(/\.$/, '')))).sort((a, b) => stripMarkdown(a).localeCompare(stripMarkdown(b)));
      const tableOfLegislation = Array.from(new Set((raw.tableOfLegislation || []).map((l) => l.trim().replace(/\.$/, '')))).sort();

      const feedSources = collectAllSweepEntries(sweeps)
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
        localCorpusHitsCount: (sweeps.localCorpusEntries || []).length,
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
    const localLines = (sweeps.localCorpusEntries || []).length
      ? `\nSTEP 0 RESULTS — LOCAL OFFLINE CASE-LAW & OPEN RESEARCH CORPORA (ALREADY UNCOVERED LOCALLY · DUPLICATES EXCLUDED BELOW — MERGE & RANK WITH ALL NEW AUTHORITIES):\n${sweeps.localCorpusEntries.slice(0, 6).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) — ${e.url}${e.summary ? `\n   Excerpt: ${e.summary}` : ''}`).join('\n')}\n`
      : '';
    const tnaLines = sweeps.tnaEntries.length
      ? sweeps.tnaEntries.map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) — ${e.url}`).join('\n')
      : 'None returned directly from Atom; search caselaw.nationalarchives.gov.uk FIRST for newest 2001–present rulings before falling back to bailii.org.';
    const citedLines = (sweeps.citedInTna || []).length
      ? `\nCASES CITED INSIDE NEWEST TNA AUTHORITIES (TRACE ON BAILII AFTER EXHAUSTING TNA):\n${sweeps.citedInTna.map((c, i) => `${i + 1}. ${c}`).join('\n')}\n`
      : '';
    const extraTribunalEntries = [
      ...(sweeps.govUkTribunalEntries || []),
      ...(sweeps.judiciaryEntries || []),
      ...(sweeps.eurLexEntries || [])
    ];
    const extraLines = extraTribunalEntries.length
      ? `\nGOV.UK TRIBUNALS, COURTS & TRIBUNALS JUDICIARY & RETAINED EU FEEDS:\n${extraTribunalEntries.slice(0, 8).map((e, i) => `${i + 1}. [${e.sweepSource}] ${e.title} (${e.courtOrType}, ${e.published}) — ${e.url}`).join('\n')}\n`
      : '';
    const ukOfficialEntries = [
      ...(sweeps.hmrcEntries || []),
      ...(sweeps.hansardEntries || []),
      ...(sweeps.gazetteEntries || [])
    ];
    const ukOfficialLines = ukOfficialEntries.length
      ? `\nHMRC MANUALS, UK PARLIAMENT HANSARD (DEBATES & WRITTEN STATEMENTS) & THE GAZETTE:\n${ukOfficialEntries.slice(0, 6).map((e, i) => `${i + 1}. [${e.sweepSource}] ${e.title} (${e.courtOrType}, ${e.published}) — ${e.url}${e.summary ? `\n   Excerpt: ${e.summary.slice(0, 200)}` : ''}`).join('\n')}\n`
      : '';
    const pitLabel = sweeps.pointInTimeDateUsed ? ` (HISTORICAL SNAPSHOT AS AT ${sweeps.pointInTimeDateUsed})` : '';
    const legLines = sweeps.legislationEntries.length
      ? sweeps.legislationEntries.map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) — ${e.url}${e.summary ? `\n   Snapshot: ${e.summary.slice(0, 220)}` : ''}`).join('\n')
      : 'None returned directly from Atom; check legislation.gov.uk.';
    const bailiiLines = (sweeps.bailiiWebEntries || []).length
      ? `\nSWEEP 3 LIVE RESULTS — BAILII & UK LEGAL WEB GROUNDING (TAVILY FREE SEARCH):\n${sweeps.bailiiWebEntries.slice(0, 8).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) — ${e.url}${e.summary ? `\n   Excerpt: ${e.summary}` : ''}`).join('\n')}\n`
      : '';
    const lensBlock = buildSpecialistLensBlock(config, 4500);

    return `Execute a single-pass English & Welsh Legal Research Pack JSON synthesis (populating \`framing\` AND completing Local Corpora Priority -> TNA-first newest authority -> BAILII backward-citation tracing & commentary).

USER SCENARIO:
${query}

LOCAL FEED HINTS:
${(localHints.legalDoctrinesAndIssues || []).length ? `- Doctrines & Issues: ${localHints.legalDoctrinesAndIssues.join('; ')}\n` : ''}${(localHints.causesOfActionAndProtections || []).length ? `- Causes / Defences: ${localHints.causesOfActionAndProtections.join('; ')}\n` : ''}${(localHints.limitationAlerts || []).length ? `- Limitation Alerts: ${localHints.limitationAlerts.join('; ')}\n` : ''}- Query Hints: ${(localHints.statutorySearchQueries || []).join(' | ')}
- Statute Keywords: ${(localHints.statuteTitleKeywords || []).join(', ')}
${localLines}
SWEEP 1 (TNA FIND CASE LAW 2001–PRESENT, SORTED NEWEST-FIRST — PRIORITISE THESE FIRST):
${tnaLines}
${citedLines}${extraLines}${ukOfficialLines}
SWEEP 2 (LEGISLATION.GOV.UK${pitLabel}):
${legLines}
${bailiiLines}

MODE: ${config.researchMode} (${config.researchMode === 'LAW_STUDENT' ? 'CLEO/IRAC explicitly weighing initial arguments against counter-arguments led by newest TNA authorities and traced BAILII lineage, plus dissents, policy tensions & academic critique' : 'Executive merits led by newest TNA rulings, CPR & Limitation Act 1980 alerts, distinguishing risks & counter-arguments weighing traced BAILII precedents & skeleton points'})
JURISDICTION: ${config.jurisdictionScope}
SOURCE TOGGLES: cases=${config.bailiiAndTna}, statutes=${config.legislationGovUk}, commentary=${config.openAccessCommentary}, ukOfficial=${config.ukOfficialDatabases !== false}
${sweeps.pointInTimeDateUsed ? `STATUTE POINT-IN-TIME TARGET DATE: ${sweeps.pointInTimeDateUsed} (evaluate statutory provisions as in force on this date and cite this snapshot in inForceStatus where applicable).\n` : ''}${lensBlock ? `\n${lensBlock}\n` : ''}
REQUIREMENTS:
1. Populate \`framing\`: 3–6 chronologicalMaterialFacts, legalDoctrinesAndIssues, causesOfActionAndProtections, limitationAlerts, EXACTLY 2 statutorySearchQueries, EXACTLY 2 commonLawSearchQueries, and 2–3 statuteTitleKeywords.
2. MULTI-ISSUE COMPLETENESS: Break the scenario into ALL distinct transactions or separate clauses (e.g. 'Separately...') and address EVERY spotted doctrine/statute in \`executiveSummary\`, \`analysisSections\`, \`cases\`, and \`statutes\`, even when Step 0 Local Corpora hits only cover one issue.
3. LOCAL CORPORA + ALL NEW LIVE AUTHORITIES (NO DROPPING RELEVANT CASES):
   - STEP 0 (LOCAL OPEN CORPORA): Combine relevant matches already uncovered in STEP 0 WITH all new authorities discovered in Sweeps 1, 1B, and 3 (duplicates were already stripped to save tokens).
   - STEP A (TNA, GOV.UK TRIBUNALS & JUDICIARY.UK): Do NOT ignore newer or higher binding/persuasive rulings from TNA (2015–present and 2001–present), GOV.UK Tribunals, or Judiciary.uk just because Step 0 matches exist.
   - STEP B (BAILII BACKWARD-CITATION TRACING): Turn to BAILII (\`site:bailii.org\`) AFTER exhausting newer TNA rulings specifically to retrieve foundational or qualifying authorities CITED INSIDE those newest TNA judgments (including those listed above), plus pre-2001 landmarks where modern TNA law leaves a gap.
   - STEP C (COMPLETE ARGUMENT & AUTHORITY RANKING): Show how newer TNA decisions apply, extend, qualify, or distinguish BAILII-traced precedents for BOTH primary arguments and counter-arguments (e.g. pairing *Felthouse v Bindley* with *Brogden v Metropolitan Railway Co* (1877) and modern appellate conduct/estoppel authorities where relevant).
4. Merge and deduplicate ALL relevant authorities, rank strictly by stare decisis Tier 1 -> Tier 5 and newest-first within each tier, score currency, keep each case field to 1–3 crisp sentences, and cite every retrieved case in OSCOLA 4th Edition footnotes and tableOfCases.`;
  }

  function buildCompactSynthesisPrompt(query, config, sweeps, localHints = null) {
    const localLines = (sweeps.localCorpusEntries || []).length
      ? `\nSTEP 0 LOCAL OPEN CORPORA (ALREADY UNCOVERED · DEDUPED FROM FEEDS BELOW — MERGE & RANK WITH NEW HITS):\n${sweeps.localCorpusEntries.slice(0, 6).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) ${e.url}${e.summary ? ` — ${e.summary.slice(0, 180)}` : ''}`).join('\n')}`
      : '';
    const tnaLines = sweeps.tnaEntries.length
      ? sweeps.tnaEntries.slice(0, 6).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) ${e.url}`).join('\n')
      : 'None returned.';
    const citedLines = (sweeps.citedInTna || []).length
      ? `\nCASES CITED INSIDE TNA JUDGMENTS (TRACE ON BAILII):\n${sweeps.citedInTna.slice(0, 6).map((c, i) => `${i + 1}. ${c}`).join('\n')}`
      : '';
    const extraTribunalEntries = [
      ...(sweeps.govUkTribunalEntries || []),
      ...(sweeps.judiciaryEntries || []),
      ...(sweeps.eurLexEntries || [])
    ];
    const extraLines = extraTribunalEntries.length
      ? `\nGOV.UK / JUDICIARY / RETAINED EU:\n${extraTribunalEntries.slice(0, 5).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}, ${e.published}) ${e.url}`).join('\n')}`
      : '';
    const ukOfficialEntries = [
      ...(sweeps.hmrcEntries || []),
      ...(sweeps.hansardEntries || []),
      ...(sweeps.gazetteEntries || [])
    ];
    const ukOfficialLines = ukOfficialEntries.length
      ? `\nHMRC / HANSARD / GAZETTE:\n${ukOfficialEntries.slice(0, 4).map((e, i) => `${i + 1}. [${e.sweepSource}] ${e.title} ${e.url}`).join('\n')}`
      : '';
    const pitLabel = sweeps.pointInTimeDateUsed ? ` (AS AT ${sweeps.pointInTimeDateUsed})` : '';
    const legLines = sweeps.legislationEntries.length
      ? sweeps.legislationEntries.slice(0, 4).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) ${e.url}`).join('\n')
      : 'None returned.';
    const bailiiLines = (sweeps.bailiiWebEntries || []).length
      ? `\nBAILII & UK LEGAL WEB GROUNDING (TAVILY):\n${sweeps.bailiiWebEntries.slice(0, 5).map((e, i) => `${i + 1}. ${e.title} (${e.courtOrType}) ${e.url}${e.summary ? ` — ${e.summary.slice(0, 200)}` : ''}`).join('\n')}`
      : '';
    const hintParts = [];
    if (localHints?.legalDoctrinesAndIssues?.length) hintParts.push(`- Doctrines/Issues: ${localHints.legalDoctrinesAndIssues.join('; ')}`);
    if (localHints?.causesOfActionAndProtections?.length) hintParts.push(`- Causes/Defences: ${localHints.causesOfActionAndProtections.join('; ')}`);
    if (localHints?.limitationAlerts?.length) hintParts.push(`- Limitation: ${localHints.limitationAlerts.join('; ')}`);
    if (localHints?.statuteTitleKeywords?.length) hintParts.push(`- Statute Keywords: ${localHints.statuteTitleKeywords.join(', ')}`);
    const hintsBlock = hintParts.length ? `\nPRE-SPOTTED DOCTRINES & STATUTES TO ADDRESS:\n${hintParts.join('\n')}` : '';
    const compactLens = buildSpecialistLensBlock(config, 2000);
    return `Produce a complete English & Welsh Legal Research Pack JSON (including \`framing\`) for this scenario.

SCENARIO: ${query}
MODE: ${config.researchMode} | SCOPE: ${config.jurisdictionScope}
TOGGLES: cases=${config.bailiiAndTna}, statutes=${config.legislationGovUk}, commentary=${config.openAccessCommentary}, ukOfficial=${config.ukOfficialDatabases !== false}${sweeps.pointInTimeDateUsed ? ` | POINT_IN_TIME=${sweeps.pointInTimeDateUsed}` : ''}${hintsBlock}${compactLens ? `\n${compactLens}` : ''}${localLines}
TNA CASES (NEWEST FIRST — PRIORITISE FIRST):
${tnaLines}${citedLines}${extraLines}${ukOfficialLines}
LEGISLATION.GOV.UK${pitLabel}:
${legLines}${bailiiLines}
RULES: Populate \`framing\` (3-5 facts, doctrines, causes/defences, limitation alerts, 2 statutory queries, 2 common-law queries, 2-3 keywords). MULTI-ISSUE COMPLETENESS: Address EVERY distinct factual limb/transaction (including separate 'Separately...' events) and every pre-spotted doctrine/statute above with dedicated \`analysisSections\`, \`cases\`, and \`statutes\`—even when Step 0 Local Corpora only hit one issue. If cases=true, combine ALL relevant authorities across Step 0 local corpora and newly retrieved TNA/GOV.UK/Judiciary/BAILII hits (6-12 authorities total when multiple issues/sources match), ranked strictly by authority Tier 1->5 and newest-first within each tier, 1-2 crisp sentences each. Include all cases in oscolaFootnotes ('.') and tableOfCases (no '.').`;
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
    const localBadgePrefix = result.localCorpusHitsCount > 0 ? `Local Corpus: ${result.localCorpusHitsCount} · ` : '';
    addPill(`${result.modelUsed} · ${localBadgePrefix}TNA: ${result.tnaFeedHitsCount} · Leg.gov.uk: ${result.legislationFeedHitsCount}`, 'tag-query');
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

  function renderCitatorBox(box, res) {
    box.innerHTML = '';
    box.classList.remove('hidden', 'citator-good', 'citator-warn', 'citator-adverse');
    box.className = `citator-panel ${res.status.tone === 'adverse' ? 'citator-adverse' : res.status.tone === 'warn' ? 'citator-warn' : res.status.tone === 'good' ? 'citator-good' : ''}`;

    const header = document.createElement('div');
    header.className = 'citator-item-header';
    const badge = document.createElement('strong');
    badge.textContent = `${res.status.label} · ${res.targetQuery}`;
    header.appendChild(badge);
    box.appendChild(header);

    const sum = document.createElement('p');
    sum.className = 'muted-small';
    sum.style.color = 'inherit';
    sum.textContent = res.summary;
    box.appendChild(sum);

    res.citingCases.forEach((hit) => {
      const item = document.createElement('div');
      item.className = 'citator-item';
      const top = document.createElement('div');
      top.className = 'citator-item-header';
      const title = document.createElement('strong');
      title.textContent = hit.title;
      const tag = document.createElement('span');
      tag.className = 'tag tag-navy';
      tag.textContent = hit.treatmentTag;
      top.append(title, tag);
      item.appendChild(top);

      if (hit.contextSnippet) {
        const snip = document.createElement('p');
        snip.style.margin = '4px 0';
        snip.textContent = hit.contextSnippet;
        item.appendChild(snip);
      }

      const metaRow = document.createElement('div');
      metaRow.className = 'citator-item-header';
      const src = document.createElement('span');
      src.className = 'muted-small';
      src.textContent = `${hit.sourceLabel}${hit.publishedDate ? ` · ${hit.publishedDate}` : ''}`;
      metaRow.appendChild(src);
      if (isSafeHttpUrl(hit.url)) {
        const a = document.createElement('a');
        a.href = hit.url;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        a.className = 'link-btn';
        a.textContent = 'Open Citing Judgment ↗';
        metaRow.appendChild(a);
      }
      item.appendChild(metaRow);
      box.appendChild(item);
    });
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

      const citatorBox = document.createElement('div');
      citatorBox.className = 'citator-panel hidden';

      const actions = document.createElement('div');
      actions.className = 'case-actions';
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn-secondary';
      copyBtn.type = 'button';
      copyBtn.textContent = 'Copy OSCOLA';
      copyBtn.onclick = () => copyText('OSCOLA citation', stripMarkdown(c.oscolaCitation));
      actions.appendChild(copyBtn);

      const goodLawBtn = document.createElement('button');
      goodLawBtn.className = 'btn-secondary';
      goodLawBtn.type = 'button';
      goodLawBtn.textContent = '⚖ Check Good Law';
      goodLawBtn.onclick = async () => {
        goodLawBtn.disabled = true;
        goodLawBtn.textContent = 'Checking TNA & Local Vault…';
        try {
          const res = await verifyCaseCitationTreatment(c);
          renderCitatorBox(citatorBox, res);
        } catch (err) {
          citatorBox.className = 'citator-panel citator-warn';
          citatorBox.classList.remove('hidden');
          citatorBox.textContent = `Citator check failed: ${err.message || 'network error'}`;
        } finally {
          goodLawBtn.disabled = false;
          goodLawBtn.textContent = '↻ Re-check Good Law';
        }
      };
      actions.appendChild(goodLawBtn);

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

      card.append(badges, cit, actions, citatorBox, audit);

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

    const pitDate = String(result.config?.pointInTimeDate || '').trim();
    if (/^\d{4}-\d{2}-\d{2}$/.test(pitDate)) {
      const banner = document.createElement('div');
      banner.className = 'pit-banner';
      banner.textContent = `Historical Point-in-Time Statutes Active: As at ${pitDate} (legislation.gov.uk/${pitDate}/data.xml)`;
      p.appendChild(banner);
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

      const pitBox = document.createElement('div');
      pitBox.className = 'pit-snapshot-box hidden';

      const actions = document.createElement('div');
      actions.className = 'case-actions';
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn-secondary';
      copyBtn.type = 'button';
      copyBtn.textContent = 'Copy OSCOLA';
      copyBtn.onclick = () => copyText('statute citation', stripMarkdown(s.oscolaCitation));
      actions.appendChild(copyBtn);

      if (/^\d{4}-\d{2}-\d{2}$/.test(pitDate) && buildLegislationPointInTimeUrls(s.url, pitDate)) {
        const pitBtn = document.createElement('button');
        pitBtn.className = 'btn-secondary';
        pitBtn.type = 'button';
        pitBtn.textContent = `📜 As at ${pitDate}`;
        pitBtn.onclick = async () => {
          pitBtn.disabled = true;
          pitBtn.textContent = 'Loading CLML XML…';
          try {
            const snap = await fetchPointInTimeStatuteSnapshot(s.url, pitDate, getCorsProxy());
            pitBox.innerHTML = '';
            pitBox.classList.remove('hidden');
            const heading = document.createElement('h4');
            heading.textContent = `Historical Wording Snapshot (As at ${pitDate})`;
            pitBox.appendChild(heading);
            if (!snap) {
              const errP = document.createElement('p');
              errP.className = 'muted-small';
              errP.textContent = `No historical CLML snapshot returned for ${pitDate} (check CORS proxy setting if remote feed blocked browser request).`;
              pitBox.appendChild(errP);
            } else {
              const exP = document.createElement('p');
              exP.textContent = snap.excerpt || 'Historical XML loaded cleanly; open legislation.gov.uk to inspect full enacted sections.';
              pitBox.appendChild(exP);
              if (isSafeHttpUrl(snap.htmlUrl)) {
                const a = document.createElement('a');
                a.href = snap.htmlUrl;
                a.target = '_blank';
                a.rel = 'noopener noreferrer';
                a.className = 'link-btn';
                a.textContent = `Open ${pitDate} Version on legislation.gov.uk ↗`;
                pitBox.appendChild(a);
              }
            }
          } finally {
            pitBtn.disabled = false;
            pitBtn.textContent = `📜 As at ${pitDate}`;
          }
        };
        actions.appendChild(pitBtn);
      }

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

      card.append(badges, h, prov, actions, pitBox);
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
    document.querySelectorAll('input[name="researchMode"], input[name="jurisdictionScope"], #toggleBailiiTna, #toggleLegislation, #toggleCommentary, #toggleUkOfficial, #deepAnalysisToggle, #twoStepIssueSpotterToggle')
      .forEach((ctrl) => ctrl.addEventListener('change', saveWorkspacePrefs));
    if (el('pointInTimeDateInput')) {
      el('pointInTimeDateInput').addEventListener('input', saveWorkspacePrefs);
    }
    document.querySelectorAll('.pit-preset-btn').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (el('pointInTimeDateInput')) {
          el('pointInTimeDateInput').value = btn.dataset.pit || '';
          saveWorkspacePrefs();
        }
      });
    });

    document.querySelectorAll('.chip-btn[data-sample]').forEach((btn) => {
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
          openrouter: el('vaultOpenRouterKeyInput').value,
          nvidia: el('vaultNvidiaKeyInput').value,
          cloudflareAccountId: el('vaultCloudflareAccountInput').value,
          cloudflareToken: el('vaultCloudflareTokenInput').value,
          groq: el('vaultGroqKeyInput').value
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
      'vaultOpenRouterKeyInput', 'vaultNvidiaKeyInput',
      'vaultCloudflareAccountInput', 'vaultCloudflareTokenInput', 'vaultGroqKeyInput'
    ].forEach((id) => {
      el(id).addEventListener('input', updateFailoverPreview);
      el(id).addEventListener('change', updateFailoverPreview);
    });

    el('apiProviderSelect').onchange = () => {
      syncProviderVisibility(el('apiProviderSelect').value);
      updateFailoverPreview();
    };
    el('presetOpenRouterBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://openrouter.ai/api/v1';
      el('openAiModelInput').value = 'openrouter/free';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetNvidiaBtn').onclick = () => {
      el('openAiBaseUrlInput').value = 'https://integrate.api.nvidia.com/v1';
      el('openAiModelInput').value = 'meta/llama-3.3-70b-instruct';
      el('liveOpenAiModelsRow').innerHTML = '';
      updateFailoverPreview();
    };
    el('presetCloudflareBtn').onclick = () => {
      const acct = (el('vaultCloudflareAccountInput').value || '').trim() || '<ACCOUNT_ID>';
      el('openAiBaseUrlInput').value = `https://api.cloudflare.com/client/v4/accounts/${acct}/ai/v1`;
      el('openAiModelInput').value = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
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
      el('vaultOpenRouterKeyInput').value = vault.openrouter;
      el('vaultNvidiaKeyInput').value = vault.nvidia;
      el('vaultCloudflareAccountInput').value = vault.cloudflareAccountId;
      el('vaultCloudflareTokenInput').value = vault.cloudflareToken;
      el('vaultGroqKeyInput').value = vault.groq;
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
        openrouter: el('vaultOpenRouterKeyInput').value.trim(),
        nvidia: el('vaultNvidiaKeyInput').value.trim(),
        cloudflareAccountId: el('vaultCloudflareAccountInput').value.trim(),
        cloudflareToken: el('vaultCloudflareTokenInput').value.trim(),
        groq: el('vaultGroqKeyInput').value.trim()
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

    // ---- Local Case-Law & Open Research Corpora Vault UI ----
    const setCorpusStatus = (msg) => {
      const box = el('corpusStatusMsg');
      if (!box) return;
      if (!msg) {
        box.textContent = '';
        box.classList.add('hidden');
      } else {
        box.textContent = msg;
        box.classList.remove('hidden');
      }
    };

    const refreshLocalCorpusUi = async () => {
      const stats = await getLocalCorpusStats();
      if (el('corpusCountBadge')) el('corpusCountBadge').textContent = String(stats.totalCount);
      if (el('corpusModalTotal')) el('corpusModalTotal').textContent = String(stats.totalCount);
      if (el('welcomeTileVaultBadge')) {
        el('welcomeTileVaultBadge').textContent = stats.totalCount > 0 ? `${stats.totalCount} saved` : 'Open Vault';
      }
      if (el('welcomeTileVaultBtn')) {
        el('welcomeTileVaultBtn').classList.toggle('selected', stats.totalCount > 0 && isPrioritiseLocalCorpusEnabled());
      }
      const listEl = el('corpusBucketsList');
      if (!listEl) return;
      listEl.innerHTML = '';
      if (!stats.buckets.length) {
        listEl.innerHTML = '<p class="muted-small">No local case-law corpus indexed yet. Import an open research dataset or mirror TNA/GOV.UK/Judiciary above.</p>';
        return;
      }
      stats.buckets.forEach((b) => {
        const row = document.createElement('div');
        row.className = 'recent-item';
        const info = document.createElement('div');
        info.style.flex = '1';
        const title = document.createElement('div');
        title.className = 'recent-title';
        title.textContent = b.corpusName;
        const meta = document.createElement('div');
        meta.className = 'recent-meta';
        meta.textContent = `${b.count} rulings · ${b.isUserCorpus ? 'Imported / Mirrored (Boosted Priority)' : 'Auto-Cached Feed'}`;
        info.append(title, meta);
        const del = document.createElement('button');
        del.type = 'button';
        del.className = 'link-btn';
        del.textContent = '✕';
        del.onclick = async () => {
          await clearLocalCorpusBucket(b.corpusName);
          setCorpusStatus(`Removed '${b.corpusName}' from local IndexedDB.`);
          await refreshLocalCorpusUi();
        };
        row.append(info, del);
        listEl.appendChild(row);
      });
    };

    if (el('prioritiseLocalCorpusToggle')) {
      el('prioritiseLocalCorpusToggle').checked = isPrioritiseLocalCorpusEnabled();
      el('prioritiseLocalCorpusToggle').onchange = (ev) => {
        localStorage.setItem(STORAGE_KEY_PRIORITISE_LOCAL, String(Boolean(ev.target.checked)));
        showToast(ev.target.checked ? 'Local Corpora prioritised FIRST (Token Saver).' : 'Local Corpora used alongside live web sweeps.');
      };
    }

    const openCorpusModal = async () => {
      await refreshLocalCorpusUi();
      el('corpusModalBackdrop').classList.remove('hidden');
    };
    if (el('openCorpusBtn')) el('openCorpusBtn').onclick = openCorpusModal;
    if (el('openCorpusFromErrorBtn')) el('openCorpusFromErrorBtn').onclick = openCorpusModal;
    if (el('welcomeTileVaultBtn')) el('welcomeTileVaultBtn').onclick = openCorpusModal;
    if (el('welcomeTilePitBtn')) {
      el('welcomeTilePitBtn').onclick = () => {
        if (el('sidebarControls')) el('sidebarControls').classList.add('open');
        const pitInput = el('pointInTimeDateInput');
        if (pitInput) {
          pitInput.scrollIntoView({ behavior: 'smooth', block: 'center' });
          pitInput.focus();
        }
      };
    }
    if (el('welcomeTileUkOfficialBtn')) {
      el('welcomeTileUkOfficialBtn').onclick = () => {
        const toggle = el('toggleUkOfficial');
        if (toggle) {
          toggle.checked = !toggle.checked;
          saveWorkspacePrefs();
          showToast(toggle.checked
            ? 'HMRC, Hansard & Gazette official sweeps enabled.'
            : 'HMRC, Hansard & Gazette official sweeps paused.');
        }
      };
    }
    if (el('welcomeTileCitatorBtn')) {
      el('welcomeTileCitatorBtn').onclick = () => {
        const box = el('quickCitatorBox');
        if (!box) return;
        box.classList.remove('hidden');
        el('quickCitatorInput')?.focus();
      };
    }
    if (el('closeQuickCitatorBtn')) {
      el('closeQuickCitatorBtn').onclick = () => el('quickCitatorBox')?.classList.add('hidden');
    }
    const runQuickCitatorUi = async () => {
      const q = (el('quickCitatorInput')?.value || '').trim();
      const out = el('quickCitatorOutput');
      if (!out) return;
      if (!q) {
        out.innerHTML = '<p class="muted-small">Enter a case name or neutral citation (e.g. [2015] UKSC 11).</p>';
        return;
      }
      out.innerHTML = '<p class="muted-small">Checking Local Vault &amp; TNA Reverse Citations (0 AI tokens)…</p>';
      try {
        const res = await verifyCaseCitationTreatment({ caseName: q, oscolaCitation: q });
        out.innerHTML = '';
        const badge = document.createElement('span');
        badge.className = 'tag';
        badge.textContent = res.statusLabel;
        const summary = document.createElement('p');
        summary.className = 'muted-small';
        summary.style.marginTop = '6px';
        summary.textContent = res.summary;
        out.append(badge, summary);
        (res.citingCases || []).slice(0, 4).forEach((hit) => {
          const item = document.createElement('div');
          item.className = 'recent-item';
          item.style.flexDirection = 'column';
          item.style.alignItems = 'flex-start';
          item.style.marginTop = '6px';
          const t = document.createElement('div');
          t.className = 'recent-title';
          t.textContent = `${hit.treatmentTag ? `[${hit.treatmentTag}] ` : ''}${hit.title}`;
          item.appendChild(t);
          if (hit.contextSnippet) {
            const s = document.createElement('div');
            s.className = 'muted-small';
            s.textContent = hit.contextSnippet;
            item.appendChild(s);
          }
          if (isSafeHttpUrl(hit.url)) {
            const a = document.createElement('a');
            a.href = hit.url;
            a.target = '_blank';
            a.rel = 'noopener noreferrer';
            a.className = 'chip-btn';
            a.style.marginTop = '4px';
            a.textContent = 'Open TNA Judgment ↗';
            item.appendChild(a);
          }
          out.appendChild(item);
        });
      } catch (err) {
        out.innerHTML = '';
        const p = document.createElement('p');
        p.className = 'muted-small';
        p.textContent = err?.message || 'Unable to query reverse citations right now.';
        out.appendChild(p);
      }
    };
    if (el('runQuickCitatorBtn')) el('runQuickCitatorBtn').onclick = runQuickCitatorUi;
    if (el('quickCitatorInput')) {
      el('quickCitatorInput').onkeydown = (ev) => {
        if (ev.key === 'Enter') {
          ev.preventDefault();
          runQuickCitatorUi();
        }
      };
    }
    if (el('closeCorpusBtn')) el('closeCorpusBtn').onclick = () => el('corpusModalBackdrop').classList.add('hidden');
    if (el('doneCorpusBtn')) el('doneCorpusBtn').onclick = () => el('corpusModalBackdrop').classList.add('hidden');

    const runOfflineCorpusSearchUi = async () => {
      const q = (el('corpusSearchInput')?.value || '').trim();
      const box = el('corpusSearchResults');
      if (!box) return;
      box.innerHTML = '';
      if (!q) {
        setCorpusStatus('Enter keywords to search local IndexedDB corpora.');
        return;
      }
      const hits = await searchLocalCorpus([q], 12);
      if (!hits.length) {
        setCorpusStatus(`No offline matches for '${q}'. Import an Open Research Corpus or mirror TNA/GOV.UK first.`);
        return;
      }
      setCorpusStatus(`Found ${hits.length} offline judgment(s) using 0 API tokens.`);
      hits.forEach((h) => {
        const row = document.createElement('div');
        row.className = 'recent-item';
        row.style.flexDirection = 'column';
        row.style.alignItems = 'flex-start';
        const title = document.createElement('div');
        title.className = 'recent-title';
        title.textContent = h.title;
        const meta = document.createElement('div');
        meta.className = 'recent-meta';
        meta.textContent = `${h.sweepSource} · ${h.courtOrType}${h.published ? ` · ${h.published}` : ''}`;
        const snip = document.createElement('div');
        snip.className = 'muted-small';
        snip.textContent = h.summary;
        const actRow = document.createElement('div');
        actRow.style.display = 'flex';
        actRow.style.gap = '8px';
        actRow.style.marginTop = '4px';
        const copyBtn = document.createElement('button');
        copyBtn.type = 'button';
        copyBtn.className = 'chip-btn';
        copyBtn.textContent = 'Copy Title';
        copyBtn.onclick = () => copyText('case citation', h.title);
        actRow.appendChild(copyBtn);
        if (isSafeHttpUrl(h.url)) {
          const link = document.createElement('a');
          link.href = h.url;
          link.target = '_blank';
          link.rel = 'noopener noreferrer';
          link.className = 'chip-btn';
          link.textContent = 'Open Source ↗';
          actRow.appendChild(link);
        }
        row.append(title, meta, snip, actRow);
        box.appendChild(row);
      });
    };
    if (el('corpusSearchBtn')) el('corpusSearchBtn').onclick = runOfflineCorpusSearchUi;
    if (el('corpusSearchInput')) {
      el('corpusSearchInput').onkeydown = (ev) => {
        if (ev.key === 'Enter') {
          ev.preventDefault();
          runOfflineCorpusSearchUi();
        }
      };
    }

    if (el('corpusFileBtn')) el('corpusFileBtn').onclick = () => el('corpusFileInput').click();
    if (el('corpusFileInput')) {
      el('corpusFileInput').onchange = async (ev) => {
        const file = ev.target.files?.[0];
        ev.target.value = '';
        if (!file) return;
        const label = (el('corpusLabelInput')?.value || '').trim() || file.name.replace(/\.[^.]+$/, '');
        setCorpusStatus(`Indexing ${file.name} locally into IndexedDB…`);
        try {
          const buf = await file.arrayBuffer();
          const res = await importCorpusFromArrayBuffer(buf, file.name, label);
          const truncNote = res.truncated ? ' (capped at batch limit)' : '';
          setCorpusStatus(`Indexed ${res.importedCount} case(s) into '${res.corpusName}'${truncNote}.`);
          await refreshLocalCorpusUi();
        } catch (err) {
          setCorpusStatus(`Import failed: ${err.message || 'unable to parse file'}`);
        }
      };
    }

    if (el('presetLexlmsBtn')) {
      el('presetLexlmsBtn').onclick = () => {
        el('corpusUrlInput').value = LEXLMS_UK_COURTS_URL;
        el('corpusLabelInput').value = 'lexlms/lex_files (UK Courts)';
      };
    }

    if (el('corpusDownloadUrlBtn')) {
      el('corpusDownloadUrlBtn').onclick = async () => {
        const rawUrl = (el('corpusUrlInput')?.value || '').trim();
        if (!isSafeHttpUrl(rawUrl)) {
          setCorpusStatus('Enter a valid https:// Open Research Corpus URL.');
          return;
        }
        const btn = el('corpusDownloadUrlBtn');
        btn.disabled = true;
        setCorpusStatus('Downloading open corpus archive into local IndexedDB…');
        try {
          const resp = await fetch(applyProxy(rawUrl, getCorsProxy()));
          if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
          const buf = await resp.arrayBuffer();
          const guessName = rawUrl.split('?')[0].split('/').pop() || 'corpus.zip';
          const label = (el('corpusLabelInput')?.value || '').trim() || guessName;
          const res = await importCorpusFromArrayBuffer(buf, guessName, label);
          const truncNote = res.truncated ? ' (capped at batch limit)' : '';
          setCorpusStatus(`Downloaded & indexed ${res.importedCount} case(s) into '${res.corpusName}'${truncNote}.`);
          await refreshLocalCorpusUi();
        } catch (err) {
          setCorpusStatus(`Download failed: ${err.message || 'CORS/network error (pick a downloaded .zip/.jsonl file directly if remote host blocks browser CORS)'}`);
        } finally {
          btn.disabled = false;
        }
      };
    }

    const bindMirrorBtn = (btnId, sourceType, label) => {
      const btn = el(btnId);
      if (!btn) return;
      btn.onclick = async () => {
        btn.disabled = true;
        setCorpusStatus(`Mirroring latest batch from ${label} into local IndexedDB…`);
        try {
          const count = await syncLiveDatabaseToLocal(sourceType);
          setCorpusStatus(count > 0
            ? `Mirrored ${count} live rulings from ${label} into local IndexedDB.`
            : `No rulings returned from ${label} (check CORS proxy setting if browser blocked remote feed).`);
          await refreshLocalCorpusUi();
        } catch (err) {
          setCorpusStatus(`Mirror failed: ${err.message || 'network error'}`);
        } finally {
          btn.disabled = false;
        }
      };
    };
    bindMirrorBtn('syncTnaLocalBtn', 'tna', 'TNA Find Case Law');
    bindMirrorBtn('syncGovUkLocalBtn', 'govuk', 'GOV.UK Tribunals');
    bindMirrorBtn('syncJudiciaryLocalBtn', 'judiciary', 'Courts & Tribunals Judiciary');

    if (el('clearAllCorpusBtn')) {
      el('clearAllCorpusBtn').onclick = async () => {
        await clearLocalCorpusBucket(null);
        if (el('corpusSearchResults')) el('corpusSearchResults').innerHTML = '';
        setCorpusStatus('Cleared all locally indexed case-law corpora.');
        await refreshLocalCorpusUi();
      };
    }

    refreshLocalCorpusUi();
  });
})();
