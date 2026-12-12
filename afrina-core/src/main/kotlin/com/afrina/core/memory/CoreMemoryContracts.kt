package com.afrina.core.memory

import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.security.CoreActorPrincipal
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.math.sqrt

enum class CoreMemoryLayer {
    SHORT_TERM_WORKING,
    MEDIUM_TERM_EPISODIC_PROJECT,
    LONG_TERM_SEMANTIC_PREFERENCE,
}

enum class CoreMemoryReviewStatus {
    UNREVIEWED,
    OWNER_VERIFIED,
    OWNER_CORRECTED,
    OWNER_DISPUTED,
}

enum class CoreMemorySourceKind {
    INTERACTION,
    VERIFIED_EXPERIENCE,
    OWNER_DIRECT,
    PERSONA_DELEGATION,
    GRADUAL_CONSOLIDATION,
}

enum class CoreMemoryScope {
    SESSION_SHORT_TERM,
    APPLICATION_PROJECT,
    USER_LONG_TERM,
}

enum class CoreMemoryAccessOperation {
    READ,
    WRITE,
    UPDATE,
    DELETE,
    EXPORT,
    IMPORT,
}

enum class CoreMemoryRetrievalMode {
    VECTOR_AND_LEXICAL_SEMANTIC,
    LEXICAL_RANKED_EMBEDDING_PENDING,
}

enum class CoreMemoryImportMergeStrategy {
    SKIP_EXISTING,
    OVERWRITE_OLDER,
}

data class CoreMemoryProvenance(
    val sourcePersona: CorePersonaRole,
    val sourceKind: CoreMemorySourceKind,
    val sourceReferenceId: String,
    val lastReviewedByOwner: Boolean = false,
    val recordedAtEpochMs: Long,
)

data class CoreMemoryEntry(
    val id: String,
    val tenantNamespace: String,
    val layer: CoreMemoryLayer,
    val contentSummary: String,
    val dataClassification: CoreDataClassification,
    val provenance: CoreMemoryProvenance,
    val confidence: Double,
    val reviewStatus: CoreMemoryReviewStatus = CoreMemoryReviewStatus.UNREVIEWED,
    val ownerCorrectionNote: String? = null,
    val projectId: String? = null,
    val preferenceKey: String? = null,
    val verifiedExperienceCount: Int = 0,
    val updatedAtEpochMs: Long,
    val appId: String = DEFAULT_APP_ID,
    val userId: String = DEFAULT_USER_ID,
    val sessionId: String? = null,
    val memoryScope: CoreMemoryScope = when (layer) {
        CoreMemoryLayer.SHORT_TERM_WORKING -> CoreMemoryScope.SESSION_SHORT_TERM
        CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT -> CoreMemoryScope.APPLICATION_PROJECT
        CoreMemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE -> CoreMemoryScope.USER_LONG_TERM
    },
    val summaryTitle: String? = null,
    val tokenCountEstimate: Int = estimateTokenCount(contentSummary),
    val importanceScore: Double = initialImportanceFor(layer, confidence),
    val embeddingModelId: String? = null,
    val expiresAtEpochMs: Long? = null,
) {
    companion object {
        const val DEFAULT_APP_ID = "afrina_core"
        const val DEFAULT_USER_ID = "founder"

        fun estimateTokenCount(text: String): Int {
            val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            return (words * 1.35).toInt().coerceAtLeast(if (text.isBlank()) 0 else 1)
        }

        fun initialImportanceFor(layer: CoreMemoryLayer, confidence: Double): Double {
            val layerWeight = when (layer) {
                CoreMemoryLayer.SHORT_TERM_WORKING -> 0.45
                CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT -> 0.65
                CoreMemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE -> 0.85
            }
            return ((layerWeight + confidence.coerceIn(0.0, 1.0)) / 2.0).coerceIn(0.0, 1.0)
        }
    }
}

data class CoreMemoryAccessContext(
    val actor: CoreActorPrincipal,
    val appId: String = CoreMemoryEntry.DEFAULT_APP_ID,
    val userId: String = actor.actorId,
    val allowSensitiveOwnerData: Boolean = false,
)

sealed interface CoreMemoryEmbeddingResult {
    data class Success(
        val vector: List<Double>,
        val modelId: String,
        val isSimulated: Boolean = false,
    ) : CoreMemoryEmbeddingResult

