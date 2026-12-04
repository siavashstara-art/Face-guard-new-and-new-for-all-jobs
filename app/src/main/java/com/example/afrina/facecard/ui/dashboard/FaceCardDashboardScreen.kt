package com.example.afrina.facecard.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.afrina.core.designsystem.AfrinaPalette
import com.example.afrina.core.designsystem.AfrinaSurfaceCard
import com.example.afrina.core.designsystem.KpiMetricTile
import com.example.afrina.core.designsystem.MonoChip
import com.example.afrina.core.designsystem.SectionHeader
import com.example.afrina.core.designsystem.StatusPill
import com.example.afrina.core.designsystem.goldMetallicBrush
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.facecard.model.AppointmentStatus
import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.SettlementStatus
import com.example.afrina.facecard.ui.FaceCardUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FaceCardDashboardScreen(
    uiState: FaceCardUiState,
    onSelectCategory: (BusinessCategory) -> Unit,
    onOpenDirectory: () -> Unit,
    onOpenVisitorWorkspace: () -> Unit,
    onOpenOperations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val activeBiz = uiState.selectedBusiness
    val scheduledOrDoneRevenue = uiState.appointments
        .filter { it.status == AppointmentStatus.COMPLETED || it.status == AppointmentStatus.SCHEDULED }
        .sumOf { it.priceToman }
    val unpaidCommission = uiState.settlements
        .filter { it.status == SettlementStatus.UNPAID }
        .sumOf { it.commissionAmountToman }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("facecard_dashboard_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Luxury FaceCard Hero Banner with FC Logo & Ecosystem Hierarchy
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.3.dp, goldMetallicBrush()),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    AfrinaPalette.GoldRoyal.copy(alpha = 0.18f),
                                    AfrinaPalette.OnyxCard,
                                    Color.Transparent,
                                )
                            )
                        )
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_facecard_brand),
                                contentDescription = "FaceCard FC Logo",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "FACECARD",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    text = if (isFa) {
                                        "اکوسیستم آفرینش (آفرینا) • تواناسیتی (ABLE CITY) • FB New Meta"
                                    } else {
                                        "FB New Meta -> ABLE CITY -> AFRINA -> FaceCard"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MonoChip(text = "Room v4 Offline-First")
                            MonoChip(
                                text = if (isFa) {
                                    "${uiState.allBusinesses.size} کسب‌وکار ثبت‌شده"
                                } else {
                                    "${uiState.allBusinesses.size} Businesses"
                                }
                            )
                            MonoChip(
                                text = if (isFa) {
                                    "${uiState.allVisits.size} بازدید ویزیتور"
                                } else {
                                    "${uiState.allVisits.size} Visits"
                                }
                            )
                        }
                    }
                }
            }
        }

        // Business Category Selector (Multi-Industry Platform)
        item {
            SectionHeader(
                title = if (isFa) "انتخاب رسته کسب‌وکار" else "Business Category Selector",
                icon = Icons.Outlined.Category,
            )
        }
        item {
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BusinessCategory.entries.forEach { category ->
                        FilterChip(
                            selected = uiState.selectedCategory == category,
                            onClick = { onSelectCategory(category) },
                            label = { Text(if (isFa) category.titleFa else category.titleEn) },
                            modifier = Modifier.testTag("cat_${category.name}"),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                val defaultCats = if (isFa) {
                    uiState.selectedCategory.defaultServiceCategoriesFa
                } else {
                    uiState.selectedCategory.defaultServiceCategoriesEn
                }
                Text(
                    text = if (isFa) {
                        "ماژول‌های پیشنهادی رسته: ${defaultCats.joinToString(" • ")}"
                    } else {
                        "Configured modules: ${defaultCats.joinToString(" • ")}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        // KPI Metrics Grid (2x2)
        item {
            Column(
                modifier = Modifier.widthIn(max = 760.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiMetricTile(
                        label = if (isFa) "نوبت‌های فعال" else "Appointments",
                        value = uiState.appointments.count { it.status == AppointmentStatus.SCHEDULED }.toString(),
                        accent = MaterialTheme.colorScheme.primary,
                        icon = Icons.Outlined.CalendarMonth,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenOperations)
                            .testTag("fc_kpi_appointments"),
                    )
                    KpiMetricTile(
                        label = if (isFa) "مشتریان" else "Customers",
                        value = uiState.customers.size.toString(),
                        accent = AfrinaPalette.ChampagneGold,
                        icon = Icons.Outlined.Groups,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenOperations)
                            .testTag("fc_kpi_customers"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiMetricTile(
                        label = if (isFa) "درآمد ثبت‌شده (تومان)" else "Revenue (Toman)",
                        value = formatTomanCompact(scheduledOrDoneRevenue),
                        accent = AfrinaPalette.SageHealthy,
                        icon = Icons.Outlined.AccountBalanceWallet,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenOperations)
                            .testTag("fc_kpi_revenue"),
                    )
                    KpiMetricTile(
                        label = if (isFa) "پورسانت تسویه‌نشده" else "Unpaid Comm.",
                        value = formatTomanCompact(unpaidCommission),
                        accent = AfrinaPalette.OchreWarning,
                        icon = Icons.Outlined.Storefront,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenOperations)
                            .testTag("fc_kpi_commission"),
                    )
                }
            }
        }

        // Active Business Card / Empty State
        item {
            SectionHeader(
                title = if (isFa) "کسب‌وکار فعال" else "Active Business Workspace",
                icon = Icons.Outlined.Business,
                actionLabel = if (isFa) "دایرکتوری" else "Directory",
                onActionClick = onOpenDirectory,
            )
        }
        item {
            if (activeBiz == null) {
                AfrinaSurfaceCard(
                    modifier = Modifier.widthIn(max = 760.dp),
                    highlightColor = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = if (isFa) {
                            "هنوز سالن یا کسب‌وکاری ثبت نشده است."
                        } else {
                            "No verified business record loaded yet."
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isFa) {
                            "برای شروع، از دایرکتوری تهران فایل CSV/JSON معتبر را ایمپورت کنید یا در میزکار ویزیتور اولین سالن را ثبت کنید."
                        } else {
                            "Import a verified Tehran CSV/JSON directory or register a new salon from the Visitor Workspace."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenDirectory,
                            modifier = Modifier.testTag("dash_open_directory_btn"),
                        ) {
                            Text(if (isFa) "باز کردن دایرکتوری" else "Open Directory")
                        }
                        OutlinedButton(
                            onClick = onOpenVisitorWorkspace,
                            modifier = Modifier.testTag("dash_open_visitor_btn"),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text(if (isFa) "میزکار ویزیتور" else "Visitor Desk")
                        }
                    }
                }
            } else {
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
                                text = activeBiz.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = "${activeBiz.city} • ${activeBiz.neighborhood}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            label = if (isFa) activeBiz.subscriptionPlan.labelFa else activeBiz.subscriptionPlan.labelEn,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MonoChip(text = if (isFa) activeBiz.category.titleFa else activeBiz.category.titleEn)
                        MonoChip(text = if (isFa) activeBiz.visitorStatus.labelFa else activeBiz.visitorStatus.labelEn)
                        MonoChip(text = "${uiState.selectedBusinessPhotos.size} ${if (isFa) "تصویر" else "Photos"}")
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onOpenVisitorWorkspace) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text(if (isFa) "عکاسی و ویزیتور" else "Camera & Visitor")
                        }
                        OutlinedButton(onClick = onOpenOperations) {
                            Text(if (isFa) "مدیریت سالن" else "Salon Ops")
                        }
                    }
                }
            }
        }
    }
}

fun formatTomanCompact(amount: Long): String {
    return when {
        amount >= 1_000_000L -> "${amount / 1_000_000L}M"
        amount >= 1_000L -> "${amount / 1_000L}K"
        else -> amount.toString()
    }
}
