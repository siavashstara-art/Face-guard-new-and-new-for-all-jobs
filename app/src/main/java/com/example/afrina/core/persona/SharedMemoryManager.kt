package com.example.afrina.core.persona

import com.afrina.core.memory.CoreContextWindowRequest
import com.afrina.core.memory.CoreContextWindowResult
import com.afrina.core.memory.CoreMemoryAccessContext
import com.afrina.core.memory.CoreMemoryAccessOperation
import com.afrina.core.memory.CoreMemoryEmbeddingProvider
import com.afrina.core.memory.CoreMemoryEmbeddingResult
import com.afrina.core.memory.CoreMemoryEntry
import com.afrina.core.memory.CoreMemoryExportBundle
import com.afrina.core.memory.CoreMemoryImportMergeStrategy
import com.afrina.core.memory.CoreMemoryIsolationPolicy
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemoryProvenance
import com.afrina.core.memory.CoreMemoryRetrievalMode
import com.afrina.core.memory.CoreMemoryReviewStatus
import com.afrina.core.memory.CoreMemoryScope
import com.afrina.core.memory.CoreMemorySearchHit
import com.afrina.core.memory.CoreMemorySearchQuery
import com.afrina.core.memory.CoreMemorySearchResult
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.CoreMemorySummary
import com.afrina.core.memory.CoreSerializableMemoryRecord
import com.afrina.core.memory.UnconfiguredMemoryEmbeddingProvider
import com.afrina.core.memory.toCoreEntry
import com.afrina.core.memory.toSerializable
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.example.afrina.core.data.local.MemorySummaryDao
import com.example.afrina.core.data.local.MemorySummaryEntity
import com.example.afrina.core.data.local.SharedMemoryDao
import com.example.afrina.core.data.local.SharedMemoryEntity
import com.example.afrina.core.model.AfrinaPersona
import com.example.afrina.core.model.DataClassification
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Persistent, tenant/app/user-isolated shared three-layer memory store across all 4 AFRINA personas:
 * 1. SHORT_TERM_WORKING (conversation / session scoped, optional TTL)
 * 2. MEDIUM_TERM_EPISODIC_PROJECT (application / workspace scoped)
 * 3. LONG_TERM_SEMANTIC_PREFERENCE (user long-term memory + gradual consolidation)
 *
 * Backed by Room ([SharedMemoryDao] & [MemorySummaryDao]) when supplied, while keeping
 * synchronous callers backward compatible and never fabricating semantic embeddings when
 * [embeddingProvider] is unconfigured.
 */