    data class PendingIntegration(val reason: String) : CoreMemoryEmbeddingResult
}

/**
 * Extensible semantic embedding interface.
 * Never fakes vector embeddings when unconfigured: returns [CoreMemoryEmbeddingResult.PendingIntegration].
 */
interface CoreMemoryEmbeddingProvider {
    val providerId: String
    val isConfigured: Boolean
    val dimensions: Int

    suspend fun embed(text: String): CoreMemoryEmbeddingResult
}

object UnconfiguredMemoryEmbeddingProvider : CoreMemoryEmbeddingProvider {
    override val providerId: String = "embedding-unconfigured"
    override val isConfigured: Boolean = false
    override val dimensions: Int = 0

    override suspend fun embed(text: String): CoreMemoryEmbeddingResult =
        CoreMemoryEmbeddingResult.PendingIntegration(
            "Embedding provider is unconfigured; falling back honestly to lexical + metadata ranking."
        )
}

data class CoreMemorySearchQuery(
    val accessContext: CoreMemoryAccessContext,
    val queryText: String = "",
    val layer: CoreMemoryLayer? = null,
    val projectId: String? = null,
    val sessionId: String? = null,
    val maxResults: Int = 20,
    val nowEpochMs: Long = System.currentTimeMillis(),
    val targetTenantNamespace: String = accessContext.actor.tenantNamespace,
    val targetAppId: String = accessContext.appId,
    val targetUserId: String = accessContext.userId,
)

data class CoreMemorySearchHit(
    val entry: CoreMemoryEntry,
    val relevanceScore: Double,
    val semanticSimilarityScore: Double?,
    val lexicalMatchScore: Double,
)

data class CoreMemorySearchResult(
    val hits: List<CoreMemorySearchHit>,
    val retrievalMode: CoreMemoryRetrievalMode,
    val embeddingProviderId: String,
    val note: String,
)

data class CoreMemorySummary(
    val id: String,
    val tenantNamespace: String,
    val appId: String,
    val userId: String,
    val projectId: String? = null,
    val sessionId: String? = null,
    val summaryText: String,
    val sourceMemoryIds: List<String>,
    val tokenEstimate: Int,
    val createdAtEpochMs: Long,
)

data class CoreContextWindowRequest(
    val accessContext: CoreMemoryAccessContext,
    val queryText: String = "",
    val projectId: String? = null,
    val sessionId: String? = null,
    val maxTokenBudget: Int = 1024,
    val compactOverflowShortTerm: Boolean = false,
)

data class CoreContextWindowResult(
    val selectedEntries: List<CoreMemoryEntry>,
    val summariesIncluded: List<CoreMemorySummary>,
    val usedTokenBudget: Int,
    val maxTokenBudget: Int,
    val compactedNewSummary: CoreMemorySummary? = null,
)

