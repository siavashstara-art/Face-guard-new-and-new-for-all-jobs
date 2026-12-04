package com.example.afrina.facecard.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.afrina.core.domain.VaultCryptoManager
import com.example.afrina.facecard.core.security.CredentialInventoryProvider
import com.example.afrina.facecard.data.DirectorySerializer
import com.example.afrina.facecard.data.repository.FaceCardRepository
import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.BusinessPhoto
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.CommissionSettlement
import com.example.afrina.facecard.model.CredentialInventoryItem
import com.example.afrina.facecard.model.CrmInteraction
import com.example.afrina.facecard.model.OwnershipRequest
import com.example.afrina.facecard.model.PhotoCategory
import com.example.afrina.facecard.model.SalonAppointment
import com.example.afrina.facecard.model.SalonCustomer
import com.example.afrina.facecard.model.SalonService
import com.example.afrina.facecard.model.SalonStaff
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.model.VerificationStatus
import com.example.afrina.facecard.model.VisitorSalesStatus
import com.example.afrina.facecard.model.VisitorVisitRecord
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class FaceCardUiState(
    val selectedCategory: BusinessCategory = BusinessCategory.WOMENS_BEAUTY_SALON,
    val searchQuery: String = "",
    val neighborhoodQuery: String = "",
    val filterCategory: BusinessCategory? = null,
    val filteredBusinesses: List<BusinessProfile> = emptyList(),
    val allBusinesses: List<BusinessProfile> = emptyList(),
    val selectedBusiness: BusinessProfile? = null,
    val selectedBusinessPhotos: List<BusinessPhoto> = emptyList(),
    val selectedBusinessVisits: List<VisitorVisitRecord> = emptyList(),
    val allVisits: List<VisitorVisitRecord> = emptyList(),
    val customers: List<SalonCustomer> = emptyList(),
    val services: List<SalonService> = emptyList(),
    val staff: List<SalonStaff> = emptyList(),
    val appointments: List<SalonAppointment> = emptyList(),
    val settlements: List<CommissionSettlement> = emptyList(),
    val crmInteractions: List<CrmInteraction> = emptyList(),
    val ownershipRequests: List<OwnershipRequest> = emptyList(),
    val credentialInventory: List<CredentialInventoryItem> = emptyList(),
    val feedbackMessage: String? = null,
    val exportedDirectoryText: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FaceCardViewModel(
    private val repository: FaceCardRepository,
    private val vaultCryptoManager: VaultCryptoManager,
) : ViewModel() {

    private val selectedCategory = MutableStateFlow(BusinessCategory.WOMENS_BEAUTY_SALON)
    private val searchQuery = MutableStateFlow("")
    private val neighborhoodQuery = MutableStateFlow("")
    private val filterCategory = MutableStateFlow<BusinessCategory?>(null)
    private val selectedBusinessId = MutableStateFlow<String?>(null)
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val exportedDirectoryText = MutableStateFlow<String?>(null)

    private val allBusinessesFlow = repository.observeBusinesses()

    private val effectiveBusinessIdFlow = combine(
        selectedBusinessId,
        allBusinessesFlow,
    ) { explicitId, businesses ->
        when {
            explicitId != null && businesses.any { it.id == explicitId } -> explicitId
            else -> businesses.firstOrNull()?.id
        }
    }

    private val selectedBusinessFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.observeBusiness(id)
    }

    private val photosFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePhotosForBusiness(id)
    }

    private val visitsFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeVisitsForBusiness(id)
    }

    private val customersFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeCustomers(id)
    }

    private val servicesFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeServices(id)
    }

    private val staffFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeStaff(id)
    }

    private val appointmentsFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAppointments(id)
    }

    private val settlementsFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeSettlements(id)
    }

    private val crmFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeCrmInteractions(id)
    }

    private val ownershipFlow = effectiveBusinessIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeOwnershipRequests(id)
    }

    private val directorySliceFlow = combine(
        allBusinessesFlow,
        searchQuery,
        neighborhoodQuery,
        filterCategory,
        selectedCategory,
    ) { businesses, query, hood, filterCat, activeCategory ->
        val q = query.trim().lowercase()
        val h = hood.trim().lowercase()
        val filtered = businesses.filter { b ->
            val matchesName = q.isEmpty() || b.name.lowercase().contains(q) || b.fullAddress.lowercase().contains(q)
            val matchesHood = h.isEmpty() || b.neighborhood.lowercase().contains(h)
            val matchesCat = filterCat == null || b.category == filterCat
            matchesName && matchesHood && matchesCat
        }
        DirectorySlice(activeCategory, query, hood, filterCat, filtered, businesses)
    }

    private val businessOpsSliceFlow = combine(
        selectedBusinessFlow,
        photosFlow,
        visitsFlow,
        repository.observeAllVisits(),
        customersFlow,
    ) { business, photos, visits, allVisits, customers ->
        BusinessOpsSlice1(business, photos, visits, allVisits, customers)
    }

    private val businessOpsSlice2Flow = combine(
        servicesFlow,
        staffFlow,
        appointmentsFlow,
        settlementsFlow,
        crmFlow,
    ) { services, staff, appointments, settlements, crm ->
        BusinessOpsSlice2(services, staff, appointments, settlements, crm)
    }

    val uiState: StateFlow<FaceCardUiState> = combine(
        directorySliceFlow,
        businessOpsSliceFlow,
        businessOpsSlice2Flow,
        ownershipFlow,
        combine(feedbackMessage, exportedDirectoryText) { msg, exp -> msg to exp },
    ) { dir, ops1, ops2, ownership, uiFlags ->
        FaceCardUiState(
            selectedCategory = dir.activeCategory,
            searchQuery = dir.query,
            neighborhoodQuery = dir.hood,
            filterCategory = dir.filterCat,
            filteredBusinesses = dir.filtered,
            allBusinesses = dir.allBusinesses,
            selectedBusiness = ops1.business,
            selectedBusinessPhotos = ops1.photos,
            selectedBusinessVisits = ops1.visits,
            allVisits = ops1.allVisits,
            customers = ops1.customers,
            services = ops2.services,
            staff = ops2.staff,
            appointments = ops2.appointments,
            settlements = ops2.settlements,
            crmInteractions = ops2.crm,
            ownershipRequests = ownership,
            credentialInventory = CredentialInventoryProvider.inspectInventory(vaultCryptoManager),
            feedbackMessage = uiFlags.first,
            exportedDirectoryText = uiFlags.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FaceCardUiState(
            credentialInventory = CredentialInventoryProvider.inspectInventory(vaultCryptoManager)
        ),
    )

    fun selectCategory(category: BusinessCategory) {
        selectedCategory.value = category
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onNeighborhoodQueryChanged(hood: String) {
        neighborhoodQuery.value = hood
    }

    fun onFilterCategoryChanged(category: BusinessCategory?) {
        filterCategory.value = category
    }

    fun selectBusiness(businessId: String) {
        selectedBusinessId.value = businessId
        feedbackMessage.value = null
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    fun clearExportedDirectory() {
        exportedDirectoryText.value = null
    }

    fun createBusiness(
        name: String,
        category: BusinessCategory,
        neighborhood: String,
        fullAddress: String,
        phoneNumber: String?,
        website: String?,
        description: String,
    ) {
        viewModelScope.launch {
            repository.createBusiness(
                name = name,
                category = category,
                neighborhood = neighborhood,
                fullAddress = fullAddress,
                phoneNumber = phoneNumber,
                websiteOrPublicContact = website,
                description = description,
                verificationStatus = VerificationStatus.UNVERIFIED,
            ).onSuccess { created ->
                selectedBusinessId.value = created.id
                selectedCategory.value = created.category
                feedbackMessage.value = "کسب‌وکار '${created.name}' ثبت شد."
            }.onFailure { err ->
                feedbackMessage.value = err.message ?: "خطا در ثبت کسب‌وکار"
            }
        }
    }

    fun updateBusinessProfile(updated: BusinessProfile) {
        viewModelScope.launch {
            repository.updateBusinessProfile(updated)
                .onSuccess { feedbackMessage.value = "پروفایل '${it.name}' ذخیره شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun importCsv(csvContent: String) {
        viewModelScope.launch {
            val res = repository.importDirectoryCsv(csvContent)
            feedbackMessage.value =
                "ایمپورت CSV: ${res.importedCount} ثبت، ${res.duplicateSkippedCount} تکراری رد شد، ${res.invalidRowCount} نامعتبر."
        }
    }

    fun importJson(jsonContent: String) {
        viewModelScope.launch {
            val res = repository.importDirectoryJson(jsonContent)
            feedbackMessage.value =
                "ایمپورت JSON: ${res.importedCount} ثبت، ${res.duplicateSkippedCount} تکراری رد شد، ${res.invalidRowCount} نامعتبر."
        }
    }

    fun exportJson() {
        exportedDirectoryText.value = DirectorySerializer.exportJson(uiState.value.allBusinesses)
    }

    fun exportCsv() {
        exportedDirectoryText.value = DirectorySerializer.exportCsv(uiState.value.allBusinesses)
    }

    fun recordVisit(
        businessId: String,
        visitorName: String,
        visitStatus: VisitorSalesStatus,
        contactPersonName: String,
        contactPhone: String,
        meetingNotes: String,
        followUpDays: Int?,
        recommendedPlan: SubscriptionPlan,
    ) {
        viewModelScope.launch {
            val followUpEpoch = followUpDays?.takeIf { it > 0 }?.let {
                System.currentTimeMillis() + it * 86_400_000L
            }
            repository.recordVisitorVisit(
                businessId = businessId,
                visitorId = "visitor-primary",
                visitorName = visitorName,
                visitStatus = visitStatus,
                contactPersonName = contactPersonName,
                contactPhone = contactPhone,
                meetingNotes = meetingNotes,
                followUpEpochMs = followUpEpoch,
                recommendedPlan = recommendedPlan,
            ).onSuccess {
                feedbackMessage.value = "بازدید ویزیتور (${visitStatus.labelFa}) ثبت شد."
            }.onFailure {
                feedbackMessage.value = it.message
            }
        }
    }

    fun createCameraCaptureTarget(): Pair<File, Uri> = repository.createCameraCaptureTarget()

    fun saveCapturedPhotoFile(businessId: String, category: PhotoCategory, tempFile: File, caption: String) {
        viewModelScope.launch {
            repository.saveCameraPhotoFile(businessId, category, tempFile, caption)
                .onSuccess { feedbackMessage.value = "تصویر (${category.labelFa}) ذخیره شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun savePickedPhotoUri(businessId: String, category: PhotoCategory, uri: Uri, caption: String) {
        viewModelScope.launch {
            repository.savePickedPhotoUri(businessId, category, uri, caption)
                .onSuccess { feedbackMessage.value = "تصویر گالری (${category.labelFa}) ذخیره شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun deletePhoto(businessId: String, photoId: String) {
        viewModelScope.launch {
            if (repository.deletePhoto(businessId, photoId)) {
                feedbackMessage.value = "تصویر حذف شد."
            }
        }
    }

    fun setBusinessPhotoRole(businessId: String, photoId: String, asLogo: Boolean) {
        viewModelScope.launch {
            repository.setBusinessCoverOrLogo(businessId, photoId, asLogo)
                .onSuccess {
                    feedbackMessage.value = if (asLogo) "به‌عنوان لوگوی کسب‌وکار تنظیم شد." else "به‌عنوان کاور پروفایل تنظیم شد."
                }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun addCustomer(businessId: String, fullName: String, phone: String, notes: String, tagsCsv: String) {
        viewModelScope.launch {
            val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            repository.saveCustomer(businessId, fullName, phone, notes, tags)
                .onSuccess { feedbackMessage.value = "مشتری '${it.fullName}' ثبت شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun addService(businessId: String, categoryName: String, title: String, durationMin: Int, priceToman: Long) {
        viewModelScope.launch {
            repository.saveService(businessId, categoryName, title, durationMin, priceToman)
                .onSuccess { feedbackMessage.value = "خدمت '${it.title}' ذخیره شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun addStaff(businessId: String, fullName: String, roleTitle: String, schedule: String, commissionPct: Double) {
        viewModelScope.launch {
            val activePlan = uiState.value.selectedBusiness?.subscriptionPlan ?: SubscriptionPlan.FREE_DEMO
            if (uiState.value.staff.size >= activePlan.maxStaff) {
                feedbackMessage.value = "سقف پرسنل پلن ${activePlan.labelFa} (${activePlan.maxStaff} نفر) پر شده است."
                return@launch
            }
            repository.saveStaff(businessId, fullName, roleTitle, schedule, commissionPct)
                .onSuccess { feedbackMessage.value = "پرسنل '${it.fullName}' اضافه شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun scheduleAppointment(
        businessId: String,
        customer: SalonCustomer,
        staff: SalonStaff,
        service: SalonService,
        offsetMinutesFromNow: Int,
        notes: String,
    ) {
        viewModelScope.launch {
            val startMs = System.currentTimeMillis() + offsetMinutesFromNow * 60_000L
            repository.scheduleAppointment(
                businessId = businessId,
                customerId = customer.id,
                customerName = customer.fullName,
                staffId = staff.id,
                staffName = staff.fullName,
                serviceId = service.id,
                serviceTitle = service.title,
                startEpochMs = startMs,
                durationMinutes = service.durationMinutes,
                priceToman = service.priceToman,
                notes = notes,
            ).onSuccess {
                feedbackMessage.value = "نوبت '${service.title}' بدون تداخل ثبت شد."
            }.onFailure {
                feedbackMessage.value = it.message ?: "تداخل زمانی نوبت!"
            }
        }
    }

    fun completeAppointment(appointment: SalonAppointment) {
        viewModelScope.launch {
            val staffMember = uiState.value.staff.firstOrNull { it.id == appointment.staffId }
            val commissionPct = staffMember?.commissionPercent ?: 30.0
            repository.completeAppointmentAndComputeCommission(appointment.id, commissionPct)
                .onSuccess { settlement ->
                    feedbackMessage.value = if (settlement != null) {
                        "نوبت تکمیل شد و پورسانت ${settlement.commissionAmountToman} تومان ثبت گردید."
                    } else {
                        "نوبت تکمیل شد."
                    }
                }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun cancelAppointment(appointmentId: String) {
        viewModelScope.launch {
            repository.cancelAppointment(appointmentId)
            feedbackMessage.value = "نوبت لغو شد."
        }
    }

    fun markSettlementPaid(settlement: CommissionSettlement) {
        viewModelScope.launch {
            repository.markSettlementPaid(settlement, "ثبت تسویه دستی در دفتر سالن")
            feedbackMessage.value = "تسویه ${settlement.staffName} ثبت شد."
        }
    }

    fun addCrmInteraction(businessId: String, customerId: String, channel: String, summary: String, followUpDays: Int?) {
        viewModelScope.launch {
            val followUpMs = followUpDays?.takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 86_400_000L }
            repository.recordCrmInteraction(businessId, customerId, channel, summary, followUpMs)
                .onSuccess { feedbackMessage.value = "پیگیری CRM ثبت شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun submitOwnershipRequest(businessId: String, applicantName: String, applicantPhone: String) {
        viewModelScope.launch {
            repository.submitOwnershipRequest(businessId, applicantName, applicantPhone)
                .onSuccess { feedbackMessage.value = "درخواست احراز مالکیت ثبت شد." }
                .onFailure { feedbackMessage.value = it.message }
        }
    }

    fun resolveOwnershipRequest(request: OwnershipRequest, approved: Boolean) {
        viewModelScope.launch {
            repository.resolveOwnershipRequest(
                request = request,
                approved = approved,
                reviewerNote = if (approved) "تاییدشده توسط اپراتور" else "نیازمند مدارک تکمیلی",
            )
            feedbackMessage.value = if (approved) "مالکیت تایید شد." else "درخواست رد شد."
        }
    }

    fun updateSubscriptionPlan(business: BusinessProfile, plan: SubscriptionPlan) {
        updateBusinessProfile(business.copy(subscriptionPlan = plan))
    }

    private data class DirectorySlice(
        val activeCategory: BusinessCategory,
        val query: String,
        val hood: String,
        val filterCat: BusinessCategory?,
        val filtered: List<BusinessProfile>,
        val allBusinesses: List<BusinessProfile>,
    )

    private data class BusinessOpsSlice1(
        val business: BusinessProfile?,
        val photos: List<BusinessPhoto>,
        val visits: List<VisitorVisitRecord>,
        val allVisits: List<VisitorVisitRecord>,
        val customers: List<SalonCustomer>,
    )

    private data class BusinessOpsSlice2(
        val services: List<SalonService>,
        val staff: List<SalonStaff>,
        val appointments: List<SalonAppointment>,
        val settlements: List<CommissionSettlement>,
        val crm: List<CrmInteraction>,
    )
}
