package com.example.afrina.facecard.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "fc_businesses",
    indices = [
        Index(value = ["normalizedSignature"], unique = true),
        Index(value = ["category"]),
        Index(value = ["neighborhood"]),
    ],
)
data class BusinessEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedSignature: String,
    val category: String,
    val province: String,
    val city: String,
    val neighborhood: String,
    val fullAddress: String,
    val phoneNumber: String?,
    val websiteOrPublicContact: String?,
    val logoPhotoId: String?,
    val coverPhotoId: String?,
    val primaryColorHex: String,
    val accentColorHex: String,
    val description: String,
    val verificationStatus: String,
    val visitorNotes: String,
    val ownerStatus: String,
    val ownerName: String?,
    val ownerPhone: String?,
    val visitorStatus: String,
    val subscriptionPlan: String,
    val isDirectorySeed: Boolean,
    val syncStatus: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "fc_business_photos",
    indices = [Index(value = ["businessId"])],
)
data class BusinessPhotoEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val category: String,
    val localFilePath: String,
    val caption: String,
    val syncStatus: String,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "fc_visitor_visits",
    indices = [Index(value = ["businessId"])],
)
data class VisitorVisitEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val visitorId: String,
    val visitorName: String,
    val visitStatus: String,
    val contactPersonName: String,
    val contactPhone: String,
    val meetingNotes: String,
    val followUpEpochMs: Long?,
    val recommendedPlan: String,
    val syncStatus: String,
    val visitedAtEpochMs: Long,
)

@Entity(
    tableName = "fc_customers",
    indices = [Index(value = ["businessId"])],
)
data class SalonCustomerEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val fullName: String,
    val phone: String,
    val notes: String,
    val tagsCsv: String,
    val lastVisitEpochMs: Long?,
    val followUpAtEpochMs: Long?,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "fc_services",
    indices = [Index(value = ["businessId"])],
)
data class SalonServiceEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val categoryName: String,
    val title: String,
    val durationMinutes: Int,
    val priceToman: Long,
    val isAvailable: Boolean,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "fc_staff",
    indices = [Index(value = ["businessId"])],
)
data class SalonStaffEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val fullName: String,
    val roleTitle: String,
    val scheduleSummary: String,
    val assignedServiceIdsCsv: String,
    val commissionPercent: Double,
    val isActive: Boolean,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "fc_appointments",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["staffId", "startEpochMs"]),
    ],
)
data class SalonAppointmentEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val customerId: String,
    val customerName: String,
    val staffId: String,
    val staffName: String,
    val serviceId: String,
    val serviceTitle: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val priceToman: Long,
    val status: String,
    val notes: String,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "fc_commission_settlements",
    indices = [Index(value = ["businessId"]), Index(value = ["staffId"])],
)
data class CommissionSettlementEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val staffId: String,
    val staffName: String,
    val appointmentId: String,
    val grossAmountToman: Long,
    val commissionPercent: Double,
    val commissionAmountToman: Long,
    val status: String,
    val settledAtEpochMs: Long?,
    val note: String,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "fc_crm_interactions",
    indices = [Index(value = ["businessId"]), Index(value = ["customerId"])],
)
data class CrmInteractionEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val customerId: String,
    val channel: String,
    val summary: String,
    val followUpEpochMs: Long?,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "fc_ownership_requests",
    indices = [Index(value = ["businessId"])],
)
data class OwnershipRequestEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val applicantName: String,
    val applicantPhone: String,
    val status: String,
    val reviewerNote: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)
