package com.minimikrotik.portal

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

private const val HASH_PREFIX = "pbkdf2$"
private const val ITERATIONS = 12000
private const val KEY_ALIAS = "mini_mikrotik_admin_key"

object Security {
    private var keystore: KeyStore? = null

    fun init(context: Context) {
        if (keystore != null) return
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!ks.containsAlias(KEY_ALIAS)) {
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                javax.crypto.KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                    .apply { init(spec) }.generateKey()
            }
            keystore = ks
        } catch (_: Exception) {
            keystore = null
        }
    }

    // ── كلمات مرور المستخدمين ────────────────────────────────────────────────

    fun isHashed(stored: String): Boolean = stored.startsWith(HASH_PREFIX)

    fun hashPassword(plain: String): String {
        if (plain.isBlank()) return ""
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val spec = PBEKeySpec(plain.toCharArray(), salt, ITERATIONS, 256)
        val hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return HASH_PREFIX + b64(salt) + "$" + b64(hash)
    }

    fun verifyPassword(stored: String, input: String): Boolean {
        if (stored.isBlank()) return input.isBlank()
        if (!isHashed(stored)) return stored == input // توافق مع البيانات القديمة
        val parts = stored.removePrefix(HASH_PREFIX).split("$", limit = 2)
        if (parts.size != 2) return false
        val salt = try { Base64.decode(parts[0], Base64.NO_WRAP) } catch (_: Exception) { return false }
        val expected = try { Base64.decode(parts[1], Base64.NO_WRAP) } catch (_: Exception) { return false }
        val spec = PBEKeySpec(input.toCharArray(), salt, ITERATIONS, expected.size * 8)
        val actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return MessageDigest.isEqual(expected, actual)
    }

    /** فاضي = خلي كلمة السر القديمة زي ما هي؛ يُستخدم عند التعديل. */
    fun passwordForSave(input: String, existing: String): String = when {
        input.isBlank() -> existing
        isHashed(input) -> input
        else -> hashPassword(input)
    }

    // ── رمز الأدمن ───────────────────────────────────────────────────────────

    fun encryptToken(plain: String): String {
        val ks = keystore ?: return "plain:$plain"
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, ks.getKey(KEY_ALIAS, null))
            b64(cipher.iv) + ":" + b64(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) {
            "plain:$plain"
        }
    }

    fun decryptToken(stored: String): String? {
        if (stored.startsWith("plain:")) return stored.removePrefix("plain:")
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return null
        val ks = keystore ?: return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ks.getKey(KEY_ALIAS, null), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
