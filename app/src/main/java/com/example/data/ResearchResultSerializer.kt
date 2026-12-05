package com.example.data

import com.example.ai.optCleanString
import com.example.model.AnalysisSection
import com.example.model.AuthorityCurrencyStatus
import com.example.model.CaseAuthority
import com.example.model.CommentarySource
import com.example.model.GroundingSource
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.LegalPlaybook
import com.example.model.LegalResearchResult
import com.example.model.ResearchMode
import com.example.model.SourceToggles
import com.example.model.StatuteAuthority
import com.example.model.WorkspaceConfig
import org.json.JSONArray
import org.json.JSONObject

object ResearchResultSerializer {

    fun toJson(result: LegalResearchResult): String {
        val root = JSONObject().apply {
            put("query", result.query)
            put("config", JSONObject().apply {
                put("researchMode", result.config.researchMode.name)
                put("jurisdictionScope", result.config.jurisdictionScope.name)
                put("deepAnalysisPro", result.config.deepAnalysisPro)
                put("twoStepIssueSpotter", result.config.twoStepIssueSpotter)
                put("bailiiAndTna", result.config.sourceToggles.bailiiAndTna)
                put("legislationGovUk", result.config.sourceToggles.legislationGovUk)
                put("openAccessCommentary", result.config.sourceToggles.openAccessCommentary)
                put("ukOfficialDatabases", result.config.sourceToggles.ukOfficialDatabases)
                put("playbook", result.config.playbook.name)
                put("activeSkillId", result.config.activeSkillId)
                put("activeSkillName", result.config.activeSkillName)
                put("pointInTimeDate", result.config.pointInTimeDate)
            })
            put("framing", JSONObject().apply {
                put("chronologicalMaterialFacts", JSONArray(result.framing.chronologicalMaterialFacts))
                put("legalDoctrinesAndIssues", JSONArray(result.framing.legalDoctrinesAndIssues))
                put("causesOfActionAndProtections", JSONArray(result.framing.causesOfActionAndProtections))
                put("limitationAlerts", JSONArray(result.framing.limitationAlerts))
                put("statutorySearchQueries", JSONArray(result.framing.statutorySearchQueries))
                put("commonLawSearchQueries", JSONArray(result.framing.commonLawSearchQueries))
                put("statuteTitleKeywords", JSONArray(result.framing.statuteTitleKeywords))
            })
            put("executiveSummary", result.executiveSummary)
            put("analysisFrameworkLabel", result.analysisFrameworkLabel)
            put("analysisSections", JSONArray().apply {
                result.analysisSections.forEach { sec ->
                    put(JSONObject().apply {
                        put("heading", sec.heading)
                        put("body", sec.body)
                    })
                }
            })
            put("proceduralAndLimitationNotes", result.proceduralAndLimitationNotes)
            put("cases", JSONArray().apply {
                result.cases.forEach { c ->
                    put(JSONObject().apply {
                        put("caseName", c.caseName)
                        put("oscolaCitation", c.oscolaCitation)
                        put("url", c.url)
                        put("tier", c.tier)
                        put("tierLabel", c.tierLabel)
                        put("courtName", c.courtName)
                        put("decisionYear", c.decisionYear)
                        put("authorityStatus", c.authorityStatus.name)
                        put("currencyExplanation", c.currencyExplanation)
                        put("subsequentTreatment", c.subsequentTreatment)
                        put("materialFacts", c.materialFacts)
                        put("ratioDecidendi", c.ratioDecidendi)
                        put("notableObiter", c.notableObiter)
                    })
                }
            })
            put("statutes", JSONArray().apply {
                result.statutes.forEach { s ->
                    put(JSONObject().apply {
                        put("title", s.title)
                        put("oscolaCitation", s.oscolaCitation)
                        put("legislationType", s.legislationType)
                        put("inForceStatus", s.inForceStatus)
                        put("relevantProvisions", s.relevantProvisions)
                        put("url", s.url)
                    })
                }
            })
            put("commentary", JSONArray().apply {
                result.commentary.forEach { item ->
                    put(JSONObject().apply {
                        put("title", item.title)
                        put("oscolaCitation", item.oscolaCitation)
                        put("sourceType", item.sourceType)
                        put("keyTakeaways", item.keyTakeaways)
                        put("url", item.url)
                    })
                }
            })
            put("oscolaFootnotes", JSONArray(result.oscolaFootnotes))
            put("tableOfCases", JSONArray(result.tableOfCases))
            put("tableOfLegislation", JSONArray(result.tableOfLegislation))
            put("webSearchQueriesExecuted", JSONArray(result.webSearchQueriesExecuted))
            put("groundingSources", JSONArray().apply {
                result.groundingSources.forEach { src ->
                    put(JSONObject().apply {
                        put("title", src.title)
                        put("url", src.url)
                    })
                }
            })
            put("modelUsed", result.modelUsed)
            put("tnaFeedHitsCount", result.tnaFeedHitsCount)
            put("legislationFeedHitsCount", result.legislationFeedHitsCount)
            put("localCorpusHitsCount", result.localCorpusHitsCount)
        }
        return root.toString()
    }

