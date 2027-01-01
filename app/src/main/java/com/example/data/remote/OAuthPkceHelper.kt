package com.example.data.remote

import android.net.Uri
import android.util.Base64
import com.example.data.templates.AndroidProjectTemplates
import java.security.MessageDigest
import java.security.SecureRandom

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val redirectUri: String = AndroidProjectTemplates.DEFAULT_RELAY_CALLBACK_URI
)

object OAuthPkceHelper {
    private val secureRandom = SecureRandom()

    fun generateChallenge(): PkceChallenge {
        val verifierBytes = ByteArray(48)
        secureRandom.nextBytes(verifierBytes)
        val codeVerifier = base64UrlEncode(verifierBytes)

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = base64UrlEncode(digest)

        val stateBytes = ByteArray(24)
        secureRandom.nextBytes(stateBytes)
        val state = base64UrlEncode(stateBytes)

        return PkceChallenge(
            codeVerifier = codeVerifier,
            codeChallenge = codeChallenge,
            state = state
        )
    }

    fun buildAuthorizationUri(relayBaseUrl: String, pkce: PkceChallenge): Uri {
        val cleanBase = relayBaseUrl.trimEnd('/')
        return Uri.parse("$cleanBase/v1/auth/github/start").buildUpon()
            .appendQueryParameter("code_challenge", pkce.codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", pkce.state)
            .appendQueryParameter("redirect_uri", pkce.redirectUri)
            .build()
    }

    fun isSafeHttpsUrl(raw: String): Boolean {
        if (raw.isBlank()) return false
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        val host = uri.host.orEmpty()
        return (scheme == "https" || (scheme == "http" && (host == "10.0.2.2" || host == "localhost"))) && host.isNotBlank()
    }

    private fun base64UrlEncode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
