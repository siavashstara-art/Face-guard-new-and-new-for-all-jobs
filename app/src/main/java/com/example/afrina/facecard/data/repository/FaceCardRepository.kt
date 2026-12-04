package com.example.afrina.facecard.data.repository

import android.net.Uri
import com.example.afrina.core.data.local.AfrinaDatabase
import com.example.afrina.core.data.local.AuditLogEntity
import com.example.afrina.facecard.core.media.MediaStoragePort
import com.example.afrina.facecard.data.DirectorySerializer
import com.example.afrina.facecard.data.local.BusinessEntity
import com.example.afrina.facecard.data.local.BusinessPhotoEntity
import com.example.afrina.facecard.data.local.CommissionSettlementEntity
import com.example.afrina.facecard.data.local.CrmInteractionEntity
import com.example.afrina.facecard.data.local.OwnershipRequestEntity
import com.example.afrina.facecard.data.local.SalonAppointmentEntity
import com.example.afrina.facecard.data.local.SalonCustomerEntity
import com.example.afrina.facecard.data.local.SalonServiceEntity
import com.example.afrina.facecard.data.local.SalonStaffEntity
import com.example.afrina.facecard.data.local.VisitorVisitEntity
import com.example.afrina.facecard.model.AppointmentStatus
import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.BusinessPhoto
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.CommissionSettlement
import com.example.afrina.facecard.model.CrmInteraction
import com.example.afrina.facecard.model.DirectoryImportResult
import com.example.afrina.facecard.model.OwnerStatus
import com.example.afrina.facecard.model.OwnershipRequest
import com.example.afrina.facecard.model.OwnershipRequestStatus
import com.example.afrina.facecard.model.PhotoCategory
import com.example.afrina.facecard.model.SalonAppointment
import com.example.afrina.facecard.model.SalonCustomer
import com.example.afrina.facecard.model.SalonService
import com.example.afrina.facecard.model.SalonStaff
import com.example.afrina.facecard.model.SettlementStatus
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.model.SyncStatus
import com.example.afrina.facecard.model.VerificationStatus
import com.example.afrina.facecard.model.VisitorSalesStatus
import com.example.afrina.facecard.model.VisitorVisitRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

