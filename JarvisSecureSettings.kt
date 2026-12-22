package com.yugilux.jarvisvoz

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the API key encrypted with a non-exportable Android Keystore AES key. */
object JarvisSecureSettings {
    private const val PREFS = "jarvis_settings"
    private const val KEY_ALIAS = "jarvis_api_key_v1"
    private const val KEY_CIPHER = "api_key_ciphertext"
    private const val KEY_ENDPOINT = "api_endpoint"
    private const val KEY_MODEL = "api_model"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun endpoint(context: Context): String =
        prefs(context).getString(KEY_ENDPOINT, "https://openrouter.ai/api/v1/chat/completions") ?: ""

    fun model(context: Context): String = prefs(context).getString(KEY_MODEL, "") ?: ""

    fun hasApiKey(context: Context): Boolean = prefs(context).contains(KEY_CIPHER)

    fun save(context: Context, endpoint: String, model: String, apiKey: String) {
        require(endpoint.startsWith("https://", ignoreCase = true)) { "A URL da IA precisa usar HTTPS." }
        require(model.isNotBlank()) { "Informe o nome do modelo." }
        val editor = prefs(context).edit()
            .putString(KEY_ENDPOINT, endpoint.trim())
            .putString(KEY_MODEL, model.trim())
        if (apiKey.isNotBlank()) editor.putString(KEY_CIPHER, encrypt(apiKey.trim()))
        editor.apply()
    }

    fun apiKey(context: Context): String {
        val encoded = prefs(context).getString(KEY_CIPHER, null) ?: return ""
        return decrypt(encoded)
    }

    fun forgetApiKey(context: Context) {
        prefs(context).edit().remove(KEY_CIPHER).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun getSecretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteBuffer.allocate(iv.size + encrypted.size).put(iv).put(encrypted).array()
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        require(bytes.size > 12) { "A chave salva está inválida. Salve-a novamente." }
        val iv = bytes.copyOfRange(0, 12)
        val encrypted = bytes.copyOfRange(12, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }
}