@JsonClass(generateAdapter = true)
data class CoreSerializableMemoryRecord(
    val id: String,
    val tenantNamespace: String,
    val appId: String,
    val userId: String,
    val sessionId: String?,
    val layer: String,
    val memoryScope: String,
    val contentSummary: String,
    val summaryTitle: String?,
    val dataClassification: String,
    val sourcePersona: String,
    val sourceKind: String,
    val sourceReferenceId: String,
    val lastReviewedByOwner: Boolean,
    val recordedAtEpochMs: Long,
    val confidence: Double,
    val reviewStatus: String,
    val ownerCorrectionNote: String?,
    val projectId: String?,
    val preferenceKey: String?,
    val verifiedExperienceCount: Int,
    val tokenCountEstimate: Int,
    val importanceScore: Double,
    val expiresAtEpochMs: Long?,
    val updatedAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class CoreMemoryExportBundle(
    val schemaVersion: Int = 1,
    val tenantNamespace: String,
    val appId: String,
    val userId: String,
    val exportedAtEpochMs: Long,
    val entries: List<CoreSerializableMemoryRecord>,
)

/**
 * Stable 3-layer Memory interface for AFRINA AI CORE.
 */
interface CoreMemoryStore {
    fun observeMemories(): StateFlow<List<CoreMemoryEntry>>

    fun recordMemory(
        tenantNamespace: String,
        layer: CoreMemoryLayer,
        contentSummary: String,
        sourcePersona: CorePersonaRole,
        sourceKind: CoreMemorySourceKind,
        sourceReferenceId: String,
        dataClassification: CoreDataClassification,
        initialConfidence: Double = 0.60,
        projectId: String? = null,
        preferenceKey: String? = null,
        ownerDirect: Boolean = false,
        appId: String = CoreMemoryEntry.DEFAULT_APP_ID,
        userId: String = CoreMemoryEntry.DEFAULT_USER_ID,
        sessionId: String? = null,
        summaryTitle: String? = null,
        expiresAtEpochMs: Long? = null,
    ): CoreMemoryEntry

    fun queryMemories(
        tenantNamespace: String,
        layer: CoreMemoryLayer? = null,
        projectId: String? = null,
        includeSensitiveOwnerData: Boolean = false,
        appId: String? = null,
        userId: String? = null,
        sessionId: String? = null,
    ): List<CoreMemoryEntry>

    suspend fun searchMemories(query: CoreMemorySearchQuery): Result<CoreMemorySearchResult>
    suspend fun buildContextWindow(request: CoreContextWindowRequest): Result<CoreContextWindowResult>

    fun verifyMemory(memoryId: String, confidenceBoost: Double = 0.15): CoreMemoryEntry?
    fun correctMemory(memoryId: String, correctedSummary: String, correctionNote: String?, newConfidence: Double = 0.95): CoreMemoryEntry?
    fun disputeMemory(memoryId: String, reasonNote: String?): CoreMemoryEntry?
    fun deleteMemory(memoryId: String): Boolean

    fun deleteMemoryScoped(accessContext: CoreMemoryAccessContext, memoryId: String): Result<Boolean>

    fun consolidateVerifiedExperience(
        memoryId: String,
        preferenceKey: String,
        minVerifiedExperiencesForPromotion: Int = 2,
    ): CoreMemoryEntry?

    suspend fun exportBundleJson(accessContext: CoreMemoryAccessContext): Result<String>
    suspend fun importBundleJson(
        accessContext: CoreMemoryAccessContext,
        bundleJson: String,
        mergeStrategy: CoreMemoryImportMergeStrategy = CoreMemoryImportMergeStrategy.OVERWRITE_OLDER,
    ): Result<Int>
}

object CoreMemoryIsolationPolicy {
    fun verifyAccess(
        accessContext: CoreMemoryAccessContext,
        targetTenantNamespace: String,
        targetAppId: String,
        targetUserId: String,
        classification: CoreDataClassification,
        operation: CoreMemoryAccessOperation,
    ): Result<Unit> {
        val actor = accessContext.actor
        if (!actor.isFounderOwner && actor.tenantNamespace != targetTenantNamespace) {
            return Result.failure(
                SecurityException("Cross-tenant memory $operation denied for actor '${actor.tenantNamespace}' -> '$targetTenantNamespace'.")
            )
        }
        if (accessContext.appId != targetAppId && !actor.isFounderOwner) {
            return Result.failure(
                SecurityException("Cross-application memory $operation denied for app '${accessContext.appId}' -> '$targetAppId'.")
            )
        }
        if (accessContext.userId != targetUserId && !actor.isFounderOwner) {
            return Result.failure(
                SecurityException("Cross-user memory $operation denied for user '${accessContext.userId}' -> '$targetUserId'.")
            )
        }
        if (classification.isSensitiveOwnerData && (!actor.isFounderOwner || !accessContext.allowSensitiveOwnerData)) {
            if (operation != CoreMemoryAccessOperation.WRITE) {
                return Result.failure(
                    SecurityException("Sensitive owner memory $operation denied without Founder sensitive authorization.")
                )
            }
        }
        return Result.success(Unit)
    }

    fun cosineSimilarity(a: List<Double>, b: List<Double>): Double? {
        if (a.isEmpty() || a.size != b.size) return null
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-12) 0.0 else (dot / denom).coerceIn(-1.0, 1.0)
    }

    fun lexicalScore(queryText: String, content: String, title: String?, prefKey: String?): Double {
        val tokens = queryText.lowercase().split(Regex("[\\s,.;:!?()\\[\\]]+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return 0.25
        val haystack = "${title.orEmpty()} $content ${prefKey.orEmpty()}".lowercase()
        val matched = tokens.count { it in haystack }
        return (matched.toDouble() / tokens.size.toDouble()).coerceIn(0.0, 1.0)
    }
}

class InMemoryCoreMemoryStore(
    private val embeddingProvider: CoreMemoryEmbeddingProvider = UnconfiguredMemoryEmbeddingProvider,
) : CoreMemoryStore {
    private val entriesFlow = MutableStateFlow<List<CoreMemoryEntry>>(emptyList())
    private val vectorsById = mutableMapOf<String, List<Double>>()
    private val summaries = mutableListOf<CoreMemorySummary>()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val bundleAdapter = moshi.adapter(CoreMemoryExportBundle::class.java)

    override fun observeMemories(): StateFlow<List<CoreMemoryEntry>> = entriesFlow.asStateFlow()

    @Synchronized
    override fun recordMemory(
        tenantNamespace: String,
        layer: CoreMemoryLayer,
        contentSummary: String,
        sourcePersona: CorePersonaRole,
        sourceKind: CoreMemorySourceKind,
        sourceReferenceId: String,
        dataClassification: CoreDataClassification,
        initialConfidence: Double,
        projectId: String?,
        preferenceKey: String?,
        ownerDirect: Boolean,
        appId: String,
        userId: String,
        sessionId: String?,
        summaryTitle: String?,
        expiresAtEpochMs: Long?,
    ): CoreMemoryEntry {
        val now = System.currentTimeMillis()
        val cleanSummary = contentSummary.trim()
        val entry = CoreMemoryEntry(
            id = "cmem-${UUID.randomUUID().toString().take(8)}",
            tenantNamespace = tenantNamespace,
            layer = layer,
            contentSummary = cleanSummary,
            dataClassification = dataClassification,
            provenance = CoreMemoryProvenance(
                sourcePersona = sourcePersona,
                sourceKind = sourceKind,
                sourceReferenceId = sourceReferenceId,
                lastReviewedByOwner = ownerDirect,
                recordedAtEpochMs = now,
            ),
            confidence = initialConfidence.coerceIn(0.0, 1.0),
            reviewStatus = if (ownerDirect) CoreMemoryReviewStatus.OWNER_VERIFIED else CoreMemoryReviewStatus.UNREVIEWED,
            projectId = projectId,
            preferenceKey = preferenceKey,
            verifiedExperienceCount = if (ownerDirect || sourceKind == CoreMemorySourceKind.VERIFIED_EXPERIENCE) 1 else 0,
            updatedAtEpochMs = now,
            appId = appId,
            userId = userId,
            sessionId = sessionId,
            summaryTitle = summaryTitle?.trim()?.takeIf { it.isNotEmpty() },
            tokenCountEstimate = CoreMemoryEntry.estimateTokenCount(cleanSummary),
            importanceScore = CoreMemoryEntry.initialImportanceFor(layer, initialConfidence),
            expiresAtEpochMs = expiresAtEpochMs,
        )
        entriesFlow.value = listOf(entry) + entriesFlow.value
        return entry
    }

    @Synchronized
    override fun queryMemories(
        tenantNamespace: String,
        layer: CoreMemoryLayer?,
        projectId: String?,
        includeSensitiveOwnerData: Boolean,
        appId: String?,
        userId: String?,
        sessionId: String?,
    ): List<CoreMemoryEntry> {
        val now = System.currentTimeMillis()
        return entriesFlow.value.filter { item ->
            item.tenantNamespace == tenantNamespace &&
                (appId == null || item.appId == appId) &&
                (userId == null || item.userId == userId) &&
                (sessionId == null || item.sessionId == sessionId) &&
                (layer == null || item.layer == layer) &&
                (projectId == null || item.projectId == projectId) &&
                (includeSensitiveOwnerData || !item.dataClassification.isSensitiveOwnerData) &&
                (item.expiresAtEpochMs == null || item.expiresAtEpochMs > now) &&
                item.reviewStatus != CoreMemoryReviewStatus.OWNER_DISPUTED
        }
    }

    override suspend fun searchMemories(query: CoreMemorySearchQuery): Result<CoreMemorySearchResult> {
        val ctx = query.accessContext
        CoreMemoryIsolationPolicy.verifyAccess(
            accessContext = ctx,
            targetTenantNamespace = query.targetTenantNamespace,
            targetAppId = query.targetAppId,
            targetUserId = query.targetUserId,
            classification = CoreDataClassification.PROJECT_CODE,
            operation = CoreMemoryAccessOperation.READ,
        ).onFailure { return Result.failure(it) }

        val sensitiveAllowed = ctx.actor.isFounderOwner && ctx.allowSensitiveOwnerData
        val candidates = synchronized(this) {
            entriesFlow.value.filter { item ->
                item.tenantNamespace == query.targetTenantNamespace &&
                    item.appId == query.targetAppId &&
                    item.userId == query.targetUserId &&
                    (query.layer == null || item.layer == query.layer) &&
                    (query.projectId == null || item.projectId == query.projectId) &&
                    (query.sessionId == null || item.sessionId == query.sessionId) &&
                    (sensitiveAllowed || !item.dataClassification.isSensitiveOwnerData) &&
                    (item.expiresAtEpochMs == null || item.expiresAtEpochMs > query.nowEpochMs) &&
                    item.reviewStatus != CoreMemoryReviewStatus.OWNER_DISPUTED
            }
        }

        val queryEmbed = if (query.queryText.isNotBlank() && embeddingProvider.isConfigured) {
            embeddingProvider.embed(query.queryText)
        } else {
            CoreMemoryEmbeddingResult.PendingIntegration("Embedding provider unconfigured or blank query.")
        }
        val queryVec = (queryEmbed as? CoreMemoryEmbeddingResult.Success)?.vector

        val hits = mutableListOf<CoreMemorySearchHit>()
        for (item in candidates) {
            val lexical = CoreMemoryIsolationPolicy.lexicalScore(
                queryText = query.queryText,
                content = item.contentSummary,
                title = item.summaryTitle,
                prefKey = item.preferenceKey,
            )
            var sim: Double? = null
            if (queryVec != null) {
                val itemVec = synchronized(this) { vectorsById[item.id] } ?: run {
                    val res = embeddingProvider.embed(item.contentSummary)
                    if (res is CoreMemoryEmbeddingResult.Success) {
                        synchronized(this) { vectorsById[item.id] = res.vector }
                        res.vector
                    } else null
                }
                if (itemVec != null) {
                    sim = CoreMemoryIsolationPolicy.cosineSimilarity(queryVec, itemVec)
                }
            }
            val verifiedBoost = if (item.reviewStatus == CoreMemoryReviewStatus.OWNER_VERIFIED ||
                item.reviewStatus == CoreMemoryReviewStatus.OWNER_CORRECTED
            ) 0.12 else 0.0
            val score = if (sim != null) {
                (0.55 * sim + 0.25 * lexical + 0.20 * item.confidence + verifiedBoost).coerceIn(0.0, 1.5)
            } else {
                (0.60 * lexical + 0.25 * item.confidence + 0.15 * item.importanceScore + verifiedBoost).coerceIn(0.0, 1.5)
            }
            if (query.queryText.isBlank() || lexical > 0.0 || (sim ?: 0.0) > 0.20) {
                hits += CoreMemorySearchHit(item, score, sim, lexical)
            }
        }

        val sorted = hits.sortedByDescending { it.relevanceScore }.take(query.maxResults.coerceAtLeast(1))
        val mode = if (queryVec != null && sorted.any { it.semanticSimilarityScore != null }) {
            CoreMemoryRetrievalMode.VECTOR_AND_LEXICAL_SEMANTIC
        } else {
            CoreMemoryRetrievalMode.LEXICAL_RANKED_EMBEDDING_PENDING
        }
        return Result.success(
            CoreMemorySearchResult(
                hits = sorted,
                retrievalMode = mode,
                embeddingProviderId = embeddingProvider.providerId,
                note = if (mode == CoreMemoryRetrievalMode.VECTOR_AND_LEXICAL_SEMANTIC) {
                    "Ranked using vector cosine similarity + lexical & confidence weights."
                } else {
                    "Embedding provider pending; ranked using lexical relevance, confidence, importance, and verification status."
                },
            )
        )
    }

    override suspend fun buildContextWindow(request: CoreContextWindowRequest): Result<CoreContextWindowResult> {
        val searchRes = searchMemories(
            CoreMemorySearchQuery(
                accessContext = request.accessContext,
                queryText = request.queryText,
                projectId = request.projectId,
                sessionId = request.sessionId,
                maxResults = 100,
            )
        ).getOrElse { return Result.failure(it) }

        val budget = request.maxTokenBudget.coerceAtLeast(32)
        val selected = mutableListOf<CoreMemoryEntry>()
        val overflowShortTerm = mutableListOf<CoreMemoryEntry>()
        var used = 0

        for (hit in searchRes.hits) {
            val est = hit.entry.tokenCountEstimate.coerceAtLeast(1)
            if (used + est <= budget) {
                selected += hit.entry
                used += est
            } else if (hit.entry.layer == CoreMemoryLayer.SHORT_TERM_WORKING) {
                overflowShortTerm += hit.entry
            }
        }

        var compacted: CoreMemorySummary? = null
        if (request.compactOverflowShortTerm && overflowShortTerm.isNotEmpty()) {
            val summaryText = overflowShortTerm.joinToString(" | ") { it.contentSummary.take(80) }
            val created = CoreMemorySummary(
                id = "msum-${UUID.randomUUID().toString().take(8)}",
                tenantNamespace = request.accessContext.actor.tenantNamespace,
                appId = request.accessContext.appId,
                userId = request.accessContext.userId,
                projectId = request.projectId,
                sessionId = request.sessionId,
                summaryText = summaryText,
                sourceMemoryIds = overflowShortTerm.map { it.id },
                tokenEstimate = CoreMemoryEntry.estimateTokenCount(summaryText),
                createdAtEpochMs = System.currentTimeMillis(),
            )
            synchronized(this) { summaries.add(0, created) }
            compacted = created
        }

        val matchingSummaries = synchronized(this) {
            summaries.filter {
                it.tenantNamespace == request.accessContext.actor.tenantNamespace &&
                    it.appId == request.accessContext.appId &&
                    it.userId == request.accessContext.userId
            }
        }

        return Result.success(
            CoreContextWindowResult(
                selectedEntries = selected,
                summariesIncluded = matchingSummaries,
                usedTokenBudget = used,
                maxTokenBudget = budget,
                compactedNewSummary = compacted,
            )
        )
    }

    @Synchronized
    override fun verifyMemory(memoryId: String, confidenceBoost: Double): CoreMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val updated = current.copy(
            confidence = (current.confidence + confidenceBoost.coerceAtLeast(0.0)).coerceIn(0.0, 1.0),
            reviewStatus = CoreMemoryReviewStatus.OWNER_VERIFIED,
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            verifiedExperienceCount = current.verifiedExperienceCount + 1,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        replace(updated)
        return updated
    }

    @Synchronized
    override fun correctMemory(
        memoryId: String,
        correctedSummary: String,
        correctionNote: String?,
        newConfidence: Double,
    ): CoreMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val clean = correctedSummary.trim()
        val updated = current.copy(
            contentSummary = clean,
            tokenCountEstimate = CoreMemoryEntry.estimateTokenCount(clean),
            ownerCorrectionNote = correctionNote?.trim(),
            confidence = newConfidence.coerceIn(0.0, 1.0),
            reviewStatus = CoreMemoryReviewStatus.OWNER_CORRECTED,
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        replace(updated)
        return updated
    }

    @Synchronized
    override fun disputeMemory(memoryId: String, reasonNote: String?): CoreMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val updated = current.copy(
            confidence = 0.0,
            reviewStatus = CoreMemoryReviewStatus.OWNER_DISPUTED,
            ownerCorrectionNote = reasonNote?.trim(),
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        replace(updated)
        return updated
    }

    @Synchronized
    override fun deleteMemory(memoryId: String): Boolean {
        val before = entriesFlow.value.size
        val next = entriesFlow.value.filterNot { it.id == memoryId }
        if (next.size == before) return false
        vectorsById.remove(memoryId)
        entriesFlow.value = next
        return true
    }

    @Synchronized
    override fun deleteMemoryScoped(accessContext: CoreMemoryAccessContext, memoryId: String): Result<Boolean> {
        val target = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return Result.success(false)
        CoreMemoryIsolationPolicy.verifyAccess(
            accessContext = accessContext,
            targetTenantNamespace = target.tenantNamespace,
            targetAppId = target.appId,
            targetUserId = target.userId,
            classification = target.dataClassification,
            operation = CoreMemoryAccessOperation.DELETE,
        ).onFailure { return Result.failure(it) }
        return Result.success(deleteMemory(memoryId))
    }

    @Synchronized
    override fun consolidateVerifiedExperience(
        memoryId: String,
        preferenceKey: String,
        minVerifiedExperiencesForPromotion: Int,
    ): CoreMemoryEntry? {
        val source = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        if (source.reviewStatus == CoreMemoryReviewStatus.OWNER_DISPUTED) return null

        val now = System.currentTimeMillis()
        val incremented = source.copy(
            verifiedExperienceCount = source.verifiedExperienceCount + 1,
            confidence = (source.confidence + 0.10).coerceIn(0.0, 1.0),
            updatedAtEpochMs = now,
        )
        replace(incremented)

        if (incremented.layer == CoreMemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE ||
            incremented.verifiedExperienceCount < minVerifiedExperiencesForPromotion
        ) {
            return incremented
        }

        val existingLongTerm = entriesFlow.value.firstOrNull {
            it.tenantNamespace == incremented.tenantNamespace &&
                it.appId == incremented.appId &&
                it.userId == incremented.userId &&
                it.layer == CoreMemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE &&
                it.preferenceKey == preferenceKey
        }
        if (existingLongTerm != null) {
            if (existingLongTerm.reviewStatus == CoreMemoryReviewStatus.OWNER_CORRECTED ||
                existingLongTerm.reviewStatus == CoreMemoryReviewStatus.OWNER_DISPUTED
            ) {
                return existingLongTerm
            }
            val reinforced = existingLongTerm.copy(
                confidence = (existingLongTerm.confidence + 0.08).coerceIn(0.0, 1.0),
                verifiedExperienceCount = existingLongTerm.verifiedExperienceCount + 1,
                updatedAtEpochMs = now,
            )
            replace(reinforced)
            return reinforced
        }

        return recordMemory(
            tenantNamespace = incremented.tenantNamespace,
            layer = CoreMemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE,
            contentSummary = incremented.contentSummary,
            sourcePersona = incremented.provenance.sourcePersona,
            sourceKind = CoreMemorySourceKind.GRADUAL_CONSOLIDATION,
            sourceReferenceId = incremented.id,
            dataClassification = incremented.dataClassification,
            initialConfidence = incremented.confidence,
            projectId = incremented.projectId,
            preferenceKey = preferenceKey,
            ownerDirect = incremented.provenance.lastReviewedByOwner,
            appId = incremented.appId,
            userId = incremented.userId,
        )
    }

    override suspend fun exportBundleJson(accessContext: CoreMemoryAccessContext): Result<String> {
        val sensitiveAllowed = accessContext.actor.isFounderOwner && accessContext.allowSensitiveOwnerData
        val records = synchronized(this) {
            entriesFlow.value.filter { item ->
                item.tenantNamespace == accessContext.actor.tenantNamespace &&
                    item.appId == accessContext.appId &&
                    item.userId == accessContext.userId &&
                    (sensitiveAllowed || !item.dataClassification.isSensitiveOwnerData)
            }
        }.map { it.toSerializable() }

        val bundle = CoreMemoryExportBundle(
            tenantNamespace = accessContext.actor.tenantNamespace,
            appId = accessContext.appId,
            userId = accessContext.userId,
            exportedAtEpochMs = System.currentTimeMillis(),
            entries = records,
        )
        return Result.success(bundleAdapter.toJson(bundle))
    }

    override suspend fun importBundleJson(
        accessContext: CoreMemoryAccessContext,
        bundleJson: String,
        mergeStrategy: CoreMemoryImportMergeStrategy,
    ): Result<Int> {
        val bundle = runCatching { bundleAdapter.fromJson(bundleJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("Invalid memory export bundle JSON."))
        } ?: return Result.failure(IllegalArgumentException("Empty memory export bundle."))

        CoreMemoryIsolationPolicy.verifyAccess(
            accessContext = accessContext,
            targetTenantNamespace = bundle.tenantNamespace,
            targetAppId = bundle.appId,
            targetUserId = bundle.userId,
            classification = CoreDataClassification.PROJECT_CODE,
            operation = CoreMemoryAccessOperation.IMPORT,
        ).onFailure { return Result.failure(it) }

        var importedCount = 0
        synchronized(this) {
            val map = entriesFlow.value.associateBy { it.id }.toMutableMap()
            for (rec in bundle.entries) {
                val entry = rec.toCoreEntry(
                    forcedTenant = accessContext.actor.tenantNamespace,
                    forcedAppId = accessContext.appId,
                    forcedUserId = accessContext.userId,
                )
                CoreMemoryIsolationPolicy.verifyAccess(
                    accessContext = accessContext,
                    targetTenantNamespace = rec.tenantNamespace,
                    targetAppId = rec.appId,
                    targetUserId = rec.userId,
                    classification = entry.dataClassification,
                    operation = CoreMemoryAccessOperation.IMPORT,
                ).onFailure { return Result.failure(it) }

                val existing = map[entry.id]
                if (existing == null ||
                    (mergeStrategy == CoreMemoryImportMergeStrategy.OVERWRITE_OLDER && entry.updatedAtEpochMs > existing.updatedAtEpochMs)
                ) {
                    map[entry.id] = entry
                    importedCount++
                }
            }
            entriesFlow.value = map.values.sortedByDescending { it.updatedAtEpochMs }
        }
        return Result.success(importedCount)
    }

    private fun replace(updated: CoreMemoryEntry) {
        entriesFlow.value = entriesFlow.value.map { if (it.id == updated.id) updated else it }
    }
}

fun CoreMemoryEntry.toSerializable() = CoreSerializableMemoryRecord(
    id = id,
    tenantNamespace = tenantNamespace,
    appId = appId,
    userId = userId,
    sessionId = sessionId,
    layer = layer.name,
    memoryScope = memoryScope.name,
    contentSummary = contentSummary,
    summaryTitle = summaryTitle,
    dataClassification = dataClassification.name,
    sourcePersona = provenance.sourcePersona.name,
    sourceKind = provenance.sourceKind.name,
    sourceReferenceId = provenance.sourceReferenceId,
    lastReviewedByOwner = provenance.lastReviewedByOwner,
    recordedAtEpochMs = provenance.recordedAtEpochMs,
    confidence = confidence,
    reviewStatus = reviewStatus.name,
    ownerCorrectionNote = ownerCorrectionNote,
    projectId = projectId,
    preferenceKey = preferenceKey,
    verifiedExperienceCount = verifiedExperienceCount,
    tokenCountEstimate = tokenCountEstimate,
    importanceScore = importanceScore,
    expiresAtEpochMs = expiresAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun CoreSerializableMemoryRecord.toCoreEntry(
    forcedTenant: String = tenantNamespace,
    forcedAppId: String = appId,
    forcedUserId: String = userId,
) = CoreMemoryEntry(
    id = id,
    tenantNamespace = forcedTenant,
    appId = forcedAppId,
    userId = forcedUserId,
    sessionId = sessionId,
    layer = CoreMemoryLayer.valueOf(layer),
    memoryScope = runCatching { CoreMemoryScope.valueOf(memoryScope) }.getOrDefault(CoreMemoryScope.APPLICATION_PROJECT),
    contentSummary = contentSummary,
    summaryTitle = summaryTitle,
    dataClassification = CoreDataClassification.valueOf(dataClassification),
    provenance = CoreMemoryProvenance(
        sourcePersona = CorePersonaRole.valueOf(sourcePersona),
        sourceKind = CoreMemorySourceKind.valueOf(sourceKind),
        sourceReferenceId = sourceReferenceId,
        lastReviewedByOwner = lastReviewedByOwner,
        recordedAtEpochMs = recordedAtEpochMs,
    ),
    confidence = confidence,
    reviewStatus = CoreMemoryReviewStatus.valueOf(reviewStatus),
    ownerCorrectionNote = ownerCorrectionNote,
    projectId = projectId,
    preferenceKey = preferenceKey,
    verifiedExperienceCount = verifiedExperienceCount,
    tokenCountEstimate = tokenCountEstimate,
    importanceScore = importanceScore,
    expiresAtEpochMs = expiresAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)
