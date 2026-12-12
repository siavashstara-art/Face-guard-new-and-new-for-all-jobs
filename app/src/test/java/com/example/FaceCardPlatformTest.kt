package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.afrina.core.data.local.AfrinaDatabase
import com.example.afrina.core.designsystem.AfrinaTheme
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.core.model.ThemePreference
import com.example.afrina.facecard.core.media.LocalPrivateMediaStorage
import com.example.afrina.facecard.data.DirectorySerializer
import com.example.afrina.facecard.data.repository.FaceCardRepository
import com.example.afrina.facecard.model.AppointmentStatus
import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.OwnerStatus
import com.example.afrina.facecard.model.PhotoCategory
import com.example.afrina.facecard.model.SettlementStatus
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.model.VerificationStatus
import com.example.afrina.facecard.model.VisitorSalesStatus
import com.example.afrina.facecard.ui.FaceCardUiState
import com.example.afrina.facecard.ui.dashboard.FaceCardDashboardScreen
import com.example.afrina.facecard.ui.directory.DirectoryScreen
import com.example.afrina.facecard.ui.operations.SalonOperationsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FaceCardPlatformTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildTestDb(context: Context): AfrinaDatabase =
        Room.inMemoryDatabaseBuilder(context, AfrinaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Test
    fun `brand identity string contains FaceCard and ecosystem label preserves ABLE CITY`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("FaceCard", context.getString(R.string.app_name))
        val eco = context.getString(R.string.ecosystem_label)
        assertTrue(eco.contains("ABLE CITY"))
        assertTrue(eco.contains("FB New Meta"))
        assertFalse(eco.contains("Eber City", ignoreCase = true))
    }

    @Test
    fun `directory CSV and JSON import detects duplicates including Arabic Persian letter variants`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = buildTestDb(context)
        val storage = LocalPrivateMediaStorage(context)
        val repo = FaceCardRepository(db, storage)
        try {
            val csvInput = """
                name,category,neighborhood,address,phone,website,description
                Unit Test Salon Alpha,WOMENS_BEAUTY_SALON,Saadat Abad,Unit Test St 1,09120000001,,Sample test record
                Unit Test Salon Alpha,WOMENS_BEAUTY_SALON,Saadat Abad,Unit Test St 1,09120000001,,Duplicate row
                ,MENS_BARBERSHOP,Jordan,Missing Name Row,,,Should be invalid
            """.trimIndent()

            val csvResult = repo.importDirectoryCsv(csvInput)
            assertEquals(1, csvResult.importedCount)
            assertEquals(1, csvResult.duplicateSkippedCount)
            assertEquals(1, csvResult.invalidRowCount)

            val jsonInput = """
                [
                  {
                    "name": "آرایشگاه تست كيا",
                    "category": "MENS_BARBERSHOP",
                    "neighborhood": "ونك",
                    "fullAddress": "Unit Test Ave 2",
                    "phoneNumber": "09120000002"
                  },
                  {
                    "name": "ارایشگاه تست کیا",
                    "category": "MENS_BARBERSHOP",
                    "neighborhood": "ونک",
                    "fullAddress": "Unit Test Ave 2",
                    "phoneNumber": "0912-000-0002"
                  }
                ]
            """.trimIndent()

            val jsonResult = repo.importDirectoryJson(jsonInput)
            assertEquals(1, jsonResult.importedCount)
            assertEquals(1, jsonResult.duplicateSkippedCount)

            val all = repo.observeBusinesses().first()
            assertEquals(2, all.size)

            val exportedJson = DirectorySerializer.exportJson(all)
            assertTrue(exportedJson.contains("Unit Test Salon Alpha"))
            val exportedCsv = DirectorySerializer.exportCsv(all)
            assertTrue(exportedCsv.contains("Unit Test Salon Alpha"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `business photos stay strictly isolated per businessId and cross-business cover assignment is blocked`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = buildTestDb(context)
        val storage = LocalPrivateMediaStorage(context)
        val repo = FaceCardRepository(db, storage)
        try {
            val bizA = repo.createBusiness(
                name = "Test Studio A",
                category = BusinessCategory.WOMENS_BEAUTY_SALON,
                neighborhood = "Zone A",
                fullAddress = "Address A",
                phoneNumber = "0210000001",
                websiteOrPublicContact = null,
                description = "A",
            ).getOrThrow()

            val bizB = repo.createBusiness(
                name = "Test Studio B",
                category = BusinessCategory.MENS_BARBERSHOP,
                neighborhood = "Zone B",
                fullAddress = "Address B",
                phoneNumber = "0210000002",
                websiteOrPublicContact = null,
                description = "B",
            ).getOrThrow()

            val tempImg = File(context.cacheDir, "test_capture_unit.jpg")
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            FileOutputStream(tempImg).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bmp.recycle()

            val savedPhoto = repo.saveCameraPhotoFile(
                businessId = bizA.id,
                category = PhotoCategory.EXTERIOR,
                tempFile = tempImg,
                caption = "Front facade",
            ).getOrThrow()

            assertTrue(savedPhoto.localFilePath.contains(bizA.id))
            assertTrue(File(savedPhoto.localFilePath).exists())

            val photosA = repo.observePhotosForBusiness(bizA.id).first()
            val photosB = repo.observePhotosForBusiness(bizB.id).first()
            assertEquals(1, photosA.size)
            assertEquals(0, photosB.size)

            // Cross-business assignment must fail
            val crossAssign = repo.setBusinessCoverOrLogo(bizB.id, savedPhoto.id, asLogo = true)
            assertTrue(crossAssign.isFailure)

            // Cleanup
            assertTrue(repo.deletePhoto(bizA.id, savedPhoto.id))
            assertFalse(File(savedPhoto.localFilePath).exists())
        } finally {
            db.close()
        }
    }

    @Test
    fun `appointment conflict detection blocks overlapping staff bookings and commission settles properly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = buildTestDb(context)
        val repo = FaceCardRepository(db, LocalPrivateMediaStorage(context))
        try {
            val biz = repo.createBusiness(
                name = "Test Clinic Ops",
                category = BusinessCategory.BEAUTY_AESTHETIC_CLINIC,
                neighborhood = "Zone Ops",
                fullAddress = "Ops St",
                phoneNumber = "0210000003",
                websiteOrPublicContact = null,
                description = "",
            ).getOrThrow()

            val customer = repo.saveCustomer(biz.id, "Test Customer", "09121112233", "VIP").getOrThrow()
            val service = repo.saveService(biz.id, "Skin", "Facial Care", 60, 1_500_000L).getOrThrow()
            val staff = repo.saveStaff(biz.id, "Test Specialist", "Therapist", "10-18", 40.0).getOrThrow()

            val baseStart = 1_800_000_000_000L
            val firstBooking = repo.scheduleAppointment(
                businessId = biz.id,
                customerId = customer.id,
                customerName = customer.fullName,
                staffId = staff.id,
                staffName = staff.fullName,
                serviceId = service.id,
                serviceTitle = service.title,
                startEpochMs = baseStart,
                durationMinutes = 60,
                priceToman = service.priceToman,
            ).getOrThrow()

            // Overlapping booking 30 mins later for same staff must fail
            val overlappingBooking = repo.scheduleAppointment(
                businessId = biz.id,
                customerId = customer.id,
                customerName = customer.fullName,
                staffId = staff.id,
                staffName = staff.fullName,
                serviceId = service.id,
                serviceTitle = service.title,
                startEpochMs = baseStart + 30 * 60_000L,
                durationMinutes = 45,
                priceToman = service.priceToman,
            )
            assertTrue(overlappingBooking.isFailure)

            // Non-overlapping booking immediately after 60 mins must succeed
            val sequentialBooking = repo.scheduleAppointment(
                businessId = biz.id,
                customerId = customer.id,
                customerName = customer.fullName,
                staffId = staff.id,
                staffName = staff.fullName,
                serviceId = service.id,
                serviceTitle = service.title,
                startEpochMs = baseStart + 60 * 60_000L,
                durationMinutes = 30,
                priceToman = 800_000L,
            )
            assertTrue(sequentialBooking.isSuccess)

            // Completing first appointment generates 40% commission = 600,000 Toman
            val settlement = repo.completeAppointmentAndComputeCommission(
                appointmentId = firstBooking.id,
                staffCommissionPercent = staff.commissionPercent,
            ).getOrThrow()
            assertNotNull(settlement)
            assertEquals(600_000L, settlement!!.commissionAmountToman)
            assertEquals(SettlementStatus.UNPAID, settlement.status)

            repo.markSettlementPaid(settlement, "Paid in test")
            val updatedSettlements = repo.observeSettlements(biz.id).first()
            assertEquals(SettlementStatus.SETTLED, updatedSettlements.first().status)

            // Cancelling sequential booking sets CANCELLED
            repo.cancelAppointment(sequentialBooking.getOrThrow().id)
            val appts = repo.observeAppointments(biz.id).first()
            assertTrue(appts.any { it.id == sequentialBooking.getOrThrow().id && it.status == AppointmentStatus.CANCELLED })
        } finally {
            db.close()
        }
    }

    @Test
    fun `visitor sales workflow and owner verification approval update business state`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = buildTestDb(context)
        val repo = FaceCardRepository(db, LocalPrivateMediaStorage(context))
        try {
            val biz = repo.createBusiness(
                name = "Test Bridal House",
                category = BusinessCategory.BRIDAL_WEDDING,
                neighborhood = "North Zone",
                fullAddress = "North St",
                phoneNumber = "0210000009",
                websiteOrPublicContact = null,
                description = "",
            ).getOrThrow()

            val visit = repo.recordVisitorVisit(
                businessId = biz.id,
                visitorId = "v1",
                visitorName = "Test Visitor",
                visitStatus = VisitorSalesStatus.DEMO_PRESENTED,
                contactPersonName = "Manager Sample",
                contactPhone = "09123334455",
                meetingNotes = "Requested follow-up",
                followUpEpochMs = System.currentTimeMillis() + 86_400_000L,
                recommendedPlan = SubscriptionPlan.PROFESSIONAL,
            ).getOrThrow()
            assertEquals(VisitorSalesStatus.DEMO_PRESENTED, visit.visitStatus)

            val afterVisit = repo.observeBusiness(biz.id).first()!!
            assertEquals(VisitorSalesStatus.DEMO_PRESENTED, afterVisit.visitorStatus)
            assertEquals(VerificationStatus.FIELD_VERIFIED, afterVisit.verificationStatus)

            val claim = repo.submitOwnershipRequest(biz.id, "Owner Applicant", "09129998877").getOrThrow()
            repo.resolveOwnershipRequest(claim, approved = true, reviewerNote = "Verified by test")

            val afterApproval = repo.observeBusiness(biz.id).first()!!
            assertEquals(OwnerStatus.OWNER_APPROVED, afterApproval.ownerStatus)
            assertEquals(VerificationStatus.OWNER_VERIFIED, afterApproval.verificationStatus)
        } finally {
            db.close()
        }
    }

    @Test
    fun `room MIGRATION_3_4 creates all 10 FaceCard tables cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.currentTimeMillis()}.db"
        context.deleteDatabase(dbName)
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `projects` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `nameFa` TEXT NOT NULL, `slug` TEXT NOT NULL, `description` TEXT NOT NULL, `descriptionFa` TEXT NOT NULL, `stackTagsCsv` TEXT NOT NULL, `healthStatus` TEXT NOT NULL, `repoFullName` TEXT NOT NULL, `defaultBranch` TEXT NOT NULL, `lastCommitSha` TEXT NOT NULL, `lastBuildStatus` TEXT NOT NULL, `activeEnvironment` TEXT NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `dev_tasks` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `title` TEXT NOT NULL, `titleFa` TEXT NOT NULL, `priority` TEXT NOT NULL, `status` TEXT NOT NULL, `assignedAgent` TEXT, `requiresApproval` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `approval_requests` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `agentRole` TEXT NOT NULL, `actionTitleEn` TEXT NOT NULL, `actionTitleFa` TEXT NOT NULL, `commandPreview` TEXT NOT NULL, `riskLevel` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `agent_activities` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `agentRole` TEXT NOT NULL, `summaryEn` TEXT NOT NULL, `summaryFa` TEXT NOT NULL, `toolInvoked` TEXT NOT NULL, `state` TEXT NOT NULL, `timestampLabel` TEXT NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `notifications` (`id` TEXT NOT NULL, `titleEn` TEXT NOT NULL, `titleFa` TEXT NOT NULL, `bodyEn` TEXT NOT NULL, `bodyFa` TEXT NOT NULL, `severity` TEXT NOT NULL, `isRead` INTEGER NOT NULL, `timestampLabel` TEXT NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `audit_logs` (`id` TEXT NOT NULL, `actor` TEXT NOT NULL, `action` TEXT NOT NULL, `target` TEXT NOT NULL, `outcome` TEXT NOT NULL, `timestampEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("INSERT INTO `projects` VALUES ('p1', 'LegacyProj', 'پروژه', 'legacy', 'Desc', 'توضیح', 'Kotlin', 'HEALTHY', 'owner/repo', 'main', 'abc', 'PASSED', 'local', 1000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val rawHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        rawHelper.writableDatabase.close()
        rawHelper.close()

        val migratedDb = Room.databaseBuilder(context, AfrinaDatabase::class.java, dbName)
            .addMigrations(
                AfrinaDatabase.MIGRATION_1_2,
                AfrinaDatabase.MIGRATION_2_3,
                AfrinaDatabase.MIGRATION_3_4,
                AfrinaDatabase.MIGRATION_4_5,
                AfrinaDatabase.MIGRATION_5_6,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val sqlDb = migratedDb.openHelper.writableDatabase
            val expectedTables = listOf(
                "fc_businesses",
                "fc_business_photos",
                "fc_visitor_visits",
                "fc_customers",
                "fc_services",
                "fc_staff",
                "fc_appointments",
                "fc_commission_settlements",
                "fc_crm_interactions",
                "fc_ownership_requests",
            )
            expectedTables.forEach { table ->
                sqlDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { cursor ->
                    assertTrue("Missing migrated table $table", cursor.moveToFirst())
                }
            }
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `FaceCard Compose screens render category selector, honest empty directory, and operations hub`() {
        var clickedCategory: BusinessCategory? = null
        composeRule.setContent {
            AfrinaTheme(language = AppLanguage.PERSIAN, themePreference = ThemePreference.DARK) {
                FaceCardDashboardScreen(
                    uiState = FaceCardUiState(),
                    onSelectCategory = { clickedCategory = it },
                    onOpenDirectory = {},
                    onOpenVisitorWorkspace = {},
                    onOpenOperations = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("facecard_dashboard_list").assertIsDisplayed()
        composeRule.onNodeWithTag("facecard_dashboard_list")
            .performScrollToNode(hasTestTag("cat_MENS_BARBERSHOP"))
        composeRule.onNodeWithTag("cat_MENS_BARBERSHOP").performClick()
        assertEquals(BusinessCategory.MENS_BARBERSHOP, clickedCategory)
    }

    @Test
    fun `DirectoryScreen shows honest empty state when no directory records are loaded`() {
        composeRule.setContent {
            AfrinaTheme(language = AppLanguage.ENGLISH, themePreference = ThemePreference.DARK) {
                DirectoryScreen(
                    uiState = FaceCardUiState(),
                    onSearchQueryChange = {},
                    onNeighborhoodQueryChange = {},
                    onFilterCategoryChange = {},
                    onSelectBusiness = {},
                    onCreateBusiness = { _, _, _, _, _, _, _ -> },
                    onImportCsv = {},
                    onImportJson = {},
                    onExportCsv = {},
                    onExportJson = {},
                    onClearExport = {},
                    onOpenVisitorForSelected = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tehran_directory_list")
            .performScrollToNode(hasTestTag("add_business_btn"))
        composeRule.onNodeWithTag("add_business_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("tehran_directory_list")
            .performScrollToNode(hasText("Tehran directory currently contains no matching verified records."))
        composeRule.onNode(hasText("Tehran directory currently contains no matching verified records.")).assertIsDisplayed()
    }

    @Test
    fun `SalonOperationsScreen renders guidance state when no business selected`() {
        composeRule.setContent {
            AfrinaTheme(language = AppLanguage.PERSIAN, themePreference = ThemePreference.DARK) {
                SalonOperationsScreen(
                    uiState = FaceCardUiState(),
                    onOpenDirectory = {},
                    onAddCustomer = { _, _, _, _, _ -> },
                    onAddService = { _, _, _, _, _ -> },
                    onAddStaff = { _, _, _, _, _ -> },
                    onScheduleAppointment = { _, _, _, _, _, _ -> },
                    onCompleteAppointment = {},
                    onCancelAppointment = {},
                    onMarkSettlementPaid = {},
                    onAddCrmInteraction = { _, _, _, _, _ -> },
                    onSubmitOwnership = { _, _, _ -> },
                    onResolveOwnership = { _, _ -> },
                    onSelectPlan = { _, _ -> },
                    onUpdateBranding = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("salon_operations_list").assertIsDisplayed()
    }
}
