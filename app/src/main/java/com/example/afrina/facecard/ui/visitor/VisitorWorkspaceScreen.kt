package com.example.afrina.facecard.ui.visitor

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.afrina.facecard.model.BusinessPhoto
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.PhotoCategory
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.model.VisitorSalesStatus
import com.example.afrina.facecard.ui.FaceCardUiState
import com.example.afrina.facecard.ui.camera.FaceCardCameraCaptureDialog
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisitorWorkspaceScreen(
    uiState: FaceCardUiState,
    onSelectBusiness: (BusinessProfile) -> Unit,
    onOpenDirectory: () -> Unit,
    onUpdateBusiness: (BusinessProfile) -> Unit,
    createCameraCaptureTarget: () -> Pair<File, Uri>,
    onSaveCapturedPhoto: (String, PhotoCategory, File, String) -> Unit,
    onSavePickedPhoto: (String, PhotoCategory, Uri, String) -> Unit,
    onDeletePhoto: (String, String) -> Unit,
    onSetPhotoRole: (String, String, Boolean) -> Unit,
    onRecordVisit: (
        businessId: String,
        visitorName: String,
        status: VisitorSalesStatus,
        contactName: String,
        contactPhone: String,
        notes: String,
        followUpDays: Int?,
        recommendedPlan: SubscriptionPlan,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val biz = uiState.selectedBusiness
    var cameraCategory by remember { mutableStateOf<PhotoCategory?>(null) }
    var previewPhoto by remember { mutableStateOf<BusinessPhoto?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("visitor_workspace_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            SectionHeader(
                title = if (isFa) "میزکار فروش و عکاسی ویزیتور" else "Visitor Sales & Camera Workspace",
                icon = Icons.Outlined.Badge,
                actionLabel = if (isFa) "دایرکتوری" else "Directory",
                onActionClick = onOpenDirectory,
            )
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

        // Step 1: Select Business Strip
        if (uiState.allBusinesses.isNotEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.allBusinesses, key = { it.id }) { itemBiz ->
                        FilterChip(
                            selected = biz?.id == itemBiz.id,
                            onClick = { onSelectBusiness(itemBiz) },
                            label = { Text("${itemBiz.name} (${itemBiz.neighborhood})") },
                        )
                    }
                }
            }
        }

        if (biz == null) {
            item {
                AfrinaSurfaceCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    highlightColor = AfrinaPalette.OchreWarning,
                ) {
                    Text(
                        text = if (isFa) {
                            "ابتدا یک سالن را از دایرکتوری انتخاب یا ثبت کنید."
                        } else {
                            "Select or create a business in the Directory first."
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onOpenDirectory) {
                        Text(if (isFa) "رفتن به دایرکتوری تهران" else "Go to Tehran Directory")
                    }
                }
            }
        } else {
            // Step 2: Business Profile Verification & Quick Edit
            item {
                var editPhone by remember(biz.id) { mutableStateOf(biz.phoneNumber.orEmpty()) }
                var editAddress by remember(biz.id) { mutableStateOf(biz.fullAddress) }
                var editDesc by remember(biz.id) { mutableStateOf(biz.description) }

                AfrinaSurfaceCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    highlightColor = MaterialTheme.colorScheme.primary,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = biz.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = "${biz.neighborhood} • ${if (isFa) biz.category.titleFa else biz.category.titleEn}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            label = if (isFa) biz.visitorStatus.labelFa else biz.visitorStatus.labelEn,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text(if (isFa) "اصلاح نشانی" else "Edit Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text(if (isFa) "تلفن تاییدشده" else "Verified Phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text(if (isFa) "معرفی کسب‌وکار" else "Business Description") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onUpdateBusiness(
                                biz.copy(
                                    fullAddress = editAddress.trim(),
                                    phoneNumber = editPhone.trim().takeIf { it.isNotBlank() },
                                    description = editDesc.trim(),
                                )
                            )
                        },
                        enabled = editAddress.isNotBlank(),
                    ) {
                        Icon(Icons.Outlined.EditNote, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (isFa) "ذخیره اطلاعات سالن" else "Save Business Info")
                    }
                }
            }

            // Step 3: CameraX Capture & Isolated Business Photo Gallery
            item {
                SectionHeader(
                    title = if (isFa) "دوربین و گالری اختصاصی (${biz.name})" else "Camera & Gallery (${biz.name})",
                    icon = Icons.Outlined.PhotoCamera,
                )
            }
            item {
                AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    Text(
                        text = if (isFa) {
                            "تصاویر این کسب‌وکار به‌صورت ایزوله با شناسه ${biz.id} در حافظه خصوصی اپ ذخیره می‌شوند."
                        } else {
                            "Photos are strictly isolated to ${biz.id} in app-private storage."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PhotoCategory.entries.forEach { cat ->
                            OutlinedButton(
                                onClick = { cameraCategory = cat },
                                modifier = Modifier.testTag("capture_${cat.name.lowercase()}_btn"),
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(if (isFa) cat.labelFa else cat.labelEn)
                            }
                        }
                    }

                    if (uiState.selectedBusinessPhotos.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.selectedBusinessPhotos, key = { it.id }) { photo ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.dp,
                                        if (biz.coverPhotoId == photo.id || biz.logoPhotoId == photo.id) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        }
                                    ),
                                    modifier = Modifier
                                        .width(164.dp)
                                        .clickable { previewPhoto = photo },
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        AsyncImage(
                                            model = File(photo.localFilePath),
                                            contentDescription = photo.category.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(110.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        MonoChip(text = if (isFa) photo.category.labelFa else photo.category.labelEn)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TextButton(
                                                onClick = { onSetPhotoRole(biz.id, photo.id, false) },
                                            ) {
                                                Text(if (biz.coverPhotoId == photo.id) "Cover ✓" else "Cover")
                                            }
                                            IconButton(
                                                onClick = { onDeletePhoto(biz.id, photo.id) },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete",
                                                    tint = AfrinaPalette.RustAlert,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Step 4: Record Physical Visit & Follow-up
            item {
                SectionHeader(
                    title = if (isFa) "ثبت گزارش بازدید و پیگیری فروش" else "Record Visit & Sales Follow-Up",
                    icon = Icons.Outlined.Verified,
                )
            }
            item {
                var visitorName by remember { mutableStateOf("ویزیتور میدانی") }
                var contactPerson by remember(biz.id) { mutableStateOf(biz.ownerName.orEmpty()) }
                var contactPhone by remember(biz.id) { mutableStateOf(biz.ownerPhone ?: biz.phoneNumber.orEmpty()) }
                var meetingNotes by remember { mutableStateOf("") }
                var followUpDays by remember { mutableStateOf("3") }
                var selectedStatus by remember(biz.id) { mutableStateOf(VisitorSalesStatus.VISITED) }
                var recommendedPlan by remember(biz.id) { mutableStateOf(biz.subscriptionPlan) }

                AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                    OutlinedTextField(
                        value = visitorName,
                        onValueChange = { visitorName = it },
                        label = { Text(if (isFa) "نام ویزیتور" else "Visitor Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = contactPerson,
                            onValueChange = { contactPerson = it },
                            label = { Text(if (isFa) "نام مدیر / مالک" else "Owner / Contact") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = contactPhone,
                            onValueChange = { contactPhone = it },
                            label = { Text(if (isFa) "شماره تماس" else "Contact Phone") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isFa) "وضعیت فرصت فروش:" else "Sales Opportunity Status:",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VisitorSalesStatus.entries.forEach { st ->
                            FilterChip(
                                selected = selectedStatus == st,
                                onClick = { selectedStatus = st },
                                label = { Text(if (isFa) st.labelFa else st.labelEn) },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isFa) "پلن پیشنهادی:" else "Recommended Plan:",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SubscriptionPlan.entries.forEach { plan ->
                            FilterChip(
                                selected = recommendedPlan == plan,
                                onClick = { recommendedPlan = plan },
                                label = { Text(if (isFa) plan.labelFa else plan.labelEn) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = meetingNotes,
                            onValueChange = { meetingNotes = it },
                            label = { Text(if (isFa) "یادداشت جلسه *" else "Meeting Notes *") },
                            maxLines = 3,
                            modifier = Modifier
                                .weight(2f)
                                .testTag("visitor_meeting_notes_input"),
                        )
                        OutlinedTextField(
                            value = followUpDays,
                            onValueChange = { followUpDays = it.filter { ch -> ch.isDigit() } },
                            label = { Text(if (isFa) "پیگیری (روز)" else "Follow-up (d)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onRecordVisit(
                                biz.id,
                                visitorName,
                                selectedStatus,
                                contactPerson,
                                contactPhone,
                                meetingNotes,
                                followUpDays.toIntOrNull(),
                                recommendedPlan,
                            )
                            meetingNotes = ""
                        },
                        enabled = meetingNotes.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("record_visit_submit_btn"),
                    ) {
                        Text(if (isFa) "ثبت بازدید در تاریخچه ویزیتور" else "Record Visit & Schedule Follow-Up")
                    }
                }
            }

            // Visit History
            if (uiState.selectedBusinessVisits.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = if (isFa) "تاریخچه بازدیدها (${uiState.selectedBusinessVisits.size})" else "Visit History",
                        icon = Icons.Outlined.History,
                    )
                }
                items(uiState.selectedBusinessVisits, key = { it.id }) { visit ->
                    AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = visit.visitorName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            StatusPill(
                                label = if (isFa) visit.visitStatus.labelFa else visit.visitStatus.labelEn,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = visit.meetingNotes,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (visit.contactPersonName.isNotBlank()) MonoChip(visit.contactPersonName)
                            if (visit.contactPhone.isNotBlank()) MonoChip(visit.contactPhone)
                            MonoChip(if (isFa) visit.recommendedPlan.labelFa else visit.recommendedPlan.labelEn)
                        }
                    }
                }
            }
        }
    }

    if (biz != null && cameraCategory != null) {
        FaceCardCameraCaptureDialog(
            initialCategory = cameraCategory!!,
            createTempCaptureTarget = createCameraCaptureTarget,
            onConfirmCapturedFile = { cat, file, caption ->
                onSaveCapturedPhoto(biz.id, cat, file, caption)
                cameraCategory = null
            },
            onConfirmPickedUri = { cat, uri, caption ->
                onSavePickedPhoto(biz.id, cat, uri, caption)
                cameraCategory = null
            },
            onDismiss = { cameraCategory = null },
        )
    }

    if (biz != null && previewPhoto != null) {
        val current = previewPhoto!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { previewPhoto = null },
            title = { Text(if (isFa) current.category.labelFa else current.category.labelEn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = File(current.localFilePath),
                        contentDescription = current.caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    if (current.caption.isNotBlank()) {
                        Text(current.caption, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSetPhotoRole(biz.id, current.id, true)
                    previewPhoto = null
                }) {
                    Text(if (isFa) "تنظیم به‌عنوان لوگو" else "Set as Logo")
                }
            },
            dismissButton = {
                TextButton(onClick = { previewPhoto = null }) {
                    Text(if (isFa) "بستن" else "Close")
                }
            },
        )
    }
}