    fun fromJson(
        jsonString: String,
        cachedAtMillis: Long? = null
    ): LegalResearchResult {
        val root = JSONObject(jsonString)
        val cfgObj = root.optJSONObject("config") ?: JSONObject()
        val mode = ResearchMode.entries.firstOrNull {
            it.name == cfgObj.optString("researchMode")
        } ?: ResearchMode.LAW_STUDENT
        val scope = JurisdictionScope.entries.firstOrNull {
            it.name == cfgObj.optString("jurisdictionScope")
        } ?: JurisdictionScope.INCLUDE_PERSUASIVE
        val config = WorkspaceConfig(
            researchMode = mode,
            jurisdictionScope = scope,
            sourceToggles = SourceToggles(
                bailiiAndTna = cfgObj.optBoolean("bailiiAndTna", true),
                legislationGovUk = cfgObj.optBoolean("legislationGovUk", true),
                openAccessCommentary = cfgObj.optBoolean("openAccessCommentary", true),
                ukOfficialDatabases = cfgObj.optBoolean("ukOfficialDatabases", true)
            ),
            deepAnalysisPro = cfgObj.optBoolean("deepAnalysisPro", false),
            twoStepIssueSpotter = cfgObj.optBoolean("twoStepIssueSpotter", false),
            playbook = LegalPlaybook.fromStored(cfgObj.optCleanString("playbook")),
            activeSkillId = cfgObj.optCleanString("activeSkillId"),
            activeSkillName = cfgObj.optCleanString("activeSkillName"),
            pointInTimeDate = cfgObj.optCleanString("pointInTimeDate")
        )

        val fObj = root.optJSONObject("framing") ?: JSONObject()
        val framing = IssueFraming(
            chronologicalMaterialFacts = fObj.optStringList("chronologicalMaterialFacts"),
            legalDoctrinesAndIssues = fObj.optStringList("legalDoctrinesAndIssues"),
            causesOfActionAndProtections = fObj.optStringList("causesOfActionAndProtections"),
            limitationAlerts = fObj.optStringList("limitationAlerts"),
            statutorySearchQueries = fObj.optStringList("statutorySearchQueries"),
            commonLawSearchQueries = fObj.optStringList("commonLawSearchQueries"),
            statuteTitleKeywords = fObj.optStringList("statuteTitleKeywords")
        )

        val sectionsArr = root.optJSONArray("analysisSections") ?: JSONArray()
        val sections = (0 until sectionsArr.length()).mapNotNull { i ->
            val obj = sectionsArr.optJSONObject(i) ?: return@mapNotNull null
            AnalysisSection(
                heading = obj.optString("heading", ""),
                body = obj.optString("body", "")
            )
        }

        val casesArr = root.optJSONArray("cases") ?: JSONArray()
        val cases = (0 until casesArr.length()).mapNotNull { i ->
            val obj = casesArr.optJSONObject(i) ?: return@mapNotNull null
            CaseAuthority(
                caseName = obj.optString("caseName", ""),
                oscolaCitation = obj.optString("oscolaCitation", ""),
                url = obj.optString("url", ""),
                tier = obj.optInt("tier", 5),
                tierLabel = obj.optString("tierLabel", ""),
                courtName = obj.optString("courtName", ""),
                decisionYear = obj.optString("decisionYear", ""),
                authorityStatus = AuthorityCurrencyStatus.fromWire(obj.optString("authorityStatus", "")),
                currencyExplanation = obj.optString("currencyExplanation", ""),
                subsequentTreatment = obj.optString("subsequentTreatment", ""),
                materialFacts = obj.optString("materialFacts", ""),
                ratioDecidendi = obj.optString("ratioDecidendi", ""),
                notableObiter = obj.optString("notableObiter", "")
            )
        }

        val statutesArr = root.optJSONArray("statutes") ?: JSONArray()
        val statutes = (0 until statutesArr.length()).mapNotNull { i ->
            val obj = statutesArr.optJSONObject(i) ?: return@mapNotNull null
            StatuteAuthority(
                title = obj.optString("title", ""),
                oscolaCitation = obj.optString("oscolaCitation", ""),
                legislationType = obj.optString("legislationType", ""),
                inForceStatus = obj.optString("inForceStatus", ""),
                relevantProvisions = obj.optString("relevantProvisions", ""),
                url = obj.optString("url", "")
            )
        }

        val commentaryArr = root.optJSONArray("commentary") ?: JSONArray()
        val commentary = (0 until commentaryArr.length()).mapNotNull { i ->
            val obj = commentaryArr.optJSONObject(i) ?: return@mapNotNull null
            CommentarySource(
                title = obj.optString("title", ""),
                oscolaCitation = obj.optString("oscolaCitation", ""),
                sourceType = obj.optString("sourceType", ""),
                keyTakeaways = obj.optString("keyTakeaways", ""),
                url = obj.optString("url", "")
            )
        }

        val groundingArr = root.optJSONArray("groundingSources") ?: JSONArray()
        val groundingSources = (0 until groundingArr.length()).mapNotNull { i ->
            val obj = groundingArr.optJSONObject(i) ?: return@mapNotNull null
            GroundingSource(
                title = obj.optString("title", ""),
                url = obj.optString("url", "")
            )
        }

        return LegalResearchResult(
            query = root.optString("query", ""),
            config = config,
            framing = framing,
            executiveSummary = root.optString("executiveSummary", ""),
            analysisFrameworkLabel = root.optString("analysisFrameworkLabel", ""),
            analysisSections = sections,
            proceduralAndLimitationNotes = root.optString("proceduralAndLimitationNotes", ""),
            cases = cases,
            statutes = statutes,
            commentary = commentary,
            oscolaFootnotes = root.optStringList("oscolaFootnotes"),
            tableOfCases = root.optStringList("tableOfCases"),
            tableOfLegislation = root.optStringList("tableOfLegislation"),
            webSearchQueriesExecuted = root.optStringList("webSearchQueriesExecuted"),
            groundingSources = groundingSources,
            modelUsed = root.optString("modelUsed", ""),
            tnaFeedHitsCount = root.optInt("tnaFeedHitsCount", 0),
            legislationFeedHitsCount = root.optInt("legislationFeedHitsCount", 0),
            localCorpusHitsCount = root.optInt("localCorpusHitsCount", 0),
            servedFromCache = cachedAtMillis != null,
            cachedAtMillis = cachedAtMillis
        )
    }

    private fun JSONObject.optStringList(key: String): List<String> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            arr.optString(idx, "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
