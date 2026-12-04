package com.example.afrina.facecard.model

enum class BusinessCategory(
    val titleFa: String,
    val titleEn: String,
    val defaultServiceCategoriesFa: List<String>,
    val defaultServiceCategoriesEn: List<String>,
) {
    MENS_BARBERSHOP(
        titleFa = "پیرایش و آرایشگاه مردانه",
        titleEn = "Men's Barbershop",
        defaultServiceCategoriesFa = listOf("کوتاهی و استایل", "اصلاح ریش", "پاکسازی پوست", "داماد"),
        defaultServiceCategoriesEn = listOf("Haircut & Styling", "Beard Grooming", "Facial Care", "Groom Package"),
    ),
    WOMENS_BEAUTY_SALON(
        titleFa = "سالن زیبایی بانوان",
        titleEn = "Women's Beauty Salon",
        defaultServiceCategoriesFa = listOf("رنگ و لایت", "میکاپ", "ناخن و مانیکور", "کراتین و احیا"),
        defaultServiceCategoriesEn = listOf("Color & Balayage", "Makeup", "Nails & Manicure", "Hair Care"),
    ),
    BEAUTY_AESTHETIC_CLINIC(
        titleFa = "کلینیک زیبایی و پوست",
        titleEn = "Beauty & Aesthetic Clinic",
        defaultServiceCategoriesFa = listOf("مشاوره تخصصی", "پاکسازی و فیشال", "لیزر", "مراقبت پوست"),
        defaultServiceCategoriesEn = listOf("Consultation", "Medical Facial", "Laser Care", "Skin Therapy"),
    ),
    BRIDAL_WEDDING(
        titleFa = "مزون و خدمات عروس",
        titleEn = "Bridal & Wedding Studio",
        defaultServiceCategoriesFa = listOf("پکیج عروس", "شینیون و میکاپ VIP", "پرو لباس"),
        defaultServiceCategoriesEn = listOf("Bridal Package", "VIP Hair & Makeup", "Dress Fitting"),
    ),
    FASHION_BOUTIQUE(
        titleFa = "بوتیک مد و استایل",
        titleEn = "Fashion Boutique",
        defaultServiceCategoriesFa = listOf("مشاوره استایل", "سفارش دوخت", "پرو اختصاصی"),
        defaultServiceCategoriesEn = listOf("Style Consulting", "Custom Tailoring", "Private Fitting"),
    ),
    OTHER_APPOINTMENT(
        titleFa = "سایر کسب‌وکارهای نوبت‌محور",
        titleEn = "Other Appointment Business",
        defaultServiceCategoriesFa = listOf("مشاوره", "خدمت استاندارد", "خدمت ویژه"),
        defaultServiceCategoriesEn = listOf("Consultation", "Standard Service", "Premium Session"),
    ),
}

enum class VerificationStatus(val labelFa: String, val labelEn: String) {
    UNVERIFIED("ثبت اولیه (تاییدنشده)", "Unverified"),
    FIELD_VERIFIED("تایید میدانی ویزیتور", "Field Verified"),
    OWNER_VERIFIED("تاییدشده توسط مالک", "Owner Verified"),
    REJECTED("نیازمند اصلاح / رد شده", "Needs Correction"),
}

enum class OwnerStatus(val labelFa: String, val labelEn: String) {
    UNCLAIMED("بدون مالک ثبت‌شده", "Unclaimed"),
    CLAIM_PENDING("درخواست مالکیت در انتظار بررسی", "Claim Pending"),
    OWNER_APPROVED("مالک تاییدشده", "Owner Approved"),
    SUSPENDED("معلق", "Suspended"),
}

enum class VisitorSalesStatus(val labelFa: String, val labelEn: String) {
    NEW("جدید", "New"),
    CONTACTED("تماس برقرار شد", "Contacted"),
    VISITED("بازدید حضوری انجام شد", "Visited"),
    DEMO_PRESENTED("دمو ارائه شد", "Demo Presented"),
    INTERESTED("علاقه‌مند", "Interested"),
    NEGOTIATION("در حال مذاکره", "Negotiation"),
    CONVERTED("تبدیل به مشتری", "Converted"),
    NOT_INTERESTED("عدم تمایل", "Not Interested"),
}

enum class PhotoCategory(val labelFa: String, val labelEn: String) {
    EXTERIOR("نمای بیرونی", "Exterior"),
    INTERIOR("فضای داخلی", "Interior"),
    ENTRANCE("ورودی و تابلو", "Entrance & Signage"),
    EQUIPMENT("تجهیزات و دکوراسیون", "Equipment & Decor"),
    STAFF("پرسنل", "Staff"),
    OTHER("سایر", "Other"),
}

enum class SyncStatus {
    LOCAL_ONLY,
    QUEUED_SYNC,
    SYNCED,
}

enum class AppointmentStatus(val labelFa: String, val labelEn: String) {
    SCHEDULED("ثبت‌شده", "Scheduled"),
    COMPLETED("انجام‌شده", "Completed"),
    CANCELLED("لغوشده", "Cancelled"),
    NO_SHOW("عدم حضور", "No Show"),
}

enum class SettlementStatus(val labelFa: String, val labelEn: String) {
    UNPAID("تسویه‌نشده", "Unpaid"),
    SETTLED("تسویه‌شده", "Settled"),
}

