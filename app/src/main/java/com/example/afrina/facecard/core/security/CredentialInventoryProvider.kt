package com.example.afrina.facecard.core.security

import com.afrina.core.security.CoreDeploymentConfig
import com.example.BuildConfig
import com.example.afrina.core.domain.VaultCryptoManager
import com.example.afrina.facecard.model.CredentialInventoryItem

object CredentialInventoryProvider {

    private const val SETTINGS_CONTROL_PLANE_ALIAS = "vps_control_plane_token"
    private const val PRIMARY_AI_PROXY_ALIAS = "afrina_primary_api_token"

    fun inspectInventory(
        vaultCryptoManager: VaultCryptoManager,
        controlPlaneUrl: String = "",
        deploymentConfig: CoreDeploymentConfig = CoreDeploymentConfig(),
    ): List<CredentialInventoryItem> {
        val controlPlaneTokenStored = vaultCryptoManager.hasStoredCredential(SETTINGS_CONTROL_PLANE_ALIAS) ||
            !vaultCryptoManager.readDecryptedCredentialMasked(SETTINGS_CONTROL_PLANE_ALIAS).isNullOrBlank()
        val aiProxyTokenStored = vaultCryptoManager.hasStoredCredential(PRIMARY_AI_PROXY_ALIAS) ||
            !vaultCryptoManager.readDecryptedCredentialMasked(PRIMARY_AI_PROXY_ALIAS).isNullOrBlank()
        val vaultTokenStored = controlPlaneTokenStored || aiProxyTokenStored

        val geminiKey = BuildConfig.GEMINI_API_KEY
        val buildConfigGeminiValid = geminiKey.isNotBlank() && geminiKey != "your_api_key_here"
        val controlPlaneHttpsConfigured = controlPlaneUrl.trim().startsWith("https://") && controlPlaneTokenStored

        return listOf(
            CredentialInventoryItem(
                serviceName = "Android Keystore AES-GCM Vault",
                purposeEn = "Local encrypted storage for control-plane/API tokens on device",
                purposeFa = "ذخیره‌سازی رمزنگاری‌شده محلی توکن‌ها روی دستگاه با Keystore",
                required = false,
                configured = vaultCryptoManager.isHardwareVaultAvailable() && vaultTokenStored,
                storageLocation = "AndroidKeyStore + Encrypted SharedPreferences ($SETTINGS_CONTROL_PLANE_ALIAS)",
                ownerAuthRequired = false,
                appWorksWithoutIt = true,
            ),
            CredentialInventoryItem(
                serviceName = "AFRINA / FaceCard Control Plane API",
                purposeEn = "Multi-visitor cloud sync, remote build execution, and public/commercial gate",
                purposeFa = "همگام‌سازی ابری، اجرای ساخت راه دور و دروازه دسترسی کنترل‌شده",
                required = false,
                configured = controlPlaneHttpsConfigured &&
                    deploymentConfig.publicCustomerAccessEnabled &&
                    deploymentConfig.hasValidExplicitAuthorization,
                storageLocation = "Owner HTTPS Control Plane + AndroidKeystore ($SETTINGS_CONTROL_PLANE_ALIAS)",
                ownerAuthRequired = true,
                appWorksWithoutIt = true,
            ),
            CredentialInventoryItem(
                serviceName = "Server-Side AI Provider Proxy",
                purposeEn = "Optional AI assistant inference routed strictly via secured HTTPS proxy",
                purposeFa = "هوش مصنوعی اختیاری (فقط از طریق پروکسی امن HTTPS، بدون کلید در APK)",
                required = false,
                configured = buildConfigGeminiValid || aiProxyTokenStored || controlPlaneHttpsConfigured,
                storageLocation = "Backend Secret Manager / Encrypted Vault ($PRIMARY_AI_PROXY_ALIAS)",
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
