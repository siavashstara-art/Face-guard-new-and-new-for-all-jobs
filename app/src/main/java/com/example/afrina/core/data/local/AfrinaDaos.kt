package com.example.afrina.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT COUNT(*) FROM projects")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ProjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ProjectEntity)
}

@Dao
interface DevTaskDao {
    @Query("SELECT * FROM dev_tasks ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<DevTaskEntity>>

    @Query("UPDATE dev_tasks SET status = :status, updatedAtEpochMs = :updatedAt WHERE id = :taskId")
    suspend fun updateStatus(taskId: String, status: String, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DevTaskEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DevTaskEntity)
}

@Dao
interface ApprovalDao {
    @Query("SELECT * FROM approval_requests ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<ApprovalRequestEntity>>

    @Query("UPDATE approval_requests SET status = :status WHERE id = :approvalId")
    suspend fun updateStatus(approvalId: String, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ApprovalRequestEntity>)
}

@Dao
interface AgentActivityDao {
    @Query("SELECT * FROM agent_activities ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<AgentActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<AgentActivityEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: AgentActivityEntity)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Query("UPDATE notifications SET isRead = 1")
    suspend fun markAllRead()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<NotificationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: NotificationEntity)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestampEpochMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<AuditLogEntity>)
}

@Dao
interface AiUsageLedgerDao {
    @Query("SELECT * FROM ai_usage_ledger ORDER BY timestampEpochMs DESC")
    fun observeAll(): Flow<List<AiUsageLedgerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AiUsageLedgerEntity)
}

@Dao
interface PaidInferenceApprovalDao {
    @Query("SELECT * FROM paid_inference_approvals ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<PaidInferenceApprovalEntity>>

    @Query("SELECT * FROM paid_inference_approvals WHERE id = :proposalId LIMIT 1")
    suspend fun getById(proposalId: String): PaidInferenceApprovalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PaidInferenceApprovalEntity)

    @Query(
        "UPDATE paid_inference_approvals SET status = :newStatus, updatedAtEpochMs = :updatedAt " +
            "WHERE id = :proposalId AND status = :expectedStatus"
    )
    suspend fun transitionStatus(
        proposalId: String,
        expectedStatus: String,
        newStatus: String,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE paid_inference_approvals SET status = :executingStatus, updatedAtEpochMs = :updatedAt " +
            "WHERE id = :proposalId AND status = :expectedStatus AND isExecuted = 0"
    )
    suspend fun claimForExecution(
        proposalId: String,
        expectedStatus: String,
        executingStatus: String,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE paid_inference_approvals SET status = :finalStatus, isExecuted = 1, updatedAtEpochMs = :updatedAt " +
            "WHERE id = :proposalId AND status = :executingStatus AND isExecuted = 0"
    )
    suspend fun markExecutedFromExecuting(
        proposalId: String,
        executingStatus: String,
        finalStatus: String,
        updatedAt: Long,
    ): Int
}


@Dao
interface PersonaIdentityDao {
    @Query("SELECT * FROM persona_identities WHERE tenantKey = :tenantKey")
    suspend fun getForTenant(tenantKey: String): List<PersonaIdentityConfigEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PersonaIdentityConfigEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<PersonaIdentityConfigEntity>)

    @Query("SELECT * FROM persona_identity_revisions WHERE tenantKey = :tenantKey AND persona = :persona ORDER BY version DESC")
    suspend fun getRevisions(tenantKey: String, persona: String): List<PersonaIdentityRevisionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRevision(revision: PersonaIdentityRevisionEntity)
}

@Dao
interface IdentityMediaAssetDao {
    @Query("SELECT * FROM identity_media_assets WHERE ownerTenantKey = :tenantKey")
    suspend fun getForTenant(tenantKey: String): List<IdentityMediaAssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(asset: IdentityMediaAssetEntity)

    @Query("DELETE FROM identity_media_assets WHERE id = :assetId AND ownerTenantKey = :tenantKey")
    suspend fun deleteById(assetId: String, tenantKey: String): Int

    @Query("UPDATE identity_media_assets SET explicitLikenessOrVoiceAuthorized = 0 WHERE id = :assetId AND ownerTenantKey = :tenantKey")
    suspend fun revokeAuthorization(assetId: String, tenantKey: String): Int
}

@Dao
interface DigitalTwinProfileDao {
    @Query("SELECT * FROM digital_twin_profiles WHERE tenantKey = :tenantKey LIMIT 1")
    suspend fun getForTenant(tenantKey: String): DigitalTwinProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: DigitalTwinProfileEntity)
}

@Dao
interface CustomerOnboardingDao {
    @Query("SELECT * FROM customer_onboardings WHERE customerId = :customerId LIMIT 1")
    suspend fun getById(customerId: String): CustomerOnboardingEntity?

    @Query("SELECT * FROM customer_onboardings")
    suspend fun getAll(): List<CustomerOnboardingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: CustomerOnboardingEntity)
}

@Dao
interface SharedMemoryDao {
    @Query("SELECT * FROM shared_memories ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<SharedMemoryEntity>

    @Query("SELECT * FROM shared_memories WHERE tenantKey = :tenantKey ORDER BY updatedAtEpochMs DESC")
    suspend fun getForTenant(tenantKey: String): List<SharedMemoryEntity>

    @Query("SELECT * FROM shared_memories WHERE tenantKey = :tenantKey AND appId = :appId AND userId = :userId ORDER BY updatedAtEpochMs DESC")
    suspend fun getScoped(tenantKey: String, appId: String, userId: String): List<SharedMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: SharedMemoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(memories: List<SharedMemoryEntity>)

    @Query("DELETE FROM shared_memories WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM shared_memories WHERE id = :id AND tenantKey = :tenantKey AND appId = :appId AND userId = :userId")
    suspend fun deleteScoped(id: String, tenantKey: String, appId: String, userId: String): Int

    @Query("DELETE FROM shared_memories WHERE expiresAtEpochMs IS NOT NULL AND expiresAtEpochMs <= :nowEpochMs")
    suspend fun deleteExpired(nowEpochMs: Long): Int
}

@Dao
interface MemorySummaryDao {
    @Query("SELECT * FROM memory_summaries WHERE tenantKey = :tenantKey AND appId = :appId AND userId = :userId ORDER BY createdAtEpochMs DESC")
    suspend fun getScoped(tenantKey: String, appId: String, userId: String): List<MemorySummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(summary: MemorySummaryEntity)

    @Query("DELETE FROM memory_summaries WHERE summaryId = :summaryId")
    suspend fun deleteById(summaryId: String): Int
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflow_runs ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllRuns(): List<WorkflowRunEntity>

    @Query("SELECT * FROM workflow_runs WHERE runId = :runId LIMIT 1")
    suspend fun getRunById(runId: String): WorkflowRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(entity: WorkflowRunEntity)

    @Query("UPDATE workflow_runs SET status = :interruptedStatus WHERE status = :runningStatus")
    suspend fun markRunningAsInterrupted(runningStatus: String, interruptedStatus: String): Int

    @Query("SELECT * FROM workflow_schedules ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllSchedules(): List<WorkflowScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchedule(entity: WorkflowScheduleEntity)
}
