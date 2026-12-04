package com.example.afrina.facecard.ui.operations

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.afrina.core.designsystem.AfrinaPalette
import com.example.afrina.core.designsystem.AfrinaSurfaceCard
import com.example.afrina.core.designsystem.MonoChip
import com.example.afrina.core.designsystem.SectionHeader
import com.example.afrina.core.designsystem.StatusPill
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.facecard.model.AppointmentStatus
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.CommissionSettlement
import com.example.afrina.facecard.model.OwnershipRequest
import com.example.afrina.facecard.model.SalonAppointment
import com.example.afrina.facecard.model.SalonCustomer
import com.example.afrina.facecard.model.SalonService
import com.example.afrina.facecard.model.SalonStaff
import com.example.afrina.facecard.model.SettlementStatus
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.ui.FaceCardUiState
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalonOperationsScreen(
    uiState: FaceCardUiState,
    onOpenDirectory: () -> Unit,
    onAddCustomer: (String, String, String, String, String) -> Unit,
    onAddService: (String, String, String, Int, Long) -> Unit,
    onAddStaff: (String, String, String, String, Double) -> Unit,
    onScheduleAppointment: (String, SalonCustomer, SalonStaff, SalonService, Int, String) -> Unit,
    onCompleteAppointment: (SalonAppointment) -> Unit,
    onCancelAppointment: (String) -> Unit,
    onMarkSettlementPaid: (CommissionSettlement) -> Unit,
    onAddCrmInteraction: (String, String, String, String, Int?) -> Unit,
    onSubmitOwnership: (String, String, String) -> Unit,
    onResolveOwnership: (OwnershipRequest, Boolean) -> Unit,
    onSelectPlan: (BusinessProfile, SubscriptionPlan) -> Unit,
    onUpdateBranding: (BusinessProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val biz = uiState.selectedBusiness
    var activeSubTab by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("salon_operations_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (biz == null) {
            item {
                AfrinaSurfaceCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    highlightColor = AfrinaPalette.OchreWarning,
                ) {
                    Text(
                        text = if (isFa) {
                            "برای مدیریت نوبت، مشتری، خدمات، پورسانت و پیش‌نمایش زنده ابتدا یک کسب‌وکار را انتخاب یا ثبت کنید."
                        } else {
                            "Select or create a business first to manage appointments, CRM, staff commissions, and live preview."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onOpenDirectory) {
                        Text(if (isFa) "انتخاب از دایرکتوری" else "Open Directory")
                    }
                }
            }
        } else {
            item {
                FlowRow(
                    modifier = Modifier.widthIn(max = 760.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val tabs = if (isFa) {
                        listOf("نوبت‌ها", "مشتریان و CRM", "خدمات و پورسانت", "پروفایل، مالک و پلن")
                    } else {
                        listOf("Appointments", "Customers & CRM", "Services & Commission", "Preview & Plans")
                    }
                    tabs.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = activeSubTab == idx,
                            onClick = { activeSubTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("ops_tab_$idx"),
                        )
                    }
                }
            }

            uiState.feedbackMessage?.let { msg ->
                item {
                    AfrinaSurfaceCard(
                        modifier = Modifier.widthIn(max = 760.dp),
                        highlightColor = MaterialTheme.colorScheme.secondary,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            when (activeSubTab) {
                0 -> {
                    item {
                        SectionHeader(
                            title = if (isFa) "رزرو و تقویم نوبت (ضد تداخل)" else "Appointments (Conflict-Protected)",
                            icon = Icons.Outlined.CalendarMonth,
                        )
                    }
                    item {
                        AppointmentFormCard(
                            business = biz,
                            customers = uiState.customers,
                            staff = uiState.staff,
                            services = uiState.services,
                            isFa = isFa,
                            onSchedule = onScheduleAppointment,
                        )
                    }
                    items(uiState.appointments, key = { it.id }) { apt ->
                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${apt.customerName} • ${apt.serviceTitle}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(
                                        text = "${apt.staffName} • ${apt.priceToman} Toman",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    label = if (isFa) apt.status.labelFa else apt.status.labelEn,
                                    color = when (apt.status) {
                                        AppointmentStatus.COMPLETED -> AfrinaPalette.SageHealthy
                                        AppointmentStatus.SCHEDULED -> MaterialTheme.colorScheme.primary
                                        AppointmentStatus.CANCELLED -> AfrinaPalette.RustAlert
                                        AppointmentStatus.NO_SHOW -> AfrinaPalette.OchreWarning
                                    },
                                )
                            }
                            if (apt.status == AppointmentStatus.SCHEDULED) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onCompleteAppointment(apt) }) {
                                        Text(if (isFa) "تکمیل و محاسبه پورسانت" else "Complete & Commission")
                                    }
                                    OutlinedButton(onClick = { onCancelAppointment(apt.id) }) {
                                        Text(if (isFa) "لغو" else "Cancel")
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        SectionHeader(
                            title = if (isFa) "پروفایل مشتریان و پیگیری CRM" else "Customers & CRM",
                            icon = Icons.Outlined.Groups,
                        )
                    }
                    item {
                        var custName by remember { mutableStateOf("") }
                        var custPhone by remember { mutableStateOf("") }
                        var custNotes by remember { mutableStateOf("") }
                        var custTags by remember { mutableStateOf("VIP") }

                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            OutlinedTextField(
                                value = custName,
                                onValueChange = { custName = it },
                                label = { Text(if (isFa) "نام مشتری *" else "Customer Name *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = custPhone,
                                onValueChange = { custPhone = it },
                                label = { Text(if (isFa) "شماره تماس" else "Phone") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = custNotes,
                                onValueChange = { custNotes = it },
                                label = { Text(if (isFa) "یادداشت مشتری" else "Notes") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = custTags,
                                onValueChange = { custTags = it },
                                label = { Text(if (isFa) "برچسب‌ها (با ویرگول)" else "Tags (CSV)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    onAddCustomer(biz.id, custName, custPhone, custNotes, custTags)
                                    custName = ""
                                    custPhone = ""
                                    custNotes = ""
                                },
                                enabled = custName.isNotBlank(),
                            ) {
                                Text(if (isFa) "افزودن مشتری" else "Save Customer")
                            }
                        }
                    }
                    items(uiState.customers, key = { it.id }) { cust ->
                        var crmNote by remember(cust.id) { mutableStateOf("") }
                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Text(
                                text = cust.fullName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            if (cust.phone.isNotBlank()) {
                                Text(cust.phone, style = MaterialTheme.typography.labelSmall)
                            }
                            if (cust.notes.isNotBlank()) {
                                Text(cust.notes, style = MaterialTheme.typography.bodySmall)
                            }
                            if (biz.subscriptionPlan.crmEnabled) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = crmNote,
                                        onValueChange = { crmNote = it },
                                        label = { Text(if (isFa) "ثبت تماس / پیگیری CRM" else "CRM follow-up note") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = {
                                            onAddCrmInteraction(biz.id, cust.id, "تماس", crmNote, 7)
                                            crmNote = ""
                                        },
                                        enabled = crmNote.isNotBlank(),
                                    ) {
                                        Text(if (isFa) "ثبت" else "Log")
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(6.dp))
                                MonoChip(text = if (isFa) "ماژول CRM از پلن پایه فعال می‌شود" else "CRM requires Basic+ Plan")
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        SectionHeader(
                            title = if (isFa) "خدمات، پرسنل و تسویه پورسانت" else "Services, Staff & Commissions",
                            icon = Icons.Outlined.AccountBalanceWallet,
                        )
                    }
                    item {
                        var srvCat by remember { mutableStateOf(biz.category.defaultServiceCategoriesFa.first()) }
                        var srvTitle by remember { mutableStateOf("") }
                        var srvDur by remember { mutableStateOf("45") }
                        var srvPrice by remember { mutableStateOf("450000") }

                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Text(
                                text = if (isFa) "افزودن خدمت" else "Add Service",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = srvTitle,
                                onValueChange = { srvTitle = it },
                                label = { Text(if (isFa) "نام خدمت *" else "Service Title *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = srvCat,
                                    onValueChange = { srvCat = it },
                                    label = { Text(if (isFa) "دسته" else "Category") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = srvDur,
                                    onValueChange = { srvDur = it.filter { c -> c.isDigit() } },
                                    label = { Text(if (isFa) "دقیقه" else "Min") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.7f),
                                )
                                OutlinedTextField(
                                    value = srvPrice,
                                    onValueChange = { srvPrice = it.filter { c -> c.isDigit() } },
                                    label = { Text(if (isFa) "قیمت (تومان)" else "Price") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    onAddService(
                                        biz.id,
                                        srvCat,
                                        srvTitle,
                                        srvDur.toIntOrNull() ?: 30,
                                        srvPrice.toLongOrNull() ?: 0L,
                                    )
                                    srvTitle = ""
                                },
                                enabled = srvTitle.isNotBlank(),
                            ) {
                                Text(if (isFa) "ذخیره خدمت" else "Save Service")
                            }
                        }
                    }
                    item {
                        var stName by remember { mutableStateOf("") }
                        var stRole by remember { mutableStateOf(if (isFa) "استایلیست" else "Stylist") }
                        var stSched by remember { mutableStateOf("۱۰:۰۰ تا ۲۰:۰۰") }
                        var stPct by remember { mutableStateOf("35") }

                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Text(
                                text = if (isFa) "افزودن پرسنل (سقف پلن: ${biz.subscriptionPlan.maxStaff} نفر)" else "Add Staff (Plan limit: ${biz.subscriptionPlan.maxStaff})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = stName,
                                onValueChange = { stName = it },
                                label = { Text(if (isFa) "نام پرسنل *" else "Staff Name *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = stRole,
                                    onValueChange = { stRole = it },
                                    label = { Text(if (isFa) "نقش" else "Role") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = stSched,
                                    onValueChange = { stSched = it },
                                    label = { Text(if (isFa) "شیفت" else "Schedule") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = stPct,
                                    onValueChange = { stPct = it.filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("%") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.6f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    onAddStaff(
                                        biz.id,
                                        stName,
                                        stRole,
                                        stSched,
                                        stPct.toDoubleOrNull() ?: 30.0,
                                    )
                                    stName = ""
                                },
                                enabled = stName.isNotBlank(),
                            ) {
                                Text(if (isFa) "افزودن پرسنل" else "Add Staff")
                            }
                        }
                    }
                    items(uiState.settlements, key = { it.id }) { stl ->
                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${stl.staffName} • ${stl.commissionAmountToman} Toman (${stl.commissionPercent}%)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(
                                        text = "${stl.note} • Gross: ${stl.grossAmountToman}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                StatusPill(
                                    label = if (isFa) stl.status.labelFa else stl.status.labelEn,
                                    color = if (stl.status == SettlementStatus.SETTLED) AfrinaPalette.SageHealthy else AfrinaPalette.OchreWarning,
                                )
                            }
                            if (stl.status == SettlementStatus.UNPAID) {
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { onMarkSettlementPaid(stl) }) {
                                    Text(if (isFa) "ثبت تسویه" else "Mark Settled")
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Live Customized Business Profile Preview (strictly isolated to biz.id!)
                    item {
                        SectionHeader(
                            title = if (isFa) "پیش‌نمایش زنده پروفایل اختصاصی سالن" else "Live Business Profile Preview",
                            icon = Icons.Outlined.Storefront,
                        )
                    }
                    item {
                        LiveBusinessPreviewCard(
                            business = biz,
                            photos = uiState.selectedBusinessPhotos,
                            services = uiState.services,
                            staff = uiState.staff,
                            isFa = isFa,
                        )
                    }

                    // Branding & Subscription Entitlements
                    item {
                        var brandHex by remember(biz.id) { mutableStateOf(biz.primaryColorHex) }
                        var ownerApplicant by remember(biz.id) { mutableStateOf(biz.ownerName.orEmpty()) }
                        var ownerPhone by remember(biz.id) { mutableStateOf(biz.ownerPhone.orEmpty()) }

                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Text(
                                text = if (isFa) "شخصی‌سازی رنگ و پلن اشتراک (بدون شبیه‌سازی پرداخت)" else "Branding & Plan Entitlements",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf("#F0BE42", "#D9A438", "#C89D54", "#E8685A").forEach { hex ->
                                    FilterChip(
                                        selected = brandHex == hex,
                                        onClick = {
                                            brandHex = hex
                                            onUpdateBranding(biz.copy(primaryColorHex = hex))
                                        },
                                        label = { Text(hex) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SubscriptionPlan.entries.forEach { plan ->
                                    FilterChip(
                                        selected = biz.subscriptionPlan == plan,
                                        onClick = { onSelectPlan(biz, plan) },
                                        label = { Text(if (isFa) plan.labelFa else plan.labelEn) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (isFa) {
                                    "سطح دسترسی پلن: حداکثر ${biz.subscriptionPlan.maxStaff} پرسنل • ${biz.subscriptionPlan.maxGalleryPhotos} تصویر • CRM=${biz.subscriptionPlan.crmEnabled}. پرداخت واقعی نیازمند درگاه پرداخت سرور است."
                                } else {
                                    "Plan entitlements: ${biz.subscriptionPlan.maxStaff} staff • ${biz.subscriptionPlan.maxGalleryPhotos} photos • CRM=${biz.subscriptionPlan.crmEnabled}. Real billing requires server payment gateway."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text(
                                    text = if (isFa) "پورتال احراز مالکیت (${biz.ownerStatus.labelFa})" else "Owner Portal (${biz.ownerStatus.labelEn})",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = ownerApplicant,
                                onValueChange = { ownerApplicant = it },
                                label = { Text(if (isFa) "نام مالک" else "Owner Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = ownerPhone,
                                onValueChange = { ownerPhone = it },
                                label = { Text(if (isFa) "شماره مالک" else "Owner Phone") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { onSubmitOwnership(biz.id, ownerApplicant, ownerPhone) },
                                enabled = ownerApplicant.isNotBlank() && ownerPhone.isNotBlank(),
                            ) {
                                Text(if (isFa) "ثبت درخواست مالکیت" else "Submit Ownership Claim")
                            }
                        }
                    }

                    items(uiState.ownershipRequests, key = { it.id }) { req ->
                        AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                            Text("${req.applicantName} (${req.applicantPhone})", style = MaterialTheme.typography.titleSmall)
                            Text(req.reviewerNote, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onResolveOwnership(req, true) }) {
                                    Text(if (isFa) "تایید مالکیت" else "Approve")
                                }
                                OutlinedButton(onClick = { onResolveOwnership(req, false) }) {
                                    Text(if (isFa) "رد" else "Reject")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppointmentFormCard(
    business: BusinessProfile,
    customers: List<SalonCustomer>,
    staff: List<SalonStaff>,
    services: List<SalonService>,
    isFa: Boolean,
    onSchedule: (String, SalonCustomer, SalonStaff, SalonService, Int, String) -> Unit,
) {
    var selectedCustomerId by remember(customers) { mutableStateOf(customers.firstOrNull()?.id) }
    var selectedStaffId by remember(staff) { mutableStateOf(staff.firstOrNull()?.id) }
    var selectedServiceId by remember(services) { mutableStateOf(services.firstOrNull()?.id) }
    var offsetMin by remember { mutableStateOf("60") }
    var notes by remember { mutableStateOf("") }

    AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
        if (customers.isEmpty() || staff.isEmpty() || services.isEmpty()) {
            Text(
                text = if (isFa) {
                    "برای ثبت نوبت، حداقل یک مشتری، یک پرسنل و یک خدمت در تب‌های مجاور تعریف کنید."
                } else {
                    "Add at least 1 customer, 1 staff member, and 1 service to schedule appointments."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(if (isFa) "مشتری:" else "Customer:", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                customers.forEach { c ->
                    FilterChip(
                        selected = selectedCustomerId == c.id,
                        onClick = { selectedCustomerId = c.id },
                        label = { Text(c.fullName) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (isFa) "پرسنل:" else "Staff:", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                staff.forEach { s ->
                    FilterChip(
                        selected = selectedStaffId == s.id,
                        onClick = { selectedStaffId = s.id },
                        label = { Text(s.fullName) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (isFa) "خدمت:" else "Service:", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                services.forEach { srv ->
                    FilterChip(
                        selected = selectedServiceId == srv.id,
                        onClick = { selectedServiceId = srv.id },
                        label = { Text("${srv.title} (${srv.durationMinutes}m)") },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = offsetMin,
                    onValueChange = { offsetMin = it.filter { c -> c.isDigit() } },
                    label = { Text(if (isFa) "شروع از چند دقیقه دیگر" else "Start offset (min)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(if (isFa) "یادداشت" else "Notes") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            val c = customers.firstOrNull { it.id == selectedCustomerId }
            val s = staff.firstOrNull { it.id == selectedStaffId }
            val srv = services.firstOrNull { it.id == selectedServiceId }
            Button(
                onClick = {
                    if (c != null && s != null && srv != null) {
                        onSchedule(business.id, c, s, srv, offsetMin.toIntOrNull() ?: 60, notes)
                        notes = ""
                    }
                },
                enabled = c != null && s != null && srv != null,
            ) {
                Text(if (isFa) "ثبت نوبت" else "Book Appointment")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveBusinessPreviewCard(
    business: BusinessProfile,
    photos: List<com.example.afrina.facecard.model.BusinessPhoto>,
    services: List<SalonService>,
    staff: List<SalonStaff>,
    isFa: Boolean,
) {
    // Strict isolation: only render photos belonging to this business.id
    val isolatedPhotos = photos.filter { it.businessId == business.id }
    val cover = isolatedPhotos.firstOrNull { it.id == business.coverPhotoId } ?: isolatedPhotos.firstOrNull()
    val brandAccent = runCatching {
        Color(android.graphics.Color.parseColor(business.primaryColorHex))
    }.getOrDefault(AfrinaPalette.GoldRoyal)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .testTag("live_business_preview_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.3.dp, brandAccent),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (cover != null) {
                AsyncImage(
                    model = File(cover.localFilePath),
                    contentDescription = business.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(brandAccent.copy(alpha = 0.25f), AfrinaPalette.ObsidianVoid))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = business.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = brandAccent,
                    )
                }
            }
            Text(
                text = business.name,
                style = MaterialTheme.typography.headlineSmall,
                color = brandAccent,
            )
            Text(
                text = "${business.neighborhood} • ${business.fullAddress}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (business.description.isNotBlank()) {
                Text(business.description, style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoChip(text = "${isolatedPhotos.size} ${if (isFa) "عکس تاییدشده" else "Photos"}")
                MonoChip(text = "${services.size} ${if (isFa) "خدمت" else "Services"}")
                MonoChip(text = "${staff.size} ${if (isFa) "پرسنل" else "Staff"}")
            }
        }
    }
}
