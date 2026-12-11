package com.afrina.core.memory

import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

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
    ): CoreMemoryEntry

    fun queryMemories(
        tenantNamespace: String,
        layer: CoreMemoryLayer? = null,
        projectId: String? = null,
        includeSensitiveOwnerData: Boolean = false,
    ): List<CoreMemoryEntry>

    fun verifyMemory(memoryId: String, confidenceBoost: Double = 0.15): CoreMemoryEntry?
    fun correctMemory(memoryId: String, correctedSummary: String, correctionNote: String?, newConfidence: Double = 0.95): CoreMemoryEntry?
    fun disputeMemory(memoryId: String, reasonNote: String?): CoreMemoryEntry?
    fun deleteMemory(memoryId: String): Boolean
    fun consolidateVerifiedExperience(
        memoryId: String,
        preferenceKey: String,
        minVerifiedExperiencesForPromotion: Int = 2,
    ): CoreMemoryEntry?
}

class InMemoryCoreMemoryStore : CoreMemoryStore {
    private val entriesFlow = MutableStateFlow<List<CoreMemoryEntry>>(emptyList())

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
    ): CoreMemoryEntry {
        val now = System.currentTimeMillis()
        val entry = CoreMemoryEntry(
            id = "cmem-${UUID.randomUUID().toString().take(8)}",
            tenantNamespace = tenantNamespace,
            layer = layer,
            contentSummary = contentSummary.trim(),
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
    ): List<CoreMemoryEntry> =
        entriesFlow.value.filter { item ->
            item.tenantNamespace == tenantNamespace &&
                (layer == null || item.layer == layer) &&
                (projectId == null || item.projectId == projectId) &&
                (includeSensitiveOwnerData || !item.dataClassification.isSensitiveOwnerData) &&
                item.reviewStatus != CoreMemoryReviewStatus.OWNER_DISPUTED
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
        val updated = current.copy(
            contentSummary = correctedSummary.trim(),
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
        entriesFlow.value = next
        return true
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
        )
    }

    private fun replace(updated: CoreMemoryEntry) {
        entriesFlow.value = entriesFlow.value.map { if (it.id == updated.id) updated else it }
    }
}
