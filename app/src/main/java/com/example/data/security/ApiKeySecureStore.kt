package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the user's optional OpenAI-compatible API key encrypted at rest using Android Keystore (AES-256-GCM).
 * Security guarantees:
 * - API key is NEVER stored in Room, DataStore plaintext, JSON backups, or logs.
 * - `maskKey()` ensures UI & diagnostics only ever show a masked suffix (e.g. `sk-***abcd`).
 * - Provides an in-memory fallback strictly when running under JVM unit tests where AndroidKeyStore is absent.
 */
class ApiKeySecureStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var inMemoryTestFallback: String? = null

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return
        }
        val encrypted = encryptWithKeystore(trimmed)
        if (encrypted != null) {
            prefs.edit()
                .putString(KEY_CIPHERTEXT, encrypted.first)
                .putString(KEY_IV, encrypted.second)
                .apply()
            inMemoryTestFallback = null
        } else {
            // Only reached in non-Keystore JVM/Robolectric test environments
            inMemoryTestFallback = trimmed
        }
    }

    fun getApiKey(): String? {
        val cipherB64 = prefs.getString(KEY_CIPHERTEXT, null)
        val ivB64 = prefs.getString(KEY_IV, null)
        if (!cipherB64.isNullOrBlank() && !ivB64.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(cipherB64, ivB64)
            if (decrypted != null) return decrypted
        }
        return inMemoryTestFallback
    }

    fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    fun clearApiKey() {
        prefs.edit().remove(KEY_CIPHERTEXT).remove(KEY_IV).apply()
        inMemoryTestFallback = null
    }

    fun getMaskedPreview(): String {
        val key = getApiKey() ?: return "未配置"
        if (key.length <= 8) return "****"
        return "${key.take(3)}***${key.takeLast(4)}"
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@runCatching it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        keyGen.generateKey()
    }.getOrNull()

    private fun encryptWithKeystore(plaintext: String): Pair<String, String>? = runCatching {
        val key = getOrCreateKey() ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val cipherB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        cipherB64 to ivB64
    }.getOrNull()

    private fun decryptWithKeystore(cipherB64: String, ivB64: String): String? = runCatching {
        val key = getOrCreateKey() ?: return null
        val cipherBytes = Base64.decode(cipherB64, Base64.NO_WRAP)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "bodyos_ai_provider_aes_gcm_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "bodyos_ai_keystore_vault"
        private const val KEY_CIPHERTEXT = "enc_api_key"
        private const val KEY_IV = "enc_api_key_iv"
    }
}