enum class OwnershipRequestStatus(val labelFa: String, val labelEn: String) {
    PENDING("در انتظار تایید", "Pending"),
    APPROVED("تاییدشده", "Approved"),
    REJECTED("ردشده", "Rejected"),
}

enum class SubscriptionPlan(
    val labelFa: String,
    val labelEn: String,
    val maxStaff: Int,
    val maxGalleryPhotos: Int,
    val crmEnabled: Boolean,
    val commissionSettlementEnabled: Boolean,
    val customBrandingEnabled: Boolean,
    val multiBranchReady: Boolean,
) {
    FREE_DEMO(
        labelFa = "دموی رایگان",
        labelEn = "Free Demo",
        maxStaff = 2,
        maxGalleryPhotos = 6,
        crmEnabled = false,
        commissionSettlementEnabled = false,
        customBrandingEnabled = true,
        multiBranchReady = false,
    ),
    BASIC(
        labelFa = "پایه",
        labelEn = "Basic",
        maxStaff = 5,
        maxGalleryPhotos = 20,
        crmEnabled = true,
        commissionSettlementEnabled = false,
        customBrandingEnabled = true,
        multiBranchReady = false,
    ),
    PROFESSIONAL(
        labelFa = "حرفه‌ای",
        labelEn = "Professional",
        maxStaff = 15,
        maxGalleryPhotos = 60,
        crmEnabled = true,
        commissionSettlementEnabled = true,
        customBrandingEnabled = true,
        multiBranchReady = false,
    ),
    PREMIUM(
        labelFa = "پریمیوم",
        labelEn = "Premium",
        maxStaff = 100,
        maxGalleryPhotos = 500,
        crmEnabled = true,
        commissionSettlementEnabled = true,
        customBrandingEnabled = true,
        multiBranchReady = true,
    ),
}

data class BusinessProfile(
    val id: String,
    val name: String,
    val category: BusinessCategory,
    val province: String = "تهران",
    val city: String = "تهران",
    val neighborhood: String,
    val fullAddress: String,
    val phoneNumber: String? = null,
    val websiteOrPublicContact: String? = null,
    val logoPhotoId: String? = null,
    val coverPhotoId: String? = null,
    val primaryColorHex: String = "#F0BE42",
    val accentColorHex: String = "#0A090C",
    val description: String = "",
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED,
    val visitorNotes: String = "",
    val ownerStatus: OwnerStatus = OwnerStatus.UNCLAIMED,
    val ownerName: String? = null,
    val ownerPhone: String? = null,
    val visitorStatus: VisitorSalesStatus = VisitorSalesStatus.NEW,
    val subscriptionPlan: SubscriptionPlan = SubscriptionPlan.FREE_DEMO,
    val isDirectorySeed: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

data class BusinessPhoto(
    val id: String,
    val businessId: String,
    val category: PhotoCategory,
    val localFilePath: String,
    val caption: String,
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val createdAtEpochMs: Long,
)

data class VisitorVisitRecord(
    val id: String,
    val businessId: String,
    val visitorId: String,
    val visitorName: String,
    val visitStatus: VisitorSalesStatus,
    val contactPersonName: String,
    val contactPhone: String,
    val meetingNotes: String,
    val followUpEpochMs: Long?,
    val recommendedPlan: SubscriptionPlan,
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val visitedAtEpochMs: Long,
)

data class SalonCustomer(
    val id: String,
    val businessId: String,
    val fullName: String,
    val phone: String,
    val notes: String,
    val tags: List<String>,
    val lastVisitEpochMs: Long?,
    val followUpAtEpochMs: Long?,
    val createdAtEpochMs: Long,
)

data class SalonService(
    val id: String,
    val businessId: String,
    val categoryName: String,
    val title: String,
    val durationMinutes: Int,
    val priceToman: Long,
    val isAvailable: Boolean,
    val updatedAtEpochMs: Long,
)

data class SalonStaff(
    val id: String,
    val businessId: String,
    val fullName: String,
    val roleTitle: String,
    val scheduleSummary: String,
    val assignedServiceIds: List<String>,
    val commissionPercent: Double,
    val isActive: Boolean,
    val updatedAtEpochMs: Long,
)

data class SalonAppointment(
    val id: String,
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
    val status: AppointmentStatus,
    val notes: String,
    val updatedAtEpochMs: Long,
)

data class CommissionSettlement(
    val id: String,
    val businessId: String,
    val staffId: String,
    val staffName: String,
    val appointmentId: String,
    val grossAmountToman: Long,
    val commissionPercent: Double,
    val commissionAmountToman: Long,
    val status: SettlementStatus,
    val settledAtEpochMs: Long?,
    val note: String,
    val createdAtEpochMs: Long,
)

data class CrmInteraction(
    val id: String,
    val businessId: String,
    val customerId: String,
    val channel: String,
    val summary: String,
    val followUpEpochMs: Long?,
    val createdAtEpochMs: Long,
)

data class OwnershipRequest(
    val id: String,
    val businessId: String,
    val applicantName: String,
    val applicantPhone: String,
    val status: OwnershipRequestStatus,
    val reviewerNote: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

data class DirectoryImportResult(
    val importedCount: Int,
    val duplicateSkippedCount: Int,
    val invalidRowCount: Int,
)

data class CredentialInventoryItem(
    val serviceName: String,
    val purposeEn: String,
    val purposeFa: String,
    val required: Boolean,
    val configured: Boolean,
    val storageLocation: String,
    val ownerAuthRequired: Boolean,
    val appWorksWithoutIt: Boolean,
)
