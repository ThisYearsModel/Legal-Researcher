package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.LegalResearchResult
import com.example.model.RecentSearchSummary
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

@Entity(tableName = "cached_research_packs")
data class CachedResearchPackEntity(
    @PrimaryKey val cacheKey: String,
    val queryText: String,
    val headline: String,
    val modeLabel: String,
    val jurisdictionLabel: String,
    val deepAnalysisPro: Boolean,
    val caseCount: Int,
    val statuteCount: Int,
    val resultJson: String,
    val createdAtMillis: Long
)

@Dao
interface ResearchCacheDao {
    @Query("SELECT * FROM cached_research_packs ORDER BY createdAtMillis DESC LIMIT 50")
    fun getAllRecent(): Flow<List<CachedResearchPackEntity>>

    @Query("SELECT * FROM cached_research_packs WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByCacheKey(cacheKey: String): CachedResearchPackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedResearchPackEntity)

    @Query("DELETE FROM cached_research_packs WHERE cacheKey = :cacheKey")
    suspend fun deleteByCacheKey(cacheKey: String)

    @Query("DELETE FROM cached_research_packs")
    suspend fun clearAll()
}

@Database(
    entities = [CachedResearchPackEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LegalResearchDatabase : RoomDatabase() {
    abstract fun researchCacheDao(): ResearchCacheDao

    companion object {
        @Volatile
        private var INSTANCE: LegalResearchDatabase? = null

        fun getInstance(context: Context): LegalResearchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LegalResearchDatabase::class.java,
                    "ew_legal_research_cache.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class ResearchCacheRepository(private val dao: ResearchCacheDao) {

    val recentSearches: Flow<List<RecentSearchSummary>> = dao.getAllRecent().map { entities ->
        entities.map { entity ->
            RecentSearchSummary(
                cacheKey = entity.cacheKey,
                queryText = entity.queryText,
                headline = entity.headline,
                modeLabel = entity.modeLabel,
                jurisdictionLabel = entity.jurisdictionLabel,
                deepAnalysisPro = entity.deepAnalysisPro,
                caseCount = entity.caseCount,
                statuteCount = entity.statuteCount,
                createdAtMillis = entity.createdAtMillis
            )
        }
    }

    fun buildCacheKey(query: String, config: WorkspaceConfig): String {
        val normalized = buildString {
            append(query.trim().lowercase().replace(Regex("\\s+"), " "))
            append("|").append(config.researchMode.name)
            append("|").append(config.jurisdictionScope.name)
            append("|").append(config.sourceToggles.bailiiAndTna)
            append("|").append(config.sourceToggles.legislationGovUk)
            append("|").append(config.sourceToggles.openAccessCommentary)
            append("|").append(config.sourceToggles.ukOfficialDatabases)
            append("|").append(config.deepAnalysisPro)
            append("|").append(config.twoStepIssueSpotter)
            append("|").append(config.playbook.name)
            append("|").append(config.activeSkillId)
            append("|").append(config.activeSkillInstructions.hashCode())
            append("|").append(config.pointInTimeDate.trim())
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun getCachedResult(query: String, config: WorkspaceConfig): LegalResearchResult? {
        val key = buildCacheKey(query, config)
        val entity = dao.getByCacheKey(key) ?: return null
        return runCatching {
            ResearchResultSerializer.fromJson(entity.resultJson, cachedAtMillis = entity.createdAtMillis)
        }.getOrNull()
    }

    suspend fun getCachedResultByKey(cacheKey: String): LegalResearchResult? {
        val entity = dao.getByCacheKey(cacheKey) ?: return null
        return runCatching {
            ResearchResultSerializer.fromJson(entity.resultJson, cachedAtMillis = entity.createdAtMillis)
        }.getOrNull()
    }

    suspend fun saveResult(result: LegalResearchResult) {
        val key = buildCacheKey(result.query, result.config)
        val headline = result.framing.legalDoctrinesAndIssues.firstOrNull()
            ?: result.query.take(80)
        val entity = CachedResearchPackEntity(
            cacheKey = key,
            queryText = result.query,
            headline = headline,
            modeLabel = result.config.researchMode.shortLabel,
            jurisdictionLabel = result.config.jurisdictionScope.shortLabel,
            deepAnalysisPro = result.config.deepAnalysisPro,
            caseCount = result.cases.size,
            statuteCount = result.statutes.size,
            resultJson = ResearchResultSerializer.toJson(result),
            createdAtMillis = System.currentTimeMillis()
        )
        dao.upsert(entity)
    }

    suspend fun deleteCached(cacheKey: String) {
        dao.deleteByCacheKey(cacheKey)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }
}