class SharedMemoryManager(
    private val sharedMemoryDao: SharedMemoryDao? = null,
    private val memorySummaryDao: MemorySummaryDao? = null,
    private val embeddingProvider: CoreMemoryEmbeddingProvider = UnconfiguredMemoryEmbeddingProvider,
    private val defaultTenantKey: String = "tenant:master_owner",
    private val persistenceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val entriesFlow = MutableStateFlow<List<SharedMemoryEntry>>(emptyList())
    private val summariesList = mutableListOf<CoreMemorySummary>()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val bundleAdapter = moshi.adapter(CoreMemoryExportBundle::class.java)

    fun observeMemories(): StateFlow<List<SharedMemoryEntry>> = entriesFlow.asStateFlow()

    suspend fun hydrateFromPersistence(tenantKey: String? = null): Int {
        val dao = sharedMemoryDao ?: return 0
        val now = System.currentTimeMillis()
        dao.deleteExpired(now)
        val rows = if (tenantKey != null) dao.getForTenant(tenantKey) else dao.getAll()
        val domainEntries = rows.map { it.toDomainEntry() }
        synchronized(this) {
            val merged = (domainEntries + entriesFlow.value)
                .distinctBy { it.id }
                .filter { it.expiresAtEpochMs == null || it.expiresAtEpochMs > now }
                .sortedByDescending { it.updatedAtEpochMs }
            entriesFlow.value = merged
        }
        return domainEntries.size
    }

    @Synchronized
    fun recordMemory(
        layer: MemoryLayer,
        contentSummary: String,
        sourcePersona: AfrinaPersona,
        sourceKind: MemorySourceKind,
        sourceReferenceId: String,
        dataClassification: DataClassification,
        initialConfidence: Double = 0.60,
        projectId: String? = null,
        preferenceKey: String? = null,
        ownerDirect: Boolean = false,
        tenantKey: String = defaultTenantKey,
        appId: String = CoreMemoryEntry.DEFAULT_APP_ID,
        userId: String = CoreMemoryEntry.DEFAULT_USER_ID,
        sessionId: String? = null,
        summaryTitle: String? = null,
        ttlMillis: Long? = null,
    ): SharedMemoryEntry {
        val entry = buildMemoryEntry(
            layer = layer,
            contentSummary = contentSummary,
            sourcePersona = sourcePersona,
            sourceKind = sourceKind,
            sourceReferenceId = sourceReferenceId,
            dataClassification = dataClassification,
            initialConfidence = initialConfidence,
            projectId = projectId,
            preferenceKey = preferenceKey,
            ownerDirect = ownerDirect,
            tenantKey = tenantKey,
            appId = appId,
            userId = userId,
            sessionId = sessionId,
            summaryTitle = summaryTitle,
            ttlMillis = ttlMillis,
        )
        entriesFlow.value = listOf(entry) + entriesFlow.value
        persistAsync { sharedMemoryDao?.insert(entry.toRoomEntity()) }
        return entry
    }

    suspend fun recordMemoryPersistent(
        layer: MemoryLayer,
        contentSummary: String,
        sourcePersona: AfrinaPersona,
        sourceKind: MemorySourceKind,
        sourceReferenceId: String,
        dataClassification: DataClassification,
        initialConfidence: Double = 0.60,
        projectId: String? = null,
        preferenceKey: String? = null,
        ownerDirect: Boolean = false,
        tenantKey: String = defaultTenantKey,
        appId: String = CoreMemoryEntry.DEFAULT_APP_ID,
        userId: String = CoreMemoryEntry.DEFAULT_USER_ID,
        sessionId: String? = null,
        summaryTitle: String? = null,
        ttlMillis: Long? = null,
    ): SharedMemoryEntry {
        var entry = buildMemoryEntry(
            layer = layer,
            contentSummary = contentSummary,
            sourcePersona = sourcePersona,
            sourceKind = sourceKind,
            sourceReferenceId = sourceReferenceId,
            dataClassification = dataClassification,
            initialConfidence = initialConfidence,
            projectId = projectId,
            preferenceKey = preferenceKey,
            ownerDirect = ownerDirect,
            tenantKey = tenantKey,
            appId = appId,
            userId = userId,
            sessionId = sessionId,
            summaryTitle = summaryTitle,
            ttlMillis = ttlMillis,
        )
        if (embeddingProvider.isConfigured) {
            val embed = embeddingProvider.embed(entry.contentSummary)
            if (embed is CoreMemoryEmbeddingResult.Success) {
                entry = entry.copy(
                    embeddingVector = embed.vector,
                    embeddingModelId = embed.modelId,
                )
            }
        }
        synchronized(this) {
            entriesFlow.value = listOf(entry) + entriesFlow.value
        }
        sharedMemoryDao?.insert(entry.toRoomEntity())
        return entry
    }

    @Synchronized
    fun queryMemories(
        layer: MemoryLayer? = null,
        projectId: String? = null,
        includeSensitiveOwnerData: Boolean = false,
        tenantKey: String? = null,
        appId: String? = null,
        userId: String? = null,
        sessionId: String? = null,
    ): List<SharedMemoryEntry> {
        val now = System.currentTimeMillis()
        return entriesFlow.value.filter { item ->
            (tenantKey == null || item.tenantKey == tenantKey) &&
                (appId == null || item.appId == appId) &&
                (userId == null || item.userId == userId) &&
                (sessionId == null || item.sessionId == sessionId) &&
                (layer == null || item.layer == layer) &&
                (projectId == null || item.projectId == projectId) &&
                (includeSensitiveOwnerData || !item.dataClassification.isSensitiveOwnerData) &&
                (item.expiresAtEpochMs == null || item.expiresAtEpochMs > now) &&
                item.reviewStatus != MemoryReviewStatus.OWNER_DISPUTED
        }
    }

    suspend fun pruneExpiredMemories(nowEpochMs: Long = System.currentTimeMillis()): Int {
        val removedInMemory = synchronized(this) {
            val before = entriesFlow.value.size
            entriesFlow.value = entriesFlow.value.filter { it.expiresAtEpochMs == null || it.expiresAtEpochMs > nowEpochMs }
            before - entriesFlow.value.size
        }
        val removedInDb = sharedMemoryDao?.deleteExpired(nowEpochMs) ?: 0
        return maxOf(removedInMemory, removedInDb)
    }

    suspend fun searchMemories(query: CoreMemorySearchQuery): Result<CoreMemorySearchResult> {
        val ctx = query.accessContext
        CoreMemoryIsolationPolicy.verifyAccess(
            accessContext = ctx,
            targetTenantNamespace = query.targetTenantNamespace,
            targetAppId = query.targetAppId,
            targetUserId = query.targetUserId,
            classification = CoreDataClassification.PROJECT_CODE,
            operation = CoreMemoryAccessOperation.READ,
        ).onFailure { return Result.failure(it) }

        val targetLayer = query.layer
        val sensitiveAllowed = ctx.actor.isFounderOwner && ctx.allowSensitiveOwnerData
        val candidates = synchronized(this) {
            entriesFlow.value.filter { item ->
                item.tenantKey == query.targetTenantNamespace &&
                    item.appId == query.targetAppId &&
                    item.userId == query.targetUserId &&
                    (targetLayer == null || item.layer.name == targetLayer.name) &&
                    (query.projectId == null || item.projectId == query.projectId) &&
                    (query.sessionId == null || item.sessionId == query.sessionId) &&
                    (sensitiveAllowed || !item.dataClassification.isSensitiveOwnerData) &&
                    (item.expiresAtEpochMs == null || item.expiresAtEpochMs > query.nowEpochMs) &&
                    item.reviewStatus != MemoryReviewStatus.OWNER_DISPUTED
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
                val itemVec = item.embeddingVector ?: run {
                    val res = embeddingProvider.embed(item.contentSummary)
                    if (res is CoreMemoryEmbeddingResult.Success) {
                        val updatedItem = item.copy(embeddingVector = res.vector, embeddingModelId = res.modelId)
                        synchronized(this) { replaceEntry(updatedItem) }
                        sharedMemoryDao?.insert(updatedItem.toRoomEntity())
                        res.vector
                    } else null
                }
                if (itemVec != null) {
                    sim = CoreMemoryIsolationPolicy.cosineSimilarity(queryVec, itemVec)
                }
            }
            val verifiedBoost = if (item.reviewStatus == MemoryReviewStatus.OWNER_VERIFIED ||
                item.reviewStatus == MemoryReviewStatus.OWNER_CORRECTED
            ) 0.12 else 0.0
            val score = if (sim != null) {
                (0.55 * sim + 0.25 * lexical + 0.20 * item.confidence + verifiedBoost).coerceIn(0.0, 1.5)
            } else {
                (0.60 * lexical + 0.25 * item.confidence + 0.15 * item.importanceScore + verifiedBoost).coerceIn(0.0, 1.5)
            }
            if (query.queryText.isBlank() || lexical > 0.0 || (sim ?: 0.0) > 0.20) {
                hits += CoreMemorySearchHit(
                    entry = item.toCoreEntry(),
                    relevanceScore = score,
                    semanticSimilarityScore = sim,
                    lexicalMatchScore = lexical,
                )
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

    suspend fun buildContextWindow(request: CoreContextWindowRequest): Result<CoreContextWindowResult> {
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
            synchronized(this) { summariesList.add(0, created) }
            memorySummaryDao?.insert(created.toEntity())
            compacted = created
        }

        val dbSummaries = memorySummaryDao?.getScoped(
            tenantKey = request.accessContext.actor.tenantNamespace,
            appId = request.accessContext.appId,
            userId = request.accessContext.userId,
        )?.map { it.toDomain() }.orEmpty()

        val allSummaries = synchronized(this) {
            (dbSummaries + summariesList.filter {
                it.tenantNamespace == request.accessContext.actor.tenantNamespace &&
                    it.appId == request.accessContext.appId &&
                    it.userId == request.accessContext.userId
            }).distinctBy { it.id }
        }

        return Result.success(
            CoreContextWindowResult(
                selectedEntries = selected,
                summariesIncluded = allSummaries,
                usedTokenBudget = used,
                maxTokenBudget = budget,
                compactedNewSummary = compacted,
            )
        )
    }

    @Synchronized
    fun verifyMemoryByOwner(memoryId: String, confidenceBoost: Double = 0.15): SharedMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val now = System.currentTimeMillis()
        val updated = current.copy(
            confidence = (current.confidence + confidenceBoost.coerceAtLeast(0.0)).coerceIn(0.0, 1.0),
            reviewStatus = MemoryReviewStatus.OWNER_VERIFIED,
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            verifiedExperienceCount = current.verifiedExperienceCount + 1,
            updatedAtEpochMs = now,
        )
        replaceEntry(updated)
        persistAsync { sharedMemoryDao?.insert(updated.toRoomEntity()) }
        return updated
    }

    @Synchronized
    fun correctMemoryByOwner(
        memoryId: String,
        correctedSummary: String,
        correctionNote: String?,
        newConfidence: Double = 0.95,
    ): SharedMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val now = System.currentTimeMillis()
        val clean = correctedSummary.trim()
        val updated = current.copy(
            contentSummary = clean,
            tokenCountEstimate = CoreMemoryEntry.estimateTokenCount(clean),
            ownerCorrectionNote = correctionNote?.trim(),
            confidence = newConfidence.coerceIn(0.0, 1.0),
            reviewStatus = MemoryReviewStatus.OWNER_CORRECTED,
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            updatedAtEpochMs = now,
        )
        replaceEntry(updated)
        persistAsync { sharedMemoryDao?.insert(updated.toRoomEntity()) }
        return updated
    }

    @Synchronized
    fun disputeMemoryByOwner(memoryId: String, reasonNote: String?): SharedMemoryEntry? {
        val current = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        val now = System.currentTimeMillis()
        val updated = current.copy(
            confidence = 0.0,
            reviewStatus = MemoryReviewStatus.OWNER_DISPUTED,
            ownerCorrectionNote = reasonNote?.trim(),
            provenance = current.provenance.copy(lastReviewedByOwner = true),
            updatedAtEpochMs = now,
        )
        replaceEntry(updated)
        persistAsync { sharedMemoryDao?.insert(updated.toRoomEntity()) }
        return updated
    }

    @Synchronized
    fun deleteMemoryByOwner(memoryId: String): Boolean {
        val before = entriesFlow.value.size
        val filtered = entriesFlow.value.filterNot { it.id == memoryId }
        if (filtered.size == before) return false
        entriesFlow.value = filtered
        persistAsync { sharedMemoryDao?.deleteById(memoryId) }
        return true
    }

    @Synchronized
    fun deleteMemoryScoped(accessContext: CoreMemoryAccessContext, memoryId: String): Result<Boolean> {
        val target = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return Result.success(false)
        CoreMemoryIsolationPolicy.verifyAccess(
            accessContext = accessContext,
            targetTenantNamespace = target.tenantKey,
            targetAppId = target.appId,
            targetUserId = target.userId,
            classification = target.dataClassification.toCore(),
            operation = CoreMemoryAccessOperation.DELETE,
        ).onFailure { return Result.failure(it) }

        val deleted = deleteMemoryByOwner(memoryId)
        persistAsync {
            sharedMemoryDao?.deleteScoped(memoryId, target.tenantKey, target.appId, target.userId)
        }
        return Result.success(deleted)
    }

    @Synchronized
    fun recordVerifiedExperienceAndConsolidate(
        memoryId: String,
        preferenceKey: String,
        minVerifiedExperiencesForPromotion: Int = 2,
    ): SharedMemoryEntry? {
        val source = entriesFlow.value.firstOrNull { it.id == memoryId } ?: return null
        if (source.reviewStatus == MemoryReviewStatus.OWNER_DISPUTED) return null

        val now = System.currentTimeMillis()
        val incremented = source.copy(
            verifiedExperienceCount = source.verifiedExperienceCount + 1,
            confidence = (source.confidence + 0.10).coerceIn(0.0, 1.0),
            updatedAtEpochMs = now,
        )
        replaceEntry(incremented)
        persistAsync { sharedMemoryDao?.insert(incremented.toRoomEntity()) }

        if (incremented.layer == MemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE ||
            incremented.verifiedExperienceCount < minVerifiedExperiencesForPromotion
        ) {
            return incremented
        }

        val existingLongTerm = entriesFlow.value.firstOrNull {
            it.tenantKey == incremented.tenantKey &&
                it.appId == incremented.appId &&
                it.userId == incremented.userId &&
                it.layer == MemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE &&
                it.preferenceKey == preferenceKey
        }
        if (existingLongTerm != null) {
            if (existingLongTerm.reviewStatus == MemoryReviewStatus.OWNER_CORRECTED ||
                existingLongTerm.reviewStatus == MemoryReviewStatus.OWNER_DISPUTED
            ) {
                return existingLongTerm
            }
            val reinforced = existingLongTerm.copy(
                confidence = (existingLongTerm.confidence + 0.08).coerceIn(0.0, 1.0),
                verifiedExperienceCount = existingLongTerm.verifiedExperienceCount + 1,
                updatedAtEpochMs = now,
            )
            replaceEntry(reinforced)
            persistAsync { sharedMemoryDao?.insert(reinforced.toRoomEntity()) }
            return reinforced
        }

        return recordMemory(
            layer = MemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE,
            contentSummary = incremented.contentSummary,
            sourcePersona = incremented.provenance.sourcePersona,
            sourceKind = MemorySourceKind.GRADUAL_CONSOLIDATION,
            sourceReferenceId = incremented.id,
            dataClassification = incremented.dataClassification,
            initialConfidence = incremented.confidence,
            projectId = incremented.projectId,
            preferenceKey = preferenceKey,
            ownerDirect = incremented.provenance.lastReviewedByOwner,
            tenantKey = incremented.tenantKey,
            appId = incremented.appId,
            userId = incremented.userId,
        )
    }

    suspend fun exportBundleJson(accessContext: CoreMemoryAccessContext): Result<String> {
        val sensitiveAllowed = accessContext.actor.isFounderOwner && accessContext.allowSensitiveOwnerData
        val records = synchronized(this) {
            entriesFlow.value.filter { item ->
                item.tenantKey == accessContext.actor.tenantNamespace &&
                    item.appId == accessContext.appId &&
                    item.userId == accessContext.userId &&
                    (sensitiveAllowed || !item.dataClassification.isSensitiveOwnerData)
            }
        }.map { it.toCoreEntry().toSerializable() }

        val bundle = CoreMemoryExportBundle(
            tenantNamespace = accessContext.actor.tenantNamespace,
            appId = accessContext.appId,
            userId = accessContext.userId,
            exportedAtEpochMs = System.currentTimeMillis(),
            entries = records,
        )
        return Result.success(bundleAdapter.toJson(bundle))
    }

    suspend fun importBundleJson(
        accessContext: CoreMemoryAccessContext,
        bundleJson: String,
        mergeStrategy: CoreMemoryImportMergeStrategy = CoreMemoryImportMergeStrategy.OVERWRITE_OLDER,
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

        val toPersist = mutableListOf<SharedMemoryEntity>()
        synchronized(this) {
            val map = entriesFlow.value.associateBy { it.id }.toMutableMap()
            for (rec in bundle.entries) {
                val core = rec.toCoreEntry(
                    forcedTenant = accessContext.actor.tenantNamespace,
                    forcedAppId = accessContext.appId,
                    forcedUserId = accessContext.userId,
                )
                CoreMemoryIsolationPolicy.verifyAccess(
                    accessContext = accessContext,
                    targetTenantNamespace = rec.tenantNamespace,
                    targetAppId = rec.appId,
                    targetUserId = rec.userId,
                    classification = core.dataClassification,
                    operation = CoreMemoryAccessOperation.IMPORT,
                ).onFailure { return Result.failure(it) }

                val existing = map[core.id]
                if (existing == null ||
                    (mergeStrategy == CoreMemoryImportMergeStrategy.OVERWRITE_OLDER && core.updatedAtEpochMs > existing.updatedAtEpochMs)
                ) {
                    val domain = core.toAppEntry()
                    map[core.id] = domain
                    toPersist += domain.toRoomEntity()
                }
            }
            entriesFlow.value = map.values.sortedByDescending { it.updatedAtEpochMs }
        }
        if (toPersist.isNotEmpty()) {
            sharedMemoryDao?.insertAll(toPersist)
        }
        return Result.success(toPersist.size)
    }

    @Synchronized
    fun restoreEntry(entry: SharedMemoryEntry) {
        if (entriesFlow.value.none { it.id == entry.id }) {
            entriesFlow.value = listOf(entry) + entriesFlow.value
        }
    }

    private fun buildMemoryEntry(
        layer: MemoryLayer,
        contentSummary: String,
        sourcePersona: AfrinaPersona,
        sourceKind: MemorySourceKind,
        sourceReferenceId: String,
        dataClassification: DataClassification,
        initialConfidence: Double,
        projectId: String?,
        preferenceKey: String?,
        ownerDirect: Boolean,
        tenantKey: String,
        appId: String,
        userId: String,
        sessionId: String?,
        summaryTitle: String?,
        ttlMillis: Long?,
    ): SharedMemoryEntry {
        val now = System.currentTimeMillis()
        val clean = contentSummary.trim()
        val conf = initialConfidence.coerceIn(0.0, 1.0)
        val coreLayer = CoreMemoryLayer.valueOf(layer.name)
        return SharedMemoryEntry(
            id = "mem-${UUID.randomUUID().toString().take(8)}",
            layer = layer,
            contentSummary = clean,
            dataClassification = dataClassification,
            provenance = MemoryProvenance(
                sourcePersona = sourcePersona,
                sourceKind = sourceKind,
                sourceReferenceId = sourceReferenceId,
                lastReviewedByOwner = ownerDirect,
                recordedAtEpochMs = now,
            ),
            confidence = conf,
            reviewStatus = if (ownerDirect) MemoryReviewStatus.OWNER_VERIFIED else MemoryReviewStatus.UNREVIEWED,
            projectId = projectId,
            preferenceKey = preferenceKey,
            verifiedExperienceCount = if (ownerDirect || sourceKind == MemorySourceKind.VERIFIED_EXPERIENCE) 1 else 0,
            updatedAtEpochMs = now,
            tenantKey = tenantKey,
            appId = appId,
            userId = userId,
            sessionId = sessionId,
            memoryScope = when (layer) {
                MemoryLayer.SHORT_TERM_WORKING -> CoreMemoryScope.SESSION_SHORT_TERM
                MemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT -> CoreMemoryScope.APPLICATION_PROJECT
                MemoryLayer.LONG_TERM_SEMANTIC_PREFERENCE -> CoreMemoryScope.USER_LONG_TERM
            },
            summaryTitle = summaryTitle?.trim()?.takeIf { it.isNotEmpty() },
            tokenCountEstimate = CoreMemoryEntry.estimateTokenCount(clean),
            importanceScore = CoreMemoryEntry.initialImportanceFor(coreLayer, conf),
            expiresAtEpochMs = ttlMillis?.takeIf { it > 0L }?.let { now + it },
        )
    }

    private fun replaceEntry(updated: SharedMemoryEntry) {
        entriesFlow.value = entriesFlow.value.map { if (it.id == updated.id) updated else it }
    }

    private fun persistAsync(block: suspend () -> Unit) {
        if (sharedMemoryDao == null && memorySummaryDao == null) return
        persistenceScope.launch {
            runCatching { block() }
        }
    }

    private fun SharedMemoryEntry.toCoreEntry(): CoreMemoryEntry = CoreMemoryEntry(
        id = id,
        tenantNamespace = tenantKey,
        layer = CoreMemoryLayer.valueOf(layer.name),
        contentSummary = contentSummary,
        dataClassification = dataClassification.toCore(),
        provenance = CoreMemoryProvenance(
            sourcePersona = CorePersonaRole.valueOf(provenance.sourcePersona.name),
            sourceKind = CoreMemorySourceKind.valueOf(provenance.sourceKind.name),
            sourceReferenceId = provenance.sourceReferenceId,
            lastReviewedByOwner = provenance.lastReviewedByOwner,
            recordedAtEpochMs = provenance.recordedAtEpochMs,
        ),
        confidence = confidence,
        reviewStatus = CoreMemoryReviewStatus.valueOf(reviewStatus.name),
        ownerCorrectionNote = ownerCorrectionNote,
        projectId = projectId,
        preferenceKey = preferenceKey,
        verifiedExperienceCount = verifiedExperienceCount,
        updatedAtEpochMs = updatedAtEpochMs,
        appId = appId,
        userId = userId,
        sessionId = sessionId,
        memoryScope = memoryScope,
        summaryTitle = summaryTitle,
        tokenCountEstimate = tokenCountEstimate,
        importanceScore = importanceScore,
        embeddingModelId = embeddingModelId,
        expiresAtEpochMs = expiresAtEpochMs,
    )

    private fun CoreMemoryEntry.toAppEntry(): SharedMemoryEntry = SharedMemoryEntry(
        id = id,
        layer = MemoryLayer.valueOf(layer.name),
        contentSummary = contentSummary,
        dataClassification = DataClassification.valueOf(dataClassification.name),
        provenance = MemoryProvenance(
            sourcePersona = AfrinaPersona.valueOf(provenance.sourcePersona.name),
            sourceKind = MemorySourceKind.valueOf(provenance.sourceKind.name),
            sourceReferenceId = provenance.sourceReferenceId,
            lastReviewedByOwner = provenance.lastReviewedByOwner,
            recordedAtEpochMs = provenance.recordedAtEpochMs,
        ),
        confidence = confidence,
        reviewStatus = MemoryReviewStatus.valueOf(reviewStatus.name),
        ownerCorrectionNote = ownerCorrectionNote,
        projectId = projectId,
        preferenceKey = preferenceKey,
        verifiedExperienceCount = verifiedExperienceCount,
        updatedAtEpochMs = updatedAtEpochMs,
        tenantKey = tenantNamespace,
        appId = appId,
        userId = userId,
        sessionId = sessionId,
        memoryScope = memoryScope,
        summaryTitle = summaryTitle,
        tokenCountEstimate = tokenCountEstimate,
        importanceScore = importanceScore,
        embeddingModelId = embeddingModelId,
        expiresAtEpochMs = expiresAtEpochMs,
    )

    private fun SharedMemoryEntry.toRoomEntity(): SharedMemoryEntity = SharedMemoryEntity(
        id = id,
        tenantKey = tenantKey,
        layer = layer.name,
        contentSummary = contentSummary,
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
        updatedAtEpochMs = updatedAtEpochMs,
        memoryScope = memoryScope.name,
        appId = appId,
        userId = userId,
        sessionId = sessionId,
        summaryTitle = summaryTitle,
        tokenCountEstimate = tokenCountEstimate,
        importanceScore = importanceScore,
        embeddingVectorCsv = embeddingVector?.joinToString(","),
        embeddingModelId = embeddingModelId,
        expiresAtEpochMs = expiresAtEpochMs,
    )

    private fun SharedMemoryEntity.toDomainEntry(): SharedMemoryEntry = SharedMemoryEntry(
        id = id,
        layer = MemoryLayer.valueOf(layer),
        contentSummary = contentSummary,
        dataClassification = DataClassification.valueOf(dataClassification),
        provenance = MemoryProvenance(
            sourcePersona = AfrinaPersona.valueOf(sourcePersona),
            sourceKind = MemorySourceKind.valueOf(sourceKind),
            sourceReferenceId = sourceReferenceId,
            lastReviewedByOwner = lastReviewedByOwner,
            recordedAtEpochMs = recordedAtEpochMs,
        ),
        confidence = confidence,
        reviewStatus = MemoryReviewStatus.valueOf(reviewStatus),
        ownerCorrectionNote = ownerCorrectionNote,
        projectId = projectId,
        preferenceKey = preferenceKey,
        verifiedExperienceCount = verifiedExperienceCount,
        updatedAtEpochMs = updatedAtEpochMs,
        tenantKey = tenantKey,
        appId = appId,
        userId = userId,
        sessionId = sessionId,
        memoryScope = runCatching { CoreMemoryScope.valueOf(memoryScope) }.getOrDefault(CoreMemoryScope.USER_LONG_TERM),
        summaryTitle = summaryTitle,
        tokenCountEstimate = tokenCountEstimate,
        importanceScore = importanceScore,
        embeddingVector = embeddingVectorCsv?.split(",")?.mapNotNull { it.toDoubleOrNull() },
        embeddingModelId = embeddingModelId,
        expiresAtEpochMs = expiresAtEpochMs,
    )

    private fun CoreMemorySummary.toEntity() = MemorySummaryEntity(
        summaryId = id,
        tenantKey = tenantNamespace,
        appId = appId,
        userId = userId,
        projectId = projectId,
        sessionId = sessionId,
        layer = CoreMemoryLayer.SHORT_TERM_WORKING.name,
        summaryText = summaryText,
        coveredMemoryCount = sourceMemoryIds.size,
        sourceMemoryIdsCsv = sourceMemoryIds.joinToString(","),
        estimatedTokens = tokenEstimate,
        createdAtEpochMs = createdAtEpochMs,
    )

    private fun MemorySummaryEntity.toDomain() = CoreMemorySummary(
        id = summaryId,
        tenantNamespace = tenantKey,
        appId = appId,
        userId = userId,
        projectId = projectId,
        sessionId = sessionId,
        summaryText = summaryText,
        sourceMemoryIds = sourceMemoryIdsCsv.split(",").filter { it.isNotBlank() },
        tokenEstimate = estimatedTokens,
        createdAtEpochMs = createdAtEpochMs,
    )

    private fun DataClassification.toCore(): CoreDataClassification = CoreDataClassification.valueOf(name)
}
