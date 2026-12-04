package com.example.afrina.facecard.ui.directory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.afrina.core.designsystem.AfrinaPalette
import com.example.afrina.core.designsystem.AfrinaSurfaceCard
import com.example.afrina.core.designsystem.MonoChip
import com.example.afrina.core.designsystem.SectionHeader
import com.example.afrina.core.designsystem.StatusPill
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.VerificationStatus
import com.example.afrina.facecard.ui.FaceCardUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DirectoryScreen(
    uiState: FaceCardUiState,
    onSearchQueryChange: (String) -> Unit,
    onNeighborhoodQueryChange: (String) -> Unit,
    onFilterCategoryChange: (BusinessCategory?) -> Unit,
    onSelectBusiness: (BusinessProfile) -> Unit,
    onCreateBusiness: (
        name: String,
        category: BusinessCategory,
        neighborhood: String,
        address: String,
        phone: String?,
        website: String?,
        desc: String,
    ) -> Unit,
    onImportCsv: (String) -> Unit,
    onImportJson: (String) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onClearExport: () -> Unit,
    onOpenVisitorForSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    var showAddBusinessDialog by remember { mutableStateOf(false) }
    var importFormat by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tehran_directory_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            SectionHeader(
                title = if (isFa) "دایرکتوری کسب‌وکارهای تهران" else "Tehran Salon Directory",
                icon = Icons.Outlined.LocationOn,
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

        // Search & Neighborhood Filters + Import/Export
        item {
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text(if (isFa) "جستجو بر اساس نام یا آدرس" else "Search by name or address") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("directory_search_input"),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uiState.neighborhoodQuery,
                    onValueChange = onNeighborhoodQueryChange,
                    label = { Text(if (isFa) "فیلتر محله تهران (مثلاً سعادت‌آباد، ونک...)" else "Tehran neighborhood filter") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("directory_neighborhood_input"),
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = uiState.filterCategory == null,
                        onClick = { onFilterCategoryChange(null) },
                        label = { Text(if (isFa) "همه" else "All") },
                    )
                    FilterChip(
                        selected = uiState.filterCategory == BusinessCategory.MENS_BARBERSHOP,
                        onClick = { onFilterCategoryChange(BusinessCategory.MENS_BARBERSHOP) },
                        label = { Text(if (isFa) "پیرایش مردانه" else "Men's") },
                    )
                    FilterChip(
                        selected = uiState.filterCategory == BusinessCategory.WOMENS_BEAUTY_SALON,
                        onClick = { onFilterCategoryChange(BusinessCategory.WOMENS_BEAUTY_SALON) },
                        label = { Text(if (isFa) "سالن بانوان" else "Women's") },
                    )
                    FilterChip(
                        selected = uiState.filterCategory == BusinessCategory.BEAUTY_AESTHETIC_CLINIC,
                        onClick = { onFilterCategoryChange(BusinessCategory.BEAUTY_AESTHETIC_CLINIC) },
                        label = { Text(if (isFa) "کلینیک زیبایی" else "Clinics") },
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showAddBusinessDialog = true },
                        modifier = Modifier.testTag("add_business_btn"),
                    ) {
                        Icon(Icons.Outlined.AddBusiness, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (isFa) "ثبت کسب‌وکار جدید" else "Add Business")
                    }
                    OutlinedButton(
                        onClick = { importFormat = "CSV" },
                        modifier = Modifier.testTag("import_csv_btn"),
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text("Import CSV")
                    }
                    OutlinedButton(
                        onClick = { importFormat = "JSON" },
                        modifier = Modifier.testTag("import_json_btn"),
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text("Import JSON")
                    }
                    OutlinedButton(onClick = onExportJson) {
                        Icon(Icons.Outlined.Download, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(onClick = onExportCsv) {
                        Icon(Icons.Outlined.Download, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text("Export CSV")
                    }
                }
            }
        }

        if (uiState.filteredBusinesses.isEmpty()) {
            item {
                AfrinaSurfaceCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    highlightColor = AfrinaPalette.OchreWarning,
                ) {
                    Text(
                        text = if (isFa) {
                            "دایرکتوری تهران هنوز نیاز به ورود داده معتبر دارد."
                        } else {
                            "Tehran directory currently contains no matching verified records."
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isFa) {
                            "برای حفظ اصالت داده‌ها، هیچ نام سالن، آدرس یا شماره تلفن جعلی تولید نشده است. از Import CSV/JSON یا ثبت میدانی ویزیتور استفاده کنید."
                        } else {
                            "To guarantee data integrity, no synthetic salon names, addresses, or phone numbers are pre-populated. Use CSV/JSON import or field visitor entry."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(uiState.filteredBusinesses, key = { it.id }) { biz ->
                val isSelected = uiState.selectedBusiness?.id == biz.id
                AfrinaSurfaceCard(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .clickable { onSelectBusiness(biz) }
                        .testTag("directory_biz_${biz.id}"),
                    highlightColor = if (isSelected) MaterialTheme.colorScheme.secondary else null,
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
                                text = "${biz.province} • ${biz.city} • ${biz.neighborhood}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val verColor = when (biz.verificationStatus) {
                            VerificationStatus.OWNER_VERIFIED -> AfrinaPalette.SageHealthy
                            VerificationStatus.FIELD_VERIFIED -> MaterialTheme.colorScheme.primary
                            VerificationStatus.UNVERIFIED -> AfrinaPalette.OchreWarning
                            VerificationStatus.REJECTED -> AfrinaPalette.RustAlert
                        }
                        StatusPill(
                            label = if (isFa) biz.verificationStatus.labelFa else biz.verificationStatus.labelEn,
                            color = verColor,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = biz.fullAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    biz.phoneNumber?.let { phone ->
                        Spacer(Modifier.height(4.dp))
                        MonoChip(text = phone)
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MonoChip(text = if (isFa) biz.category.titleFa else biz.category.titleEn)
                        MonoChip(text = if (isFa) biz.visitorStatus.labelFa else biz.visitorStatus.labelEn)
                        MonoChip(text = if (isFa) biz.ownerStatus.labelFa else biz.ownerStatus.labelEn)
                    }
                    if (isSelected) {
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onOpenVisitorForSelected) {
                            Text(if (isFa) "ورود به میزکار ویزیتور و گالری" else "Open in Visitor Workspace")
                        }
                    }
                }
            }
        }
    }

    if (showAddBusinessDialog) {
        CreateBusinessDialog(
            initialCategory = uiState.selectedCategory,
            onDismiss = { showAddBusinessDialog = false },
            onConfirm = { name, cat, hood, addr, phone, web, desc ->
                onCreateBusiness(name, cat, hood, addr, phone, web, desc)
                showAddBusinessDialog = false
            },
        )
    }

    importFormat?.let { format ->
        ImportDirectoryDialog(
            format = format,
            onDismiss = { importFormat = null },
            onConfirm = { raw ->
                if (format == "CSV") onImportCsv(raw) else onImportJson(raw)
                importFormat = null
            },
        )
    }

    uiState.exportedDirectoryText?.let { exported ->
        AlertDialog(
            onDismissRequest = onClearExport,
            title = { Text(if (isFa) "خروجی دایرکتوری (Offline Export)" else "Directory Export") },
            text = {
                OutlinedTextField(
                    value = exported,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = onClearExport) {
                    Text(if (isFa) "بستن" else "Close")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateBusinessDialog(
    initialCategory: BusinessCategory,
    onDismiss: () -> Unit,
    onConfirm: (String, BusinessCategory, String, String, String?, String?, String) -> Unit,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(initialCategory) }
    var neighborhood by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isFa) "ثبت کسب‌وکار جدید در تهران" else "Register Tehran Business") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isFa) "نام سالن / کسب‌وکار *" else "Business Name *") },
                    singleLine = true,
                    modifier = Modifier.testTag("dlg_biz_name"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BusinessCategory.entries.take(4).forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(if (isFa) cat.titleFa else cat.titleEn) },
                        )
                    }
                }
                OutlinedTextField(
                    value = neighborhood,
                    onValueChange = { neighborhood = it },
                    label = { Text(if (isFa) "محله تهران *" else "Neighborhood *") },
                    singleLine = true,
                    modifier = Modifier.testTag("dlg_biz_hood"),
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(if (isFa) "نشانی کامل *" else "Full Address *") },
                    maxLines = 2,
                    modifier = Modifier.testTag("dlg_biz_address"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(if (isFa) "تلفن تاییدشده (اختیاری)" else "Verified Phone (optional)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = website,
                    onValueChange = { website = it },
                    label = { Text(if (isFa) "وب‌سایت / اینستاگرام عمومی" else "Website / Public Contact") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(if (isFa) "توضیحات" else "Description") },
                    maxLines = 2,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        name,
                        category,
                        neighborhood,
                        address,
                        phone.takeIf { it.isNotBlank() },
                        website.takeIf { it.isNotBlank() },
                        description,
                    )
                },
                enabled = name.isNotBlank() && neighborhood.isNotBlank() && address.isNotBlank(),
                modifier = Modifier.testTag("dlg_biz_confirm"),
            ) {
                Text(if (isFa) "ثبت" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isFa) "انصراف" else "Cancel") }
        },
    )
}

@Composable
private fun ImportDirectoryDialog(
    format: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    var payload by remember { mutableStateOf("") }
    val hint = if (format == "CSV") {
        "name,category,neighborhood,address,phone,website,description"
    } else {
        "{\"businesses\":[{\"name\":\"...\",\"category\":\"WOMENS_BEAUTY_SALON\",\"neighborhood\":\"...\",\"fullAddress\":\"...\"}]}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import $format") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isFa) "فرمت مورد انتظار: $hint" else "Expected schema: $hint",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = { Text(if (isFa) "متن $format را وارد کنید" else "Paste $format payload") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(payload) }, enabled = payload.isNotBlank()) {
                Text(if (isFa) "اجرای ایمپورت" else "Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isFa) "انصراف" else "Cancel") }
        },
    )
}
