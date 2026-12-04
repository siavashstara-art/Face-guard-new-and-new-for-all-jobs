package com.example.afrina.facecard.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.afrina.core.designsystem.AfrinaPalette
import com.example.afrina.core.designsystem.AfrinaSurfaceCard
import com.example.afrina.core.designsystem.MonoChip
import com.example.afrina.core.designsystem.SectionHeader
import com.example.afrina.core.designsystem.StatusPill
import com.example.afrina.core.i18n.LocalAfrinaStrings
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.core.model.ThemePreference
import com.example.afrina.facecard.model.CredentialInventoryItem
import com.example.afrina.feature.settings.SettingsUiState

@Composable
fun FaceCardEcosystemSettingsScreen(
    settingsState: SettingsUiState,
    credentialInventory: List<CredentialInventoryItem>,
    onLanguageSelected: (AppLanguage) -> Unit,
    onThemeSelected: (ThemePreference) -> Unit,
    onSaveCredential: (String) -> Unit,
    onClearCredential: () -> Unit,
    onOpenAfrinaStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAfrinaStrings.current
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    var secretInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("facecard_settings_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // About & Brand Hierarchy Card
        item {
            SectionHeader(
                title = if (isFa) "هویت برند و اکوسیستم" else "Brand & Ecosystem Identity",
                icon = Icons.Outlined.Info,
            )
        }
        item {
            AfrinaSurfaceCard(
                modifier = Modifier.widthIn(max = 760.dp),
                highlightColor = MaterialTheme.colorScheme.secondary,
            ) {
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
                            text = "FaceCard (com.facecard.salon)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = if (isFa) {
                                "FB New Meta  ->  ABLE CITY (تواناسیتی)  ->  AFRINA (آفرینا)  ->  FaceCard"
                            } else {
                                "FB New Meta  ->  ABLE CITY  ->  AFRINA  ->  FaceCard"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenAfrinaStudio,
                    modifier = Modifier.testTag("open_afrina_studio_btn"),
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text(if (isFa) "باز کردن استودیوی اکوسیستم آفرینا (عامل‌ها و پایپ‌لاین)" else "Open AFRINA Ecosystem Studio")
                }
            }
        }

        // Language & Theme Controls
        item {
            SectionHeader(
                title = strings.languageSectionTitle,
                icon = Icons.Outlined.Language,
            )
        }
        item {
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = settingsState.preferences.language == AppLanguage.PERSIAN,
                        onClick = { onLanguageSelected(AppLanguage.PERSIAN) },
                        label = { Text(strings.persianLabel) },
                        modifier = Modifier.testTag("lang_fa_chip"),
                    )
                    FilterChip(
                        selected = settingsState.preferences.language == AppLanguage.ENGLISH,
                        onClick = { onLanguageSelected(AppLanguage.ENGLISH) },
                        label = { Text(strings.englishLabel) },
                        modifier = Modifier.testTag("lang_en_chip"),
                    )
                }
            }
        }

        item {
            SectionHeader(
                title = strings.themeSectionTitle,
                icon = Icons.Outlined.Palette,
            )
        }
        item {
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settingsState.preferences.theme == ThemePreference.DARK,
                        onClick = { onThemeSelected(ThemePreference.DARK) },
                        label = { Text(strings.themeDark) },
                    )
                    FilterChip(
                        selected = settingsState.preferences.theme == ThemePreference.LIGHT,
                        onClick = { onThemeSelected(ThemePreference.LIGHT) },
                        label = { Text(strings.themeLight) },
                    )
                    FilterChip(
                        selected = settingsState.preferences.theme == ThemePreference.SYSTEM,
                        onClick = { onThemeSelected(ThemePreference.SYSTEM) },
                        label = { Text(strings.themeSystem) },
                    )
                }
            }
        }

        // Credential Inventory
        item {
            SectionHeader(
                title = if (isFa) "فهرست امنیت و کلیدها (بدون افشای راز)" else "Credential Inventory",
                icon = Icons.Outlined.Security,
            )
        }
        items(credentialInventory, key = { it.serviceName }) { item ->
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.serviceName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        label = if (item.configured) {
                            if (isFa) "پیکربندی‌شده" else "Configured"
                        } else if (item.appWorksWithoutIt) {
                            if (isFa) "اختیاری / آفلاین فعال" else "Optional"
                        } else {
                            if (isFa) "نیازمند تنظیم" else "Required"
                        },
                        color = if (item.configured) AfrinaPalette.SageHealthy else AfrinaPalette.OchreWarning,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isFa) item.purposeFa else item.purposeEn,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(4.dp))
                MonoChip(text = item.storageLocation)
            }
        }

        // Android Keystore Encrypted Vault
        item {
            SectionHeader(
                title = strings.vaultSectionTitle,
                icon = Icons.Outlined.Key,
            )
        }
        item {
            AfrinaSurfaceCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Text(
                    text = strings.vaultReadyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                settingsState.maskedStoredToken?.let { masked ->
                    StatusPill(label = "AES-GCM: $masked", color = AfrinaPalette.SageHealthy, mono = true)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = secretInput,
                    onValueChange = { secretInput = it },
                    label = { Text(strings.vaultInputHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onSaveCredential(secretInput)
                            secretInput = ""
                        },
                        enabled = secretInput.isNotBlank(),
                    ) {
                        Text(strings.saveEncrypted)
                    }
                    if (settingsState.maskedStoredToken != null) {
                        OutlinedButton(onClick = onClearCredential) {
                            Text(strings.clearCredential)
                        }
                    }
                }
            }
        }
    }
}
