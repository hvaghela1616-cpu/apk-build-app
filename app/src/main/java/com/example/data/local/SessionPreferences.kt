package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aibuild_prefs")

data class StoredPreferences(
    val githubUsername: String? = null,
    val githubAvatarUrl: String? = null,
    val selectedRepo: String? = null,
    val installationId: String? = null,
    val authMethod: String? = null,
    val defaultMinSdk: Int = 24,
    val defaultTargetSdk: Int = 35,
    val pendingPkceVerifier: String? = null,
    val pendingPkceState: String? = null
)

class SessionPreferences(private val context: Context) {

    private object Keys {
        val GITHUB_USERNAME = stringPreferencesKey("github_username")
        val GITHUB_AVATAR = stringPreferencesKey("github_avatar")
        val SELECTED_REPO = stringPreferencesKey("selected_repo")
        val INSTALLATION_ID = stringPreferencesKey("installation_id")
        val AUTH_METHOD = stringPreferencesKey("auth_method")
        val DEFAULT_MIN_SDK = intPreferencesKey("default_min_sdk")
        val DEFAULT_TARGET_SDK = intPreferencesKey("default_target_sdk")
        val PKCE_VERIFIER = stringPreferencesKey("pkce_verifier")
        val PKCE_STATE = stringPreferencesKey("pkce_state")
    }

    val preferencesFlow: Flow<StoredPreferences> = context.dataStore.data.map { prefs ->
        StoredPreferences(
            githubUsername = prefs[Keys.GITHUB_USERNAME],
            githubAvatarUrl = prefs[Keys.GITHUB_AVATAR],
            selectedRepo = prefs[Keys.SELECTED_REPO],
            installationId = prefs[Keys.INSTALLATION_ID],
            authMethod = prefs[Keys.AUTH_METHOD],
            defaultMinSdk = prefs[Keys.DEFAULT_MIN_SDK] ?: 24,
            defaultTargetSdk = prefs[Keys.DEFAULT_TARGET_SDK] ?: 35,
            pendingPkceVerifier = prefs[Keys.PKCE_VERIFIER],
            pendingPkceState = prefs[Keys.PKCE_STATE]
        )
    }

    suspend fun savePendingPkce(verifier: String, state: String) {
        context.dataStore.edit {
            it[Keys.PKCE_VERIFIER] = verifier
            it[Keys.PKCE_STATE] = state
        }
    }

    suspend fun clearPendingPkce() {
        context.dataStore.edit {
            it.remove(Keys.PKCE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
    }

    suspend fun saveConnectedProfile(
        username: String,
        avatarUrl: String?,
        installationId: String?,
        authMethod: String
    ) {
        context.dataStore.edit {
            it[Keys.GITHUB_USERNAME] = username
            it[Keys.AUTH_METHOD] = authMethod
            if (avatarUrl != null) it[Keys.GITHUB_AVATAR] = avatarUrl else it.remove(Keys.GITHUB_AVATAR)
            if (installationId != null) it[Keys.INSTALLATION_ID] = installationId else it.remove(Keys.INSTALLATION_ID)
        }
    }

    suspend fun saveSelectedRepo(repoFullName: String) {
        context.dataStore.edit {
            it[Keys.SELECTED_REPO] = repoFullName
        }
    }

    suspend fun saveSdkDefaults(minSdk: Int, targetSdk: Int) {
        context.dataStore.edit {
            it[Keys.DEFAULT_MIN_SDK] = minSdk
            it[Keys.DEFAULT_TARGET_SDK] = targetSdk
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit {
            it.remove(Keys.GITHUB_USERNAME)
            it.remove(Keys.GITHUB_AVATAR)
            it.remove(Keys.SELECTED_REPO)
            it.remove(Keys.INSTALLATION_ID)
            it.remove(Keys.AUTH_METHOD)
            it.remove(Keys.PKCE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
    }
}
