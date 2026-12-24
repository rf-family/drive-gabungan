package io.github.xdrive.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Native vault cryptography:
 * - PBKDF2-HMAC-SHA256 (250,000 iterations) derives AES-256-GCM keys for app/file locks.
 * - Android Keystore wraps the active vault key for hardware-backed BiometricPrompt unlock.
 */
class CryptoVault(context: Context) {

    private val prefs = context.getSharedPreferences("dg_vault_store", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(str: String): ByteArray = Base64.decode(str, Base64.NO_WRAP)

    fun hasAppVault(): Boolean = prefs.contains("dg_vault")
    fun hasFileVault(): Boolean = prefs.contains("dg_fvault")

    fun deriveKey(password: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    fun seal(key: SecretKey, plainText: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return "${b64(iv)}.${b64(ct)}"
    }

    fun unseal(key: SecretKey, payload: String): String {
        val parts = payload.split(".")
        require(parts.size == 2) { "Format terenkripsi tidak valid" }
        val iv = unb64(parts[0])
        val ct = unb64(parts[1])
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    fun createVault(password: String, name: String): SecretKey {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)
        val check = seal(key, "ok")
        prefs.edit().putString(name, "${b64(salt)}:$check").apply()
        return key
    }

    fun tryKey(password: String, name: String): SecretKey? {
        val entry = prefs.getString(name, null) ?: return null
        val sep = entry.indexOf(':')
        if (sep <= 0) return null
        return try {
            val salt = unb64(entry.substring(0, sep))
            val check = entry.substring(sep + 1)
            val key = deriveKey(password, salt)
            if (unseal(key, check) == "ok") key else null
        } catch (_: Exception) {
            null
        }
    }

    fun getFailCount(): Int = prefs.getInt("dg_fail", 0)
    fun setFailCount(count: Int) {
        prefs.edit().putInt("dg_fail", count).apply()
    }

    fun saveSealed(key: SecretKey, name: String, value: String) {
        prefs.edit().putString(name, seal(key, value)).apply()
    }

    fun loadSealed(key: SecretKey, name: String): String? {
        val raw = prefs.getString(name, null) ?: return null
        return try {
            unseal(key, raw)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(name: String) {
        prefs.edit().remove(name).apply()
    }

    // ---- Hardware-backed Android Keystore wrapper for BiometricPrompt ----

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    fun isBiometricEnabled(): Boolean = prefs.contains("dg_bio_wrapped")

    fun saveBiometricKey(vaultKey: SecretKey) {
        val ksKey = getOrCreateKeystoreKey()
        val wrapped = seal(ksKey, b64(vaultKey.encoded))
        prefs.edit().putString("dg_bio_wrapped", wrapped).apply()
    }

    fun unlockWithBiometric(): SecretKey? {
        val wrapped = prefs.getString("dg_bio_wrapped", null) ?: return null
        return try {
            val ksKey = getOrCreateKeystoreKey()
            val rawB64 = unseal(ksKey, wrapped)
            val raw = unb64(rawB64)
            val key = SecretKeySpec(raw, "AES")
            // Verify against dg_vault
            val vaultEntry = prefs.getString("dg_vault", null) ?: return null
            val check = vaultEntry.substringAfter(':')
            if (unseal(key, check) == "ok") key else null
        } catch (_: Exception) {
            null
        }
    }

    fun clearBiometric() {
        prefs.edit().remove("dg_bio_wrapped").apply()
        try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) ks.deleteEntry(KEYSTORE_ALIAS)
        } catch (_: Exception) {
        }
    }

    fun clearAll() {
        clearBiometric()
        prefs.edit().clear().apply()
    }

    companion object {
        private const val ITERATIONS = 250_000
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "xdrive_bio_wrap_v1"
        const val APP_VAULT = "dg_vault"
        const val FILE_VAULT = "dg_fvault"
        const val KEY_ACCOUNTS = "dg_data"
        const val KEY_CLOUD_SESS = "dg_sbs"
        const val KEY_HISTORY = "dg_hist"
        const val KEY_POSITIONS = "dg_pos"
        const val KEY_FAVORITES = "dg_fav"
    }
}
