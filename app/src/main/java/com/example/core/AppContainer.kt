package com.example.core

import android.content.Context
import com.example.data.ai.PromptProjectGenerator
import com.example.data.download.ApkDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.KeystoreSecretBox
import com.example.data.local.SessionPreferences
import com.example.data.remote.DirectGitHubApiClient
import com.example.data.remote.OAuthPkceHelper
import com.example.data.remote.RateLimitSnapshot
import com.example.data.remote.RelayApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val preferences: SessionPreferences = SessionPreferences(appContext)
    val secretBox: KeystoreSecretBox = KeystoreSecretBox(appContext)
    val promptGenerator: PromptProjectGenerator = PromptProjectGenerator()
    val apkDownloadManager: ApkDownloadManager = ApkDownloadManager(appContext)

    private val _sessionToken = MutableStateFlow<String?>(secretBox.readToken())
    val sessionToken = _sessionToken.asStateFlow()

    private val _rateLimit = MutableStateFlow(RateLimitSnapshot(null, null))
    val rateLimit = _rateLimit.asStateFlow()

    val relayBaseUrl: String = readBuildConfigField("OAUTH_RELAY_BASE_URL")
    val githubOAuthClientId: String = readBuildConfigField("GITHUB_OAUTH_CLIENT_ID")

    val isRelayConfigured: Boolean
        get() = OAuthPkceHelper.isSafeHttpsUrl(relayBaseUrl)

    val relayApiClient: RelayApiClient = RelayApiClient(
        baseUrlProvider = { relayBaseUrl },
        sessionTokenProvider = { _sessionToken.value },
        onRateLimitUpdated = { _rateLimit.value = it }
    )

    val directGitHubClient: DirectGitHubApiClient = DirectGitHubApiClient(
        tokenProvider = { _sessionToken.value },
        onRateLimitUpdated = { _rateLimit.value = it }
    )

    fun updateSessionToken(token: String?, persistEncrypted: Boolean = false) {
        _sessionToken.value = token
        if (persistEncrypted && !token.isNullOrBlank()) {
            secretBox.saveToken(token)
        } else if (token.isNullOrBlank()) {
            secretBox.clearToken()
        }
    }

    private fun readBuildConfigField(name: String): String {
        return try {
            val field = com.example.BuildConfig::class.java.getField(name)
            (field.get(null) as? String).orEmpty().trim()
        } catch (_: Exception) {
            ""
        }
    }
}
