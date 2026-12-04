package com.example.afrina.facecard.core.security

import com.example.BuildConfig
import com.example.afrina.core.domain.VaultCryptoManager
import com.example.afrina.facecard.model.CredentialInventoryItem

object CredentialInventoryProvider {

    fun inspectInventory(vaultCryptoManager: VaultCryptoManager): List<CredentialInventoryItem> {
        val vaultTokenStored = !vaultCryptoManager.readDecryptedCredentialMasked("afrina_primary_api_token").isNullOrBlank()
        val geminiKey = BuildConfig.GEMINI_API_KEY
        val geminiConfigured = geminiKey.isNotBlank() && geminiKey != "your_api_key_here"

        return listOf(
            CredentialInventoryItem(
                serviceName = "Android Keystore AES-GCM Vault",
                purposeEn = "Local encrypted storage for control-plane/API tokens on device",
                purposeFa = "ذخیره‌سازی رمزنگاری‌شده محلی توکن‌ها روی دستگاه با Keystore",
                required = false,
                configured = vaultCryptoManager.isHardwareVaultAvailable() || vaultTokenStored,
                storageLocation = "AndroidKeyStore + Encrypted SharedPreferences",
                ownerAuthRequired = false,
                appWorksWithoutIt = true,
            ),
            CredentialInventoryItem(
                serviceName = "FaceCard Backend Control Plane API",
                purposeEn = "Multi-visitor cloud sync, verified directory feed, and AI proxy",
                purposeFa = "همگام‌سازی ابری ویزیتورها، دایرکتوری تاییدشده و پروکسی امن هوش مصنوعی",
                required = false,
                configured = false,
                storageLocation = "Remote OAuth2 / Backend HTTPS Endpoint (not embedded in APK)",
                ownerAuthRequired = true,
                appWorksWithoutIt = true,
            ),
            CredentialInventoryItem(
                serviceName = "Server-Side AI Provider Proxy",
                purposeEn = "Optional AI assistant inference routed strictly via secured backend",
                purposeFa = "هوش مصنوعی اختیاری (فقط از طریق بک‌اند امن، بدون کلید در APK)",
                required = false,
                configured = geminiConfigured,
                storageLocation = "Backend Secret Manager / GitHub Actions Secrets",
                ownerAuthRequired = true,
                appWorksWithoutIt = true,
            ),
            CredentialInventoryItem(
                serviceName = "Google Play Upload Signing Keystore",
                purposeEn = "Release APK & AAB signing for distribution",
                purposeFa = "امضای فایل‌های Release APK و AAB برای انتشار",
                required = true,
                configured = false,
                storageLocation = "GitHub Secrets (FACECARD_UPLOAD_KEYSTORE_BASE64) / Local gitignored JKS",
                ownerAuthRequired = true,
                appWorksWithoutIt = true,
            ),
        )
    }
}
