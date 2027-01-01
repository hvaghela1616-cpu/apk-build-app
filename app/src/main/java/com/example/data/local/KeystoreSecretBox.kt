package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "KeystoreSecretBox"
private const val PREFS_NAME = "aibuild_secure_vault"
private const val KEY_ALIAS = "aibuild_github_token_aes_key"
private const val FIELD_CIPHERTEXT = "gh_tok_ct"
private const val FIELD_IV = "gh_tok_iv"

/**
 * Encrypts the user's optional GitHub access token using Android Keystore AES-256-GCM.
 * Never logs or persists plaintext tokens.
 */
class KeystoreSecretBox(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    @Volatile
    private var memoryFallback: String? = null

    fun saveToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            clearToken()
            return
        }
        memoryFallback = clean
        try {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ct = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(FIELD_CIPHERTEXT, Base64.encodeToString(ct, Base64.NO_WRAP))
                .putString(FIELD_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
        } catch (e: Exception) {
            // In non-Keystore JVM test environments, keep token strictly in memory only.
            Log.w(TAG, "Keystore unavailable; holding token in memory only.", e)
        }
    }

    fun readToken(): String? {
        memoryFallback?.let { return it }
        val ctB64 = prefs.getString(FIELD_CIPHERTEXT, null) ?: return null
        val ivB64 = prefs.getString(FIELD_IV, null) ?: return null
        return try {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            val plain = cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP))
            String(plain, Charsets.UTF_8).also { memoryFallback = it }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decrypt stored token; clearing.", e)
            clearToken()
            null
        }
    }

    fun clearToken() {
        memoryFallback = null
        prefs.edit().remove(FIELD_CIPHERTEXT).remove(FIELD_IV).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }
}
