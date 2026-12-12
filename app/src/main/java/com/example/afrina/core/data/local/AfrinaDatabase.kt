package com.example.afrina.core.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

import com.example.afrina.facecard.data.local.BusinessDao
import com.example.afrina.facecard.data.local.BusinessEntity
import com.example.afrina.facecard.data.local.BusinessPhotoDao
import com.example.afrina.facecard.data.local.BusinessPhotoEntity
import com.example.afrina.facecard.data.local.CommissionSettlementDao
import com.example.afrina.facecard.data.local.CommissionSettlementEntity
import com.example.afrina.facecard.data.local.CrmInteractionDao
import com.example.afrina.facecard.data.local.CrmInteractionEntity
import com.example.afrina.facecard.data.local.OwnershipRequestDao
import com.example.afrina.facecard.data.local.OwnershipRequestEntity
import com.example.afrina.facecard.data.local.SalonAppointmentDao
import com.example.afrina.facecard.data.local.SalonAppointmentEntity
import com.example.afrina.facecard.data.local.SalonCustomerDao
import com.example.afrina.facecard.data.local.SalonCustomerEntity
import com.example.afrina.facecard.data.local.SalonServiceDao
import com.example.afrina.facecard.data.local.SalonServiceEntity
import com.example.afrina.facecard.data.local.SalonStaffDao
import com.example.afrina.facecard.data.local.SalonStaffEntity
import com.example.afrina.facecard.data.local.VisitorVisitDao
import com.example.afrina.facecard.data.local.VisitorVisitEntity

