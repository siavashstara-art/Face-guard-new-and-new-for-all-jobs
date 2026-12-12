package com.example.afrina.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.afrina.core.security.CoreAuthTokenState
import com.afrina.core.security.CoreTokenLifecycleRecord
import com.example.afrina.core.domain.VaultCryptoManager
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for local sensitive tokens & data encryption.
 * Enforces token expiration and revocation checks (fail-closed); keys never leave Keystore.
 */
class AndroidKeystoreVault(private val context: Context) : VaultCryptoManager {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun isHardwareVaultAvailable(): Boolean =
        runCatching {
            KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            true
        }.getOrDefault(false)

    override fun hasStoredCredential(alias: String): Boolean =
        prefs.contains(keyFor(alias)) &&
            prefs.contains(ivFor(alias)) &&
            !prefs.getBoolean(revokedFor(alias), false)

    override fun storeEncryptedCredential(alias: String, plaintext: String): Result<Unit> =
        storeEncryptedCredentialWithExpiry(alias, plaintext, expiresAtEpochMs = null)

    fun storeEncryptedCredentialWithExpiry(
        alias: String,
        plaintext: String,
        expiresAtEpochMs: Long? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Result<Unit> = runCatching {
        require(alias.isNotBlank()) { "Credential alias cannot be blank" }
        require(plaintext.isNotBlank()) { "Credential cannot be blank" }
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val editor = prefs.edit()
            .putString(keyFor(alias), Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .putString(ivFor(alias), Base64.encodeToString(iv, Base64.NO_WRAP))
            .putLong(issuedFor(alias), nowEpochMs)
            .putBoolean(revokedFor(alias), false)
        if (expiresAtEpochMs != null) {
            editor.putLong(expiresFor(alias), expiresAtEpochMs)
        } else {
            editor.remove(expiresFor(alias))
        }
        editor.apply()
    }

    fun getCredentialMetadata(alias: String): CoreTokenLifecycleRecord? {
        if (!prefs.contains(keyFor(alias))) return null
        val issuedAt = prefs.getLong(issuedFor(alias), 0L)
        val expiresAt = if (prefs.contains(expiresFor(alias))) prefs.getLong(expiresFor(alias), 0L) else null
        val revoked = prefs.getBoolean(revokedFor(alias), false)
        return CoreTokenLifecycleRecord(
            alias = alias,
            issuedAtEpochMs = issuedAt,
            expiresAtEpochMs = expiresAt,
            revoked = revoked,
        )
    }

    fun isCredentialValid(alias: String, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val meta = getCredentialMetadata(alias) ?: return false
        return meta.stateAt(nowEpochMs) == CoreAuthTokenState.VALID
    }

    fun revokeCredential(alias: String) {
        prefs.edit()
            .putBoolean(revokedFor(alias), true)
            .remove(keyFor(alias))
            .remove(ivFor(alias))
            .apply()
    }

    override fun readDecryptedCredentialMasked(alias: String): String? =
        readDecryptedCredentialMasked(alias, nowEpochMs = System.currentTimeMillis())

    fun readDecryptedCredentialMasked(alias: String, nowEpochMs: Long): String? =
        runCatching {
            if (!isCredentialValid(alias, nowEpochMs)) return null
            val encryptedB64 = prefs.getString(keyFor(alias), null) ?: return null
            val ivB64 = prefs.getString(ivFor(alias), null) ?: return null
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            val plain = String(
                cipher.doFinal(Base64.decode(encryptedB64, Base64.NO_WRAP)),
                StandardCharsets.UTF_8,
            )
            if (plain.length <= 6) {
                "••••••"
            } else {
                "${plain.take(3)}••••••${plain.takeLast(3)}"
            }
        }.getOrNull()

    /**
     * Resolves decrypted token strictly in memory for config-gated HTTPS transport authorization.
     * Fails closed when revoked or expired. Never pass this return value to logs, UI, or Room persistence.
     */
    internal fun readRuntimeCredentialForTransport(
        alias: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): String? =
        runCatching {
            if (!isCredentialValid(alias, nowEpochMs)) return null
            val encryptedB64 = prefs.getString(keyFor(alias), null) ?: return null
            val ivB64 = prefs.getString(ivFor(alias), null) ?: return null
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            String(
                cipher.doFinal(Base64.decode(encryptedB64, Base64.NO_WRAP)),
                StandardCharsets.UTF_8,
            ).takeIf { it.isNotBlank() }
        }.getOrNull()

    /**
     * Encrypts sensitive local data blobs (such as private user memories/notes) with AES-256-GCM.
     * Format: `v1:<iv_b64>:<ciphertext_b64>`
     */
    fun encryptSensitiveData(plaintext: String): Result<String> = runCatching {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8)), Base64.NO_WRAP)
        "v1:$ivB64:$ctB64"
    }

    fun decryptSensitiveData(cipherPackage: String): Result<String> = runCatching {
        val parts = cipherPackage.split(':')
        require(parts.size == 3 && parts[0] == "v1") { "Invalid encrypted payload envelope" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ct = Base64.decode(parts[2], Base64.NO_WRAP)
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        String(cipher.doFinal(ct), StandardCharsets.UTF_8)
    }

    override fun deleteCredential(alias: String) {
        prefs.edit()
            .remove(keyFor(alias))
            .remove(ivFor(alias))
            .remove(issuedFor(alias))
            .remove(expiresFor(alias))
            .remove(revokedFor(alias))
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun keyFor(alias: String) = "enc_$alias"
    private fun ivFor(alias: String) = "iv_$alias"
    private fun issuedFor(alias: String) = "issued_$alias"
    private fun expiresFor(alias: String) = "exp_$alias"
    private fun revokedFor(alias: String) = "rev_$alias"

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val MASTER_KEY_ALIAS = "afrina_vault_master_aes256"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val PREFS_NAME = "afrina_encrypted_vault_store"
    }
}