class FaceCardRepository(
    private val db: AfrinaDatabase,
    private val mediaStorage: MediaStoragePort,
) {
    fun observeBusinesses(): Flow<List<BusinessProfile>> =
        db.businessDao().observeAll().map { list -> list.map { it.toModel() } }

    fun observeBusiness(businessId: String): Flow<BusinessProfile?> =
        db.businessDao().observeById(businessId).map { it?.toModel() }

    fun observePhotosForBusiness(businessId: String): Flow<List<BusinessPhoto>> =
        db.businessPhotoDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeVisitsForBusiness(businessId: String): Flow<List<VisitorVisitRecord>> =
        db.visitorVisitDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeAllVisits(): Flow<List<VisitorVisitRecord>> =
        db.visitorVisitDao().observeAll().map { list -> list.map { it.toModel() } }

    fun observeCustomers(businessId: String): Flow<List<SalonCustomer>> =
        db.salonCustomerDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeServices(businessId: String): Flow<List<SalonService>> =
        db.salonServiceDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeStaff(businessId: String): Flow<List<SalonStaff>> =
        db.salonStaffDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeAppointments(businessId: String): Flow<List<SalonAppointment>> =
        db.salonAppointmentDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeSettlements(businessId: String): Flow<List<CommissionSettlement>> =
        db.commissionSettlementDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeCrmInteractions(businessId: String): Flow<List<CrmInteraction>> =
        db.crmInteractionDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    fun observeOwnershipRequests(businessId: String): Flow<List<OwnershipRequest>> =
        db.ownershipRequestDao().observeForBusiness(businessId).map { list -> list.map { it.toModel() } }

    suspend fun createBusiness(
        name: String,
        category: BusinessCategory,
        neighborhood: String,
        fullAddress: String,
        phoneNumber: String?,
        websiteOrPublicContact: String?,
        description: String,
        province: String = "تهران",
        city: String = "تهران",
        verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED,
    ): Result<BusinessProfile> {
        val cleanName = name.trim()
        val cleanHood = neighborhood.trim()
        val cleanAddress = fullAddress.trim()
        if (cleanName.isBlank() || cleanHood.isBlank() || cleanAddress.isBlank()) {
            return Result.failure(IllegalArgumentException("Business name, neighborhood, and address are required."))
        }
        val signature = DirectorySerializer.normalizeSignature(cleanName, cleanHood, phoneNumber)
        val existing = db.businessDao().getBySignature(signature)
        if (existing != null) {
            return Result.failure(IllegalStateException("Duplicate business record detected for '$cleanName' in '$cleanHood'."))
        }

        val now = System.currentTimeMillis()
        val profile = BusinessProfile(
            id = "biz-${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            category = category,
            province = province.trim().ifBlank { "تهران" },
            city = city.trim().ifBlank { "تهران" },
            neighborhood = cleanHood,
            fullAddress = cleanAddress,
            phoneNumber = phoneNumber?.trim()?.takeIf { it.isNotBlank() },
            websiteOrPublicContact = websiteOrPublicContact?.trim()?.takeIf { it.isNotBlank() },
            description = description.trim(),
            verificationStatus = verificationStatus,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        db.businessDao().insert(profile.toEntity(signature))
        recordAudit("Visitor/Owner", "FC_BUSINESS_CREATED", profile.id, "SUCCESS")
        return Result.success(profile)
    }

    suspend fun updateBusinessProfile(updated: BusinessProfile): Result<BusinessProfile> {
        val existing = db.businessDao().getById(updated.id)
            ?: return Result.failure(IllegalArgumentException("Business not found: ${updated.id}"))

        val newSig = DirectorySerializer.normalizeSignature(
            updated.name,
            updated.neighborhood,
            updated.phoneNumber,
        )
        val conflict = db.businessDao().getBySignature(newSig)
        if (conflict != null && conflict.id != updated.id) {
            return Result.failure(IllegalStateException("Another business already uses this name/neighborhood/phone signature."))
        }

        val saved = updated.copy(
            logoPhotoId = updated.logoPhotoId?.takeIf { photoBelongsToBusiness(it, updated.id) },
            coverPhotoId = updated.coverPhotoId?.takeIf { photoBelongsToBusiness(it, updated.id) },
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.businessDao().insert(saved.toEntity(newSig))
        if (existing.subscriptionPlan != saved.subscriptionPlan.name) {
            recordAudit("Owner", "FC_PLAN_UPDATED", "${saved.id}:${saved.subscriptionPlan.name}", "SUCCESS")
        } else {
            recordAudit("Visitor/Owner", "FC_BUSINESS_UPDATED", saved.id, "SUCCESS")
        }
        return Result.success(saved)
    }

    suspend fun importDirectoryCsv(csvContent: String): DirectoryImportResult {
        val (rows, invalid) = DirectorySerializer.parseCsv(csvContent)
        return persistImportedRows(rows, invalid, "CSV")
    }

    suspend fun importDirectoryJson(jsonContent: String): DirectoryImportResult {
        val (rows, invalid) = DirectorySerializer.parseJson(jsonContent)
        return persistImportedRows(rows, invalid, "JSON")
    }

    private suspend fun persistImportedRows(
        rows: List<DirectorySerializer.ParsedBusinessRow>,
        invalidCount: Int,
        formatLabel: String,
    ): DirectoryImportResult {
        var imported = 0
        var duplicates = 0
        val batchSignatures = mutableSetOf<String>()

        for (row in rows) {
            if (!batchSignatures.add(row.signature)) {
                duplicates++
                continue
            }
            val insertedRowId = db.businessDao().insertIfAbsent(row.profile.toEntity(row.signature))
            if (insertedRowId == -1L) {
                duplicates++
            } else {
                imported++
            }
        }
        recordAudit("DirectoryImport", "FC_IMPORT_$formatLabel", "imported=$imported,dup=$duplicates", "SUCCESS")
        return DirectoryImportResult(
            importedCount = imported,
            duplicateSkippedCount = duplicates,
            invalidRowCount = invalidCount,
        )
    }

    suspend fun recordVisitorVisit(
        businessId: String,
        visitorId: String,
        visitorName: String,
        visitStatus: VisitorSalesStatus,
        contactPersonName: String,
        contactPhone: String,
        meetingNotes: String,
        followUpEpochMs: Long?,
        recommendedPlan: SubscriptionPlan,
    ): Result<VisitorVisitRecord> {
        val business = db.businessDao().getById(businessId)
            ?: return Result.failure(IllegalArgumentException("Business not found."))

        val now = System.currentTimeMillis()
        val visit = VisitorVisitRecord(
            id = "vst-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            visitorId = visitorId.ifBlank { "visitor-local" },
            visitorName = visitorName.ifBlank { "Field Visitor" },
            visitStatus = visitStatus,
            contactPersonName = contactPersonName.trim(),
            contactPhone = contactPhone.trim(),
            meetingNotes = meetingNotes.trim(),
            followUpEpochMs = followUpEpochMs,
            recommendedPlan = recommendedPlan,
            syncStatus = SyncStatus.QUEUED_SYNC,
            visitedAtEpochMs = now,
        )
        db.visitorVisitDao().insert(visit.toEntity())

        val newVerification = if (visitStatus != VisitorSalesStatus.NEW && business.verificationStatus == VerificationStatus.UNVERIFIED.name) {
            VerificationStatus.FIELD_VERIFIED.name
        } else {
            business.verificationStatus
        }

        db.businessDao().insert(
            business.copy(
                visitorStatus = visitStatus.name,
                verificationStatus = newVerification,
                ownerName = contactPersonName.trim().ifBlank { business.ownerName },
                ownerPhone = contactPhone.trim().ifBlank { business.ownerPhone },
                visitorNotes = meetingNotes.trim().ifBlank { business.visitorNotes },
                updatedAtEpochMs = now,
            )
        )
        recordAudit(visit.visitorName, "FC_VISITOR_VISIT_${visitStatus.name}", businessId, "SUCCESS")
        return Result.success(visit)
    }

    fun createCameraCaptureTarget() = mediaStorage.createTempCameraCaptureTarget()

    suspend fun saveCameraPhotoFile(
        businessId: String,
        category: PhotoCategory,
        tempFile: File,
        caption: String = "",
    ): Result<BusinessPhoto> {
        val business = db.businessDao().getById(businessId)
            ?: return Result.failure(IllegalArgumentException("Selected business not found."))

        val savedPathResult = mediaStorage.saveFromTempFile(businessId, category, tempFile)
        return savedPathResult.map { path ->
            persistBusinessPhoto(business, category, path, caption)
        }
    }

    suspend fun savePickedPhotoUri(
        businessId: String,
        category: PhotoCategory,
        uri: Uri,
        caption: String = "",
    ): Result<BusinessPhoto> {
        val business = db.businessDao().getById(businessId)
            ?: return Result.failure(IllegalArgumentException("Selected business not found."))

        val savedPathResult = mediaStorage.saveFromUri(businessId, category, uri)
        return savedPathResult.map { path ->
            persistBusinessPhoto(business, category, path, caption)
        }
    }

    private suspend fun persistBusinessPhoto(
        business: BusinessEntity,
        category: PhotoCategory,
        localFilePath: String,
        caption: String,
    ): BusinessPhoto {
        val now = System.currentTimeMillis()
        val photo = BusinessPhoto(
            id = "pho-${UUID.randomUUID().toString().take(8)}",
            businessId = business.id,
            category = category,
            localFilePath = localFilePath,
            caption = caption.trim(),
            syncStatus = SyncStatus.QUEUED_SYNC,
            createdAtEpochMs = now,
        )
        db.businessPhotoDao().insert(photo.toEntity())

        // Automatically promote first EXTERIOR/ENTRANCE to cover if unset
        if (business.coverPhotoId == null && (category == PhotoCategory.EXTERIOR || category == PhotoCategory.ENTRANCE)) {
            db.businessDao().insert(business.copy(coverPhotoId = photo.id, updatedAtEpochMs = now))
        }
        recordAudit("CameraCapture", "FC_PHOTO_SAVED_${category.name}", business.id, "SUCCESS")
        return photo
    }

    suspend fun deletePhoto(businessId: String, photoId: String): Boolean {
        val photo = db.businessPhotoDao().getById(photoId) ?: return false
        if (photo.businessId != businessId) return false

        val deletedRows = db.businessPhotoDao().deleteById(photoId, businessId)
        if (deletedRows > 0) {
            mediaStorage.deleteLocalFile(photo.localFilePath)
            val business = db.businessDao().getById(businessId)
            if (business != null && (business.coverPhotoId == photoId || business.logoPhotoId == photoId)) {
                db.businessDao().insert(
                    business.copy(
                        coverPhotoId = if (business.coverPhotoId == photoId) null else business.coverPhotoId,
                        logoPhotoId = if (business.logoPhotoId == photoId) null else business.logoPhotoId,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            }
            recordAudit("MediaGallery", "FC_PHOTO_DELETED", "$businessId:$photoId", "SUCCESS")
            return true
        }
        return false
    }

    suspend fun setBusinessCoverOrLogo(businessId: String, photoId: String, asLogo: Boolean): Result<Unit> {
        val photo = db.businessPhotoDao().getById(photoId)
            ?: return Result.failure(IllegalArgumentException("Photo not found"))
        if (photo.businessId != businessId) {
            return Result.failure(SecurityException("Cross-business photo assignment blocked."))
        }
        val business = db.businessDao().getById(businessId)
            ?: return Result.failure(IllegalArgumentException("Business not found"))
        db.businessDao().insert(
            if (asLogo) {
                business.copy(logoPhotoId = photoId, updatedAtEpochMs = System.currentTimeMillis())
            } else {
                business.copy(coverPhotoId = photoId, updatedAtEpochMs = System.currentTimeMillis())
            }
        )
        return Result.success(Unit)
    }

    suspend fun saveCustomer(
        businessId: String,
        fullName: String,
        phone: String,
        notes: String,
        tags: List<String> = emptyList(),
        followUpAtEpochMs: Long? = null,
    ): Result<SalonCustomer> {
        if (fullName.isBlank()) return Result.failure(IllegalArgumentException("Customer name required"))
        val now = System.currentTimeMillis()
        val customer = SalonCustomer(
            id = "cus-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            fullName = fullName.trim(),
            phone = phone.trim(),
            notes = notes.trim(),
            tags = tags.map { it.trim() }.filter { it.isNotBlank() },
            lastVisitEpochMs = null,
            followUpAtEpochMs = followUpAtEpochMs,
            createdAtEpochMs = now,
        )
        db.salonCustomerDao().insert(customer.toEntity())
        return Result.success(customer)
    }

    suspend fun saveService(
        businessId: String,
        categoryName: String,
        title: String,
        durationMinutes: Int,
        priceToman: Long,
        isAvailable: Boolean = true,
    ): Result<SalonService> {
        if (title.isBlank() || durationMinutes <= 0 || priceToman < 0) {
            return Result.failure(IllegalArgumentException("Valid service title, duration (>0), and price (>=0) required."))
        }
        val service = SalonService(
            id = "srv-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            categoryName = categoryName.trim().ifBlank { "عمومی" },
            title = title.trim(),
            durationMinutes = durationMinutes,
            priceToman = priceToman,
            isAvailable = isAvailable,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.salonServiceDao().insert(service.toEntity())
        return Result.success(service)
    }

    suspend fun saveStaff(
        businessId: String,
        fullName: String,
        roleTitle: String,
        scheduleSummary: String,
        commissionPercent: Double,
        assignedServiceIds: List<String> = emptyList(),
    ): Result<SalonStaff> {
        if (fullName.isBlank() || commissionPercent !in 0.0..100.0) {
            return Result.failure(IllegalArgumentException("Staff name and commission (0..100%) required."))
        }
        val staff = SalonStaff(
            id = "stf-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            fullName = fullName.trim(),
            roleTitle = roleTitle.trim().ifBlank { "استایلیست" },
            scheduleSummary = scheduleSummary.trim().ifBlank { "۱۰:۰۰ تا ۲۰:۰۰" },
            assignedServiceIds = assignedServiceIds,
            commissionPercent = commissionPercent,
            isActive = true,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.salonStaffDao().insert(staff.toEntity())
        return Result.success(staff)
    }

    suspend fun scheduleAppointment(
        businessId: String,
        customerId: String,
        customerName: String,
        staffId: String,
        staffName: String,
        serviceId: String,
        serviceTitle: String,
        startEpochMs: Long,
        durationMinutes: Int,
        priceToman: Long,
        notes: String = "",
    ): Result<SalonAppointment> {
        if (durationMinutes <= 0) {
            return Result.failure(IllegalArgumentException("Appointment duration must be positive."))
        }
        val endEpochMs = startEpochMs + durationMinutes * 60_000L
        val conflicts = db.salonAppointmentDao().countOverlappingForStaff(
            businessId = businessId,
            staffId = staffId,
            startEpochMs = startEpochMs,
            endEpochMs = endEpochMs,
        )
        if (conflicts > 0) {
            return Result.failure(IllegalStateException("Staff schedule conflict: another appointment overlaps this time slot."))
        }

        val appt = SalonAppointment(
            id = "apt-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            customerId = customerId,
            customerName = customerName.trim(),
            staffId = staffId,
            staffName = staffName.trim(),
            serviceId = serviceId,
            serviceTitle = serviceTitle.trim(),
            startEpochMs = startEpochMs,
            endEpochMs = endEpochMs,
            priceToman = priceToman,
            status = AppointmentStatus.SCHEDULED,
            notes = notes.trim(),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.salonAppointmentDao().insert(appt.toEntity())
        return Result.success(appt)
    }

    suspend fun completeAppointmentAndComputeCommission(
        appointmentId: String,
        staffCommissionPercent: Double,
    ): Result<CommissionSettlement?> {
        val appt = db.salonAppointmentDao().getById(appointmentId)
            ?: return Result.failure(IllegalArgumentException("Appointment not found."))
        val now = System.currentTimeMillis()
        db.salonAppointmentDao().insert(appt.copy(status = AppointmentStatus.COMPLETED.name, updatedAtEpochMs = now))

        val existingSettlement = db.commissionSettlementDao().getByAppointmentId(appointmentId)
        if (existingSettlement != null) {
            return Result.success(existingSettlement.toModel())
        }

        val clampedPct = staffCommissionPercent.coerceIn(0.0, 100.0)
        val commissionAmount = (appt.priceToman * (clampedPct / 100.0)).roundToLong()
        val settlement = CommissionSettlement(
            id = "stl-${UUID.randomUUID().toString().take(8)}",
            businessId = appt.businessId,
            staffId = appt.staffId,
            staffName = appt.staffName,
            appointmentId = appt.id,
            grossAmountToman = appt.priceToman,
            commissionPercent = clampedPct,
            commissionAmountToman = commissionAmount,
            status = SettlementStatus.UNPAID,
            settledAtEpochMs = null,
            note = appt.serviceTitle,
            createdAtEpochMs = now,
        )
        db.commissionSettlementDao().insert(settlement.toEntity())
        return Result.success(settlement)
    }

    suspend fun cancelAppointment(appointmentId: String) {
        val appt = db.salonAppointmentDao().getById(appointmentId) ?: return
        db.salonAppointmentDao().insert(
            appt.copy(status = AppointmentStatus.CANCELLED.name, updatedAtEpochMs = System.currentTimeMillis())
        )
    }

    suspend fun markSettlementPaid(settlement: CommissionSettlement, note: String = "") {
        db.commissionSettlementDao().insert(
            settlement.copy(
                status = SettlementStatus.SETTLED,
                settledAtEpochMs = System.currentTimeMillis(),
                note = note.ifBlank { settlement.note },
            ).toEntity()
        )
    }

    suspend fun recordCrmInteraction(
        businessId: String,
        customerId: String,
        channel: String,
        summary: String,
        followUpEpochMs: Long? = null,
    ): Result<CrmInteraction> {
        if (summary.isBlank()) return Result.failure(IllegalArgumentException("Interaction summary required."))
        val item = CrmInteraction(
            id = "crm-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            customerId = customerId,
            channel = channel.trim().ifBlank { "تلفن / حضوری" },
            summary = summary.trim(),
            followUpEpochMs = followUpEpochMs,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        db.crmInteractionDao().insert(item.toEntity())
        return Result.success(item)
    }

    suspend fun submitOwnershipRequest(
        businessId: String,
        applicantName: String,
        applicantPhone: String,
    ): Result<OwnershipRequest> {
        if (applicantName.isBlank() || applicantPhone.isBlank()) {
            return Result.failure(IllegalArgumentException("Owner name and phone required."))
        }
        val now = System.currentTimeMillis()
        val req = OwnershipRequest(
            id = "own-${UUID.randomUUID().toString().take(8)}",
            businessId = businessId,
            applicantName = applicantName.trim(),
            applicantPhone = applicantPhone.trim(),
            status = OwnershipRequestStatus.PENDING,
            reviewerNote = "در انتظار بررسی و احراز هویت مالکیت",
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        db.ownershipRequestDao().insert(req.toEntity())
        db.businessDao().getById(businessId)?.let { biz ->
            db.businessDao().insert(
                biz.copy(
                    ownerStatus = OwnerStatus.CLAIM_PENDING.name,
                    ownerName = applicantName.trim(),
                    ownerPhone = applicantPhone.trim(),
                    updatedAtEpochMs = now,
                )
            )
        }
        recordAudit(applicantName, "FC_OWNERSHIP_CLAIM_SUBMITTED", businessId, "PENDING")
        return Result.success(req)
    }

    suspend fun resolveOwnershipRequest(request: OwnershipRequest, approved: Boolean, reviewerNote: String) {
        val now = System.currentTimeMillis()
        val newStatus = if (approved) OwnershipRequestStatus.APPROVED else OwnershipRequestStatus.REJECTED
        db.ownershipRequestDao().insert(
            request.copy(
                status = newStatus,
                reviewerNote = reviewerNote.ifBlank { newStatus.labelFa },
                updatedAtEpochMs = now,
            ).toEntity()
        )
        db.businessDao().getById(request.businessId)?.let { biz ->
            db.businessDao().insert(
                biz.copy(
                    ownerStatus = if (approved) OwnerStatus.OWNER_APPROVED.name else OwnerStatus.UNCLAIMED.name,
                    verificationStatus = if (approved) VerificationStatus.OWNER_VERIFIED.name else biz.verificationStatus,
                    updatedAtEpochMs = now,
                )
            )
        }
        recordAudit("Governance", "FC_OWNERSHIP_${newStatus.name}", request.businessId, "SUCCESS")
    }

    private suspend fun photoBelongsToBusiness(photoId: String, businessId: String): Boolean {
        val photo = db.businessPhotoDao().getById(photoId) ?: return false
        return photo.businessId == businessId
    }

    private suspend fun recordAudit(actor: String, action: String, target: String, outcome: String) {
        db.auditLogDao().insert(
            AuditLogEntity(
                id = "aud-${UUID.randomUUID().toString().take(8)}",
                actor = actor,
                action = action,
                target = target,
                outcome = outcome,
                timestampEpochMs = System.currentTimeMillis(),
            )
        )
    }
}

private fun BusinessEntity.toModel() = BusinessProfile(
    id = id,
    name = name,
    category = runCatching { BusinessCategory.valueOf(category) }.getOrDefault(BusinessCategory.OTHER_APPOINTMENT),
    province = province,
    city = city,
    neighborhood = neighborhood,
    fullAddress = fullAddress,
    phoneNumber = phoneNumber,
    websiteOrPublicContact = websiteOrPublicContact,
    logoPhotoId = logoPhotoId,
    coverPhotoId = coverPhotoId,
    primaryColorHex = primaryColorHex,
    accentColorHex = accentColorHex,
    description = description,
    verificationStatus = runCatching { VerificationStatus.valueOf(verificationStatus) }.getOrDefault(VerificationStatus.UNVERIFIED),
    visitorNotes = visitorNotes,
    ownerStatus = runCatching { OwnerStatus.valueOf(ownerStatus) }.getOrDefault(OwnerStatus.UNCLAIMED),
    ownerName = ownerName,
    ownerPhone = ownerPhone,
    visitorStatus = runCatching { VisitorSalesStatus.valueOf(visitorStatus) }.getOrDefault(VisitorSalesStatus.NEW),
    subscriptionPlan = runCatching { SubscriptionPlan.valueOf(subscriptionPlan) }.getOrDefault(SubscriptionPlan.FREE_DEMO),
    isDirectorySeed = isDirectorySeed,
    syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.LOCAL_ONLY),
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun BusinessProfile.toEntity(signature: String) = BusinessEntity(
    id = id,
    name = name,
    normalizedSignature = signature,
    category = category.name,
    province = province,
    city = city,
    neighborhood = neighborhood,
    fullAddress = fullAddress,
    phoneNumber = phoneNumber,
    websiteOrPublicContact = websiteOrPublicContact,
    logoPhotoId = logoPhotoId,
    coverPhotoId = coverPhotoId,
    primaryColorHex = primaryColorHex,
    accentColorHex = accentColorHex,
    description = description,
    verificationStatus = verificationStatus.name,
    visitorNotes = visitorNotes,
    ownerStatus = ownerStatus.name,
    ownerName = ownerName,
    ownerPhone = ownerPhone,
    visitorStatus = visitorStatus.name,
    subscriptionPlan = subscriptionPlan.name,
    isDirectorySeed = isDirectorySeed,
    syncStatus = syncStatus.name,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun BusinessPhotoEntity.toModel() = BusinessPhoto(
    id = id,
    businessId = businessId,
    category = runCatching { PhotoCategory.valueOf(category) }.getOrDefault(PhotoCategory.OTHER),
    localFilePath = localFilePath,
    caption = caption,
    syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.LOCAL_ONLY),
    createdAtEpochMs = createdAtEpochMs,
)

private fun BusinessPhoto.toEntity() = BusinessPhotoEntity(
    id = id,
    businessId = businessId,
    category = category.name,
    localFilePath = localFilePath,
    caption = caption,
    syncStatus = syncStatus.name,
    createdAtEpochMs = createdAtEpochMs,
)

private fun VisitorVisitEntity.toModel() = VisitorVisitRecord(
    id = id,
    businessId = businessId,
    visitorId = visitorId,
    visitorName = visitorName,
    visitStatus = runCatching { VisitorSalesStatus.valueOf(visitStatus) }.getOrDefault(VisitorSalesStatus.NEW),
    contactPersonName = contactPersonName,
    contactPhone = contactPhone,
    meetingNotes = meetingNotes,
    followUpEpochMs = followUpEpochMs,
    recommendedPlan = runCatching { SubscriptionPlan.valueOf(recommendedPlan) }.getOrDefault(SubscriptionPlan.FREE_DEMO),
    syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.LOCAL_ONLY),
    visitedAtEpochMs = visitedAtEpochMs,
)

private fun VisitorVisitRecord.toEntity() = VisitorVisitEntity(
    id = id,
    businessId = businessId,
    visitorId = visitorId,
    visitorName = visitorName,
    visitStatus = visitStatus.name,
    contactPersonName = contactPersonName,
    contactPhone = contactPhone,
    meetingNotes = meetingNotes,
    followUpEpochMs = followUpEpochMs,
    recommendedPlan = recommendedPlan.name,
    syncStatus = syncStatus.name,
    visitedAtEpochMs = visitedAtEpochMs,
)

private fun SalonCustomerEntity.toModel() = SalonCustomer(
    id = id,
    businessId = businessId,
    fullName = fullName,
    phone = phone,
    notes = notes,
    tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
    lastVisitEpochMs = lastVisitEpochMs,
    followUpAtEpochMs = followUpAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
)

private fun SalonCustomer.toEntity() = SalonCustomerEntity(
    id = id,
    businessId = businessId,
    fullName = fullName,
    phone = phone,
    notes = notes,
    tagsCsv = tags.joinToString(","),
    lastVisitEpochMs = lastVisitEpochMs,
    followUpAtEpochMs = followUpAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
)

private fun SalonServiceEntity.toModel() = SalonService(
    id = id,
    businessId = businessId,
    categoryName = categoryName,
    title = title,
    durationMinutes = durationMinutes,
    priceToman = priceToman,
    isAvailable = isAvailable,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun SalonService.toEntity() = SalonServiceEntity(
    id = id,
    businessId = businessId,
    categoryName = categoryName,
    title = title,
    durationMinutes = durationMinutes,
    priceToman = priceToman,
    isAvailable = isAvailable,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun SalonStaffEntity.toModel() = SalonStaff(
    id = id,
    businessId = businessId,
    fullName = fullName,
    roleTitle = roleTitle,
    scheduleSummary = scheduleSummary,
    assignedServiceIds = assignedServiceIdsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
    commissionPercent = commissionPercent,
    isActive = isActive,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun SalonStaff.toEntity() = SalonStaffEntity(
    id = id,
    businessId = businessId,
    fullName = fullName,
    roleTitle = roleTitle,
    scheduleSummary = scheduleSummary,
    assignedServiceIdsCsv = assignedServiceIds.joinToString(","),
    commissionPercent = commissionPercent,
    isActive = isActive,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun SalonAppointmentEntity.toModel() = SalonAppointment(
    id = id,
    businessId = businessId,
    customerId = customerId,
    customerName = customerName,
    staffId = staffId,
    staffName = staffName,
    serviceId = serviceId,
    serviceTitle = serviceTitle,
    startEpochMs = startEpochMs,
    endEpochMs = endEpochMs,
    priceToman = priceToman,
    status = runCatching { AppointmentStatus.valueOf(status) }.getOrDefault(AppointmentStatus.SCHEDULED),
    notes = notes,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun SalonAppointment.toEntity() = SalonAppointmentEntity(
    id = id,
    businessId = businessId,
    customerId = customerId,
    customerName = customerName,
    staffId = staffId,
    staffName = staffName,
    serviceId = serviceId,
    serviceTitle = serviceTitle,
    startEpochMs = startEpochMs,
    endEpochMs = endEpochMs,
    priceToman = priceToman,
    status = status.name,
    notes = notes,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun CommissionSettlementEntity.toModel() = CommissionSettlement(
    id = id,
    businessId = businessId,
    staffId = staffId,
    staffName = staffName,
    appointmentId = appointmentId,
    grossAmountToman = grossAmountToman,
    commissionPercent = commissionPercent,
    commissionAmountToman = commissionAmountToman,
    status = runCatching { SettlementStatus.valueOf(status) }.getOrDefault(SettlementStatus.UNPAID),
    settledAtEpochMs = settledAtEpochMs,
    note = note,
    createdAtEpochMs = createdAtEpochMs,
)

private fun CommissionSettlement.toEntity() = CommissionSettlementEntity(
    id = id,
    businessId = businessId,
    staffId = staffId,
    staffName = staffName,
    appointmentId = appointmentId,
    grossAmountToman = grossAmountToman,
    commissionPercent = commissionPercent,
    commissionAmountToman = commissionAmountToman,
    status = status.name,
    settledAtEpochMs = settledAtEpochMs,
    note = note,
    createdAtEpochMs = createdAtEpochMs,
)

private fun CrmInteractionEntity.toModel() = CrmInteraction(
    id = id,
    businessId = businessId,
    customerId = customerId,
    channel = channel,
    summary = summary,
    followUpEpochMs = followUpEpochMs,
    createdAtEpochMs = createdAtEpochMs,
)

private fun CrmInteraction.toEntity() = CrmInteractionEntity(
    id = id,
    businessId = businessId,
    customerId = customerId,
    channel = channel,
    summary = summary,
    followUpEpochMs = followUpEpochMs,
    createdAtEpochMs = createdAtEpochMs,
)

private fun OwnershipRequestEntity.toModel() = OwnershipRequest(
    id = id,
    businessId = businessId,
    applicantName = applicantName,
    applicantPhone = applicantPhone,
    status = runCatching { OwnershipRequestStatus.valueOf(status) }.getOrDefault(OwnershipRequestStatus.PENDING),
    reviewerNote = reviewerNote,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

private fun OwnershipRequest.toEntity() = OwnershipRequestEntity(
    id = id,
    businessId = businessId,
    applicantName = applicantName,
    applicantPhone = applicantPhone,
    status = status.name,
    reviewerNote = reviewerNote,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)