@Database(
    entities = [
        ProjectEntity::class,
        DevTaskEntity::class,
        ApprovalRequestEntity::class,
        AgentActivityEntity::class,
        NotificationEntity::class,
        AuditLogEntity::class,
        AiUsageLedgerEntity::class,
        PaidInferenceApprovalEntity::class,
        PersonaIdentityConfigEntity::class,
        PersonaIdentityRevisionEntity::class,
        IdentityMediaAssetEntity::class,
        DigitalTwinProfileEntity::class,
        CustomerOnboardingEntity::class,
        SharedMemoryEntity::class,
        MemorySummaryEntity::class,
        WorkflowRunEntity::class,
        WorkflowScheduleEntity::class,
        BusinessEntity::class,
        BusinessPhotoEntity::class,
        VisitorVisitEntity::class,
        SalonCustomerEntity::class,
        SalonServiceEntity::class,
        SalonStaffEntity::class,
        SalonAppointmentEntity::class,
        CommissionSettlementEntity::class,
        CrmInteractionEntity::class,
        OwnershipRequestEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AfrinaDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun devTaskDao(): DevTaskDao
    abstract fun approvalDao(): ApprovalDao
    abstract fun agentActivityDao(): AgentActivityDao
    abstract fun notificationDao(): NotificationDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun aiUsageLedgerDao(): AiUsageLedgerDao
    abstract fun paidInferenceApprovalDao(): PaidInferenceApprovalDao
    abstract fun personaIdentityDao(): PersonaIdentityDao
    abstract fun identityMediaAssetDao(): IdentityMediaAssetDao
    abstract fun digitalTwinDao(): DigitalTwinProfileDao
    abstract fun customerOnboardingDao(): CustomerOnboardingDao
    abstract fun sharedMemoryDao(): SharedMemoryDao
    abstract fun memorySummaryDao(): MemorySummaryDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun businessDao(): BusinessDao
    abstract fun businessPhotoDao(): BusinessPhotoDao
    abstract fun visitorVisitDao(): VisitorVisitDao
    abstract fun salonCustomerDao(): SalonCustomerDao
    abstract fun salonServiceDao(): SalonServiceDao
    abstract fun salonStaffDao(): SalonStaffDao
    abstract fun salonAppointmentDao(): SalonAppointmentDao
    abstract fun commissionSettlementDao(): CommissionSettlementDao
    abstract fun crmInteractionDao(): CrmInteractionDao
    abstract fun ownershipRequestDao(): OwnershipRequestDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_usage_ledger` (
                        `id` TEXT NOT NULL,
                        `persona` TEXT NOT NULL,
                        `providerId` TEXT NOT NULL,
                        `modelId` TEXT NOT NULL,
                        `taskTitle` TEXT NOT NULL,
                        `usageCategory` TEXT NOT NULL,
                        `dataClassification` TEXT NOT NULL,
                        `routingKind` TEXT NOT NULL,
                        `fallbackTriggered` INTEGER NOT NULL,
                        `fallbackReason` TEXT,
                        `inputTokens` INTEGER NOT NULL,
                        `outputTokens` INTEGER NOT NULL,
                        `estimatedApiCostUsd` REAL NOT NULL,
                        `estimatedInfraCostUsd` REAL NOT NULL,
                        `isSimulated` INTEGER NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `paid_inference_approvals` (
                        `id` TEXT NOT NULL,
                        `persona` TEXT NOT NULL,
                        `taskTitle` TEXT NOT NULL,
                        `complexity` TEXT NOT NULL,
                        `requiresCoding` INTEGER NOT NULL,
                        `requiredModalitiesCsv` TEXT NOT NULL,
                        `dataClassification` TEXT NOT NULL,
                        `explicitSensitiveAuthorized` INTEGER NOT NULL,
                        `targetProviderId` TEXT NOT NULL,
                        `targetModelId` TEXT NOT NULL,
                        `estimatedCostUsd` REAL NOT NULL,
                        `reasonEn` TEXT NOT NULL,
                        `reasonFa` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `isExecuted` INTEGER NOT NULL,
                        `isSimulated` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `persona_identities` (
                        `tenantKey` TEXT NOT NULL,
                        `persona` TEXT NOT NULL,
                        `customName` TEXT NOT NULL,
                        `identitySubtitleEn` TEXT NOT NULL,
                        `identitySubtitleFa` TEXT NOT NULL,
                        `roleSummaryEn` TEXT NOT NULL,
                        `roleSummaryFa` TEXT NOT NULL,
                        `responsibilitiesCsv` TEXT NOT NULL,
                        `warmth` REAL NOT NULL,
                        `formality` REAL NOT NULL,
                        `directness` REAL NOT NULL,
                        `empathy` REAL NOT NULL,
                        `technicalDepth` REAL NOT NULL,
                        `communicationStyleEn` TEXT NOT NULL,
                        `communicationStyleFa` TEXT NOT NULL,
                        `vocabularyNotesCsv` TEXT NOT NULL,
                        `knowledgeScopeTagsCsv` TEXT NOT NULL,
                        `behavioralInstructions` TEXT NOT NULL,
                        `voiceProfileName` TEXT NOT NULL,
                        `voiceGender` TEXT NOT NULL,
                        `pitchOffset` REAL NOT NULL,
                        `speakingRate` REAL NOT NULL,
                        `preferredLocaleTag` TEXT NOT NULL,
                        `authorizedVoiceAssetId` TEXT,
                        `avatarProfileId` TEXT NOT NULL,
                        `distinctFaceIdentityId` TEXT,
                        `clothingStyle` TEXT NOT NULL,
                        `appearanceNotes` TEXT NOT NULL,
                        `visualStylePreset` TEXT NOT NULL,
                        `presentationMode` TEXT NOT NULL,
                        `animationIntensity` REAL NOT NULL,
                        `idleMotionEnabled` INTEGER NOT NULL,
                        `authorizedPhotoAssetIdsCsv` TEXT NOT NULL,
                        `authorizedVideoAssetIdsCsv` TEXT NOT NULL,
                        `preferredLanguage` TEXT NOT NULL,
                        `responseLength` TEXT NOT NULL,
                        `proactivityLevel` REAL NOT NULL,
                        `confirmBeforeExternalActions` INTEGER NOT NULL,
                        `securityRoleAnchor` TEXT NOT NULL,
                        `minimumDataClassification` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantKey`, `persona`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `persona_identity_revisions` (
                        `id` TEXT NOT NULL,
                        `tenantKey` TEXT NOT NULL,
                        `persona` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `configurationJson` TEXT NOT NULL,
                        `changeSummary` TEXT NOT NULL,
                        `changedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `identity_media_assets` (
                        `id` TEXT NOT NULL,
                        `ownerTenantKey` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `privateVaultAlias` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `distinctFaceIdentityId` TEXT,
                        `durationMs` INTEGER,
                        `explicitLikenessOrVoiceAuthorized` INTEGER NOT NULL,
                        `subjectAgeStatus` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `digital_twin_profiles` (
                        `tenantKey` TEXT NOT NULL,
                        `gender` TEXT NOT NULL,
                        `likenessAuthorized` INTEGER NOT NULL,
                        `voiceAuthorized` INTEGER NOT NULL,
                        `subjectAgeStatus` TEXT NOT NULL,
                        `authorizedPhotoAssetIdsCsv` TEXT NOT NULL,
                        `authorizedVideoAssetIdsCsv` TEXT NOT NULL,
                        `authorizedVoiceAssetIdsCsv` TEXT NOT NULL,
                        `communicationStyleSummary` TEXT,
                        `approvedVocabularyCsv` TEXT NOT NULL,
                        `approvedKnowledgeMemoryIdsCsv` TEXT NOT NULL,
                        `editablePersonalityJson` TEXT,
                        `behaviorNotes` TEXT,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customer_onboardings` (
                        `customerId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `subjectAgeStatus` TEXT NOT NULL,
                        `contentPolicyAccepted` INTEGER NOT NULL,
                        `likenessUseAuthorized` INTEGER NOT NULL,
                        `voiceUseAuthorized` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`customerId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shared_memories` (
                        `id` TEXT NOT NULL,
                        `tenantKey` TEXT NOT NULL,
                        `layer` TEXT NOT NULL,
                        `contentSummary` TEXT NOT NULL,
                        `dataClassification` TEXT NOT NULL,
                        `sourcePersona` TEXT NOT NULL,
                        `sourceKind` TEXT NOT NULL,
                        `sourceReferenceId` TEXT NOT NULL,
                        `lastReviewedByOwner` INTEGER NOT NULL,
                        `recordedAtEpochMs` INTEGER NOT NULL,
                        `confidence` REAL NOT NULL,
                        `reviewStatus` TEXT NOT NULL,
                        `ownerCorrectionNote` TEXT,
                        `projectId` TEXT,
                        `preferenceKey` TEXT,
                        `verifiedExperienceCount` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_businesses` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `normalizedSignature` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `province` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `neighborhood` TEXT NOT NULL,
                        `fullAddress` TEXT NOT NULL,
                        `phoneNumber` TEXT,
                        `websiteOrPublicContact` TEXT,
                        `logoPhotoId` TEXT,
                        `coverPhotoId` TEXT,
                        `primaryColorHex` TEXT NOT NULL,
                        `accentColorHex` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        `visitorNotes` TEXT NOT NULL,
                        `ownerStatus` TEXT NOT NULL,
                        `ownerName` TEXT,
                        `ownerPhone` TEXT,
                        `visitorStatus` TEXT NOT NULL,
                        `subscriptionPlan` TEXT NOT NULL,
                        `isDirectorySeed` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_fc_businesses_normalizedSignature` ON `fc_businesses` (`normalizedSignature`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_businesses_category` ON `fc_businesses` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_businesses_neighborhood` ON `fc_businesses` (`neighborhood`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_business_photos` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `caption` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_business_photos_businessId` ON `fc_business_photos` (`businessId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_visitor_visits` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `visitorId` TEXT NOT NULL,
                        `visitorName` TEXT NOT NULL,
                        `visitStatus` TEXT NOT NULL,
                        `contactPersonName` TEXT NOT NULL,
                        `contactPhone` TEXT NOT NULL,
                        `meetingNotes` TEXT NOT NULL,
                        `followUpEpochMs` INTEGER,
                        `recommendedPlan` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `visitedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_visitor_visits_businessId` ON `fc_visitor_visits` (`businessId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_customers` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `phone` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `tagsCsv` TEXT NOT NULL,
                        `lastVisitEpochMs` INTEGER,
                        `followUpAtEpochMs` INTEGER,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_customers_businessId` ON `fc_customers` (`businessId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_services` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `durationMinutes` INTEGER NOT NULL,
                        `priceToman` INTEGER NOT NULL,
                        `isAvailable` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_services_businessId` ON `fc_services` (`businessId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_staff` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `roleTitle` TEXT NOT NULL,
                        `scheduleSummary` TEXT NOT NULL,
                        `assignedServiceIdsCsv` TEXT NOT NULL,
                        `commissionPercent` REAL NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_staff_businessId` ON `fc_staff` (`businessId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_appointments` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `customerId` TEXT NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `serviceId` TEXT NOT NULL,
                        `serviceTitle` TEXT NOT NULL,
                        `startEpochMs` INTEGER NOT NULL,
                        `endEpochMs` INTEGER NOT NULL,
                        `priceToman` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_appointments_businessId` ON `fc_appointments` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_appointments_staffId_startEpochMs` ON `fc_appointments` (`staffId`, `startEpochMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_commission_settlements` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `appointmentId` TEXT NOT NULL,
                        `grossAmountToman` INTEGER NOT NULL,
                        `commissionPercent` REAL NOT NULL,
                        `commissionAmountToman` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `settledAtEpochMs` INTEGER,
                        `note` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_commission_settlements_businessId` ON `fc_commission_settlements` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_commission_settlements_staffId` ON `fc_commission_settlements` (`staffId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_crm_interactions` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `customerId` TEXT NOT NULL,
                        `channel` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `followUpEpochMs` INTEGER,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_crm_interactions_businessId` ON `fc_crm_interactions` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_crm_interactions_customerId` ON `fc_crm_interactions` (`customerId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fc_ownership_requests` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `applicantName` TEXT NOT NULL,
                        `applicantPhone` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `reviewerNote` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fc_ownership_requests_businessId` ON `fc_ownership_requests` (`businessId`)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `memoryScope` TEXT NOT NULL DEFAULT 'USER_LONG_TERM'")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `appId` TEXT NOT NULL DEFAULT 'afrina_core'")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `userId` TEXT NOT NULL DEFAULT 'founder'")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `sessionId` TEXT")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `summaryTitle` TEXT")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `tokenCountEstimate` INTEGER NOT NULL DEFAULT 16")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `importanceScore` REAL NOT NULL DEFAULT 0.6")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `embeddingVectorCsv` TEXT")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `embeddingModelId` TEXT")
                db.execSQL("ALTER TABLE `shared_memories` ADD COLUMN `expiresAtEpochMs` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shared_memories_tenantKey_appId_userId` ON `shared_memories` (`tenantKey`, `appId`, `userId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shared_memories_sessionId` ON `shared_memories` (`sessionId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `memory_summaries` (
                        `summaryId` TEXT NOT NULL,
                        `tenantKey` TEXT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `projectId` TEXT,
                        `sessionId` TEXT,
                        `layer` TEXT NOT NULL,
                        `summaryText` TEXT NOT NULL,
                        `coveredMemoryCount` INTEGER NOT NULL,
                        `sourceMemoryIdsCsv` TEXT NOT NULL,
                        `estimatedTokens` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`summaryId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_summaries_tenantKey_appId_userId` ON `memory_summaries` (`tenantKey`, `appId`, `userId`)")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `workflow_runs` (
                        `runId` TEXT NOT NULL,
                        `workflowId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `startedByActorId` TEXT NOT NULL,
                        `templateId` TEXT,
                        `mode` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `rollbackTriggered` INTEGER NOT NULL,
                        `isSimulated` INTEGER NOT NULL,
                        `definitionJson` TEXT,
                        `stepRecordsJson` TEXT NOT NULL,
                        `approvedStepIdsCsv` TEXT NOT NULL,
                        `contextVariablesJson` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`runId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workflow_runs_appId_status` ON `workflow_runs` (`appId`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workflow_runs_workflowId` ON `workflow_runs` (`workflowId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `workflow_schedules` (
                        `scheduleId` TEXT NOT NULL,
                        `workflowId` TEXT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `nextRunAtEpochMs` INTEGER NOT NULL,
                        `intervalMs` INTEGER,
                        `lastRunId` TEXT,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`scheduleId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workflow_schedules_appId_status` ON `workflow_schedules` (`appId`, `status`)")
            }
        }

        fun build(context: Context, databaseName: String = "afrina_phase0.db"): AfrinaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AfrinaDatabase::class.java,
                databaseName,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
    }
}
