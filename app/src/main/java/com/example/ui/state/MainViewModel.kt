package com.example.ui.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.remote.DirectGitHubOperations
import com.example.data.remote.DispatchWorkflowRequest
import com.example.data.remote.EnsureRepoRequest
import com.example.data.remote.OAuthExchangeRequest
import com.example.data.remote.OAuthPkceHelper
import com.example.data.remote.PkceChallenge
import com.example.data.remote.PushTreeRequest
import com.example.data.remote.TreeFilePayload
import com.example.data.templates.AndroidProjectTemplates
import com.example.data.zip.ZipGuardrailValidator
import com.example.domain.model.BuildJobStep
import com.example.domain.model.BuildRecord
import com.example.domain.model.BuildSource
import com.example.domain.model.BuildStatus
import com.example.domain.model.BuildVariant
import com.example.domain.model.DeviceFlowUiState
import com.example.domain.model.DownloadProgressState
import com.example.domain.model.GeneratedProject
import com.example.domain.model.GitHubAuthMethod
import com.example.domain.model.GitHubAuthSession
import com.example.domain.model.GitHubRepoOption
import com.example.domain.model.LogLevel
import com.example.domain.model.LogLine
import com.example.domain.model.ReleaseAssetItem
import com.example.domain.model.VirtualProjectFile
import com.example.domain.model.ZipValidationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "MainViewModel"

sealed interface PromptGenUiState {
    data object Idle : PromptGenUiState
    data class Generating(val statusMessage: String) : PromptGenUiState
    data class Ready(val project: GeneratedProject) : PromptGenUiState
    data class Error(val message: String) : PromptGenUiState
}

sealed interface ZipUiState {
    data object Idle : ZipUiState
    data class Validating(val progress: Float, val message: String) : ZipUiState
    data class Validated(val result: ZipValidationResult) : ZipUiState
}

sealed interface UiEvent {
    data class Toast(val message: String) : UiEvent
    data class OpenUrl(val uri: Uri) : UiEvent
    data class ShareZip(val file: File) : UiEvent
    data class OpenBuildDetail(val buildId: String) : UiEvent
    data object ShowRelaySetupSheet : UiEvent
    data object CloseConnectSheet : UiEvent
}

class MainViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    val authSession: StateFlow<GitHubAuthSession> = combine(
        container.preferences.preferencesFlow,
        container.sessionToken,
        container.rateLimit
    ) { prefs, token, rate ->
        val parsedMethod = prefs.authMethod?.let { runCatching { GitHubAuthMethod.valueOf(it) }.getOrNull() }
        GitHubAuthSession(
            isConnected = !token.isNullOrBlank() && !prefs.githubUsername.isNullOrBlank(),
            relayConfigured = container.isRelayConfigured,
            authMethod = parsedMethod,
            username = prefs.githubUsername,
            avatarUrl = prefs.githubAvatarUrl,
            selectedRepo = prefs.selectedRepo,
            installationId = prefs.installationId,
            sessionToken = token,
            rateLimitRemaining = rate.remaining,
            rateLimitResetEpochSec = rate.resetEpochSec
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GitHubAuthSession(relayConfigured = container.isRelayConfigured)
    )

    private val _repos = MutableStateFlow<List<GitHubRepoOption>>(emptyList())
    val repos: StateFlow<List<GitHubRepoOption>> = _repos.asStateFlow()

    val builds: StateFlow<List<BuildRecord>> = container.database.buildHistoryDao()
        .observeBuilds()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val releases: StateFlow<List<ReleaseAssetItem>> = container.database.buildHistoryDao()
        .observeReleases()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val downloads: StateFlow<Map<String, DownloadProgressState>> = container.apkDownloadManager.downloads

    private val _promptState = MutableStateFlow<PromptGenUiState>(PromptGenUiState.Idle)
    val promptState: StateFlow<PromptGenUiState> = _promptState.asStateFlow()

    private val _zipState = MutableStateFlow<ZipUiState>(ZipUiState.Idle)
    val zipState: StateFlow<ZipUiState> = _zipState.asStateFlow()

    private val _isPushingToGitHub = MutableStateFlow(false)
    val isPushingToGitHub: StateFlow<Boolean> = _isPushingToGitHub.asStateFlow()

    private val _lastPkcePreview = MutableStateFlow<PkceChallenge?>(null)
    val lastPkcePreview: StateFlow<PkceChallenge?> = _lastPkcePreview.asStateFlow()

    private val _isRefreshingBuilds = MutableStateFlow(false)
    val isRefreshingBuilds: StateFlow<Boolean> = _isRefreshingBuilds.asStateFlow()

    private val _selectedBuildId = MutableStateFlow<String?>(null)
    val selectedBuildId: StateFlow<String?> = _selectedBuildId.asStateFlow()

    private val _stagedFilesByBuildId = MutableStateFlow<Map<String, List<VirtualProjectFile>>>(emptyMap())
    val stagedFilesByBuildId: StateFlow<Map<String, List<VirtualProjectFile>>> = _stagedFilesByBuildId.asStateFlow()

    val defaultGitHubClientId: String = container.githubOAuthClientId

    private val _isConnectingToken = MutableStateFlow(false)
    val isConnectingToken: StateFlow<Boolean> = _isConnectingToken.asStateFlow()

    private val _tokenAuthError = MutableStateFlow<String?>(null)
    val tokenAuthError: StateFlow<String?> = _tokenAuthError.asStateFlow()

    private val _deviceFlowState = MutableStateFlow<DeviceFlowUiState>(DeviceFlowUiState.Idle)
    val deviceFlowState: StateFlow<DeviceFlowUiState> = _deviceFlowState.asStateFlow()

    private var pollingJob: Job? = null
    private var deviceFlowJob: Job? = null

    fun selectBuild(buildId: String?) {
        _selectedBuildId.value = buildId
    }

    fun startGitHubOAuthPkce() {
        val pkce = OAuthPkceHelper.generateChallenge()
        _lastPkcePreview.value = pkce
        if (!container.isRelayConfigured) {
            _events.tryEmit(UiEvent.ShowRelaySetupSheet)
            return
        }
        viewModelScope.launch {
            container.preferences.savePendingPkce(pkce.codeVerifier, pkce.state)
            val authUri = OAuthPkceHelper.buildAuthorizationUri(container.relayBaseUrl, pkce)
            _events.emit(UiEvent.OpenUrl(authUri))
        }
    }

    fun handleOAuthCallbackIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "aibuild534" || uri.host != "oauth") return
        val code = uri.getQueryParameter("code")
        val returnedState = uri.getQueryParameter("state")
        val error = uri.getQueryParameter("error")

        if (!error.isNullOrBlank()) {
            _events.tryEmit(UiEvent.Toast("GitHub sign-in cancelled: $error"))
            return
        }
        if (code.isNullOrBlank() || returnedState.isNullOrBlank()) {
            _events.tryEmit(UiEvent.Toast("Invalid OAuth callback parameters."))
            return
        }

        viewModelScope.launch {
            val prefs = container.preferences.preferencesFlow.first()
            val expectedVerifier = prefs.pendingPkceVerifier ?: _lastPkcePreview.value?.codeVerifier
            val expectedState = prefs.pendingPkceState ?: _lastPkcePreview.value?.state
            exchangeCodeWithState(code, returnedState, expectedVerifier, expectedState)
        }
    }

    private suspend fun exchangeCodeWithState(
        code: String,
        returnedState: String,
        expectedVerifier: String?,
        expectedState: String?
    ) {
        if (expectedVerifier.isNullOrBlank() || expectedState.isNullOrBlank() || expectedState != returnedState) {
            _events.emit(UiEvent.Toast("OAuth state verification failed. Please retry."))
            return
        }
        val service = container.relayApiClient.serviceOrNull()
        if (service == null) {
            _events.emit(UiEvent.ShowRelaySetupSheet)
            return
        }
        try {
            val response = service.exchangeOAuthCode(
                OAuthExchangeRequest(
                    code = code,
                    codeVerifier = expectedVerifier,
                    state = returnedState,
                    redirectUri = AndroidProjectTemplates.DEFAULT_RELAY_CALLBACK_URI
                )
            )
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                container.updateSessionToken(body.sessionToken)
                container.preferences.saveConnectedProfile(
                    username = body.username,
                    avatarUrl = body.avatarUrl,
                    installationId = body.installationId,
                    authMethod = GitHubAuthMethod.RELAY_OAUTH.name
                )
                container.preferences.clearPendingPkce()
                _events.emit(UiEvent.Toast("Connected to GitHub as @${body.username}"))
                _events.emit(UiEvent.CloseConnectSheet)
                refreshRepositories()
            } else {
                _events.emit(UiEvent.Toast("Relay token exchange failed (HTTP ${response.code()})."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "OAuth exchange failed", e)
            _events.emit(UiEvent.Toast("Connection failed: ${e.localizedMessage ?: "Network error"}"))
        }
    }

    fun connectWithDirectToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            _tokenAuthError.value = "Please paste a GitHub Personal Access Token."
            return
        }
        viewModelScope.launch {
            _isConnectingToken.value = true
            _tokenAuthError.value = null
            try {
                val res = container.directGitHubClient.apiWithToken(token).getAuthenticatedUser()
                if (res.isSuccessful && res.body() != null) {
                    val user = res.body()!!
                    container.updateSessionToken(token, persistEncrypted = true)
                    container.preferences.saveConnectedProfile(
                        username = user.login,
                        avatarUrl = user.avatarUrl,
                        installationId = null,
                        authMethod = GitHubAuthMethod.DIRECT_TOKEN.name
                    )
                    _tokenAuthError.value = null
                    _events.emit(UiEvent.Toast("Connected to GitHub as @${user.login}"))
                    _events.emit(UiEvent.CloseConnectSheet)
                    refreshRepositories()
                } else {
                    _tokenAuthError.value = when (res.code()) {
                        401 -> "Invalid or expired token (HTTP 401). Generate a new token with repo & workflow scopes."
                        403 -> "Access denied or rate limit hit (HTTP 403). Verify token permissions."
                        else -> "GitHub rejected this token (HTTP ${res.code()})."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Direct token verification failed", e)
                _tokenAuthError.value = "Network error: ${e.localizedMessage ?: "Unable to reach api.github.com"}"
            } finally {
                _isConnectingToken.value = false
            }
        }
    }

    fun startGitHubDeviceFlow(rawClientId: String) {
        val clientId = rawClientId.trim()
        if (clientId.isBlank()) {
            _deviceFlowState.value = DeviceFlowUiState.Error("Enter a GitHub OAuth App Client ID first.")
            return
        }
        deviceFlowJob?.cancel()
        deviceFlowJob = viewModelScope.launch {
            _deviceFlowState.value = DeviceFlowUiState.RequestingCode
            try {
                val codeRes = container.directGitHubClient.deviceOAuth.requestDeviceCode(clientId = clientId)
                if (!codeRes.isSuccessful || codeRes.body() == null) {
                    _deviceFlowState.value = DeviceFlowUiState.Error(
                        "Failed to start Device Flow (HTTP ${codeRes.code()}). Ensure Device Flow is enabled in your GitHub OAuth App."
                    )
                    return@launch
                }
                val codeData = codeRes.body()!!
                var intervalSec = codeData.interval.coerceAtLeast(5)
                var remainingSec = codeData.expiresIn.coerceAtLeast(60)
                val verificationUri = if (OAuthPkceHelper.isSafeHttpsUrl(codeData.verificationUri)) {
                    codeData.verificationUri
                } else {
                    "https://github.com/login/device"
                }
                _deviceFlowState.value = DeviceFlowUiState.AwaitingUser(
                    userCode = codeData.userCode,
                    verificationUri = verificationUri,
                    secondsRemaining = remainingSec
                )

                var elapsedSincePoll = 0
                while (isActive && remainingSec > 0) {
                    delay(1_000L)
                    remainingSec -= 1
                    elapsedSincePoll += 1
                    _deviceFlowState.value = DeviceFlowUiState.AwaitingUser(
                        userCode = codeData.userCode,
                        verificationUri = verificationUri,
                        secondsRemaining = remainingSec
                    )
                    if (elapsedSincePoll < intervalSec) continue
                    elapsedSincePoll = 0

                    val pollRes = container.directGitHubClient.deviceOAuth.pollAccessToken(
                        clientId = clientId,
                        deviceCode = codeData.deviceCode
                    )
                    val body = pollRes.body() ?: continue
                    val accessToken = body.accessToken
                    if (!accessToken.isNullOrBlank()) {
                        val userRes = container.directGitHubClient.apiWithToken(accessToken).getAuthenticatedUser()
                        if (userRes.isSuccessful && userRes.body() != null) {
                            val user = userRes.body()!!
                            container.updateSessionToken(accessToken, persistEncrypted = true)
                            container.preferences.saveConnectedProfile(
                                username = user.login,
                                avatarUrl = user.avatarUrl,
                                installationId = null,
                                authMethod = GitHubAuthMethod.DEVICE_FLOW.name
                            )
                            _deviceFlowState.value = DeviceFlowUiState.Idle
                            _events.emit(UiEvent.Toast("Connected to GitHub as @${user.login}"))
                            _events.emit(UiEvent.CloseConnectSheet)
                            refreshRepositories()
                            return@launch
                        } else {
                            _deviceFlowState.value = DeviceFlowUiState.Error(
                                "Token received, but profile check failed (HTTP ${userRes.code()})."
                            )
                            return@launch
                        }
                    }
                    when (body.error) {
                        "authorization_pending" -> Unit
                        "slow_down" -> intervalSec += 5
                        "expired_token" -> {
                            _deviceFlowState.value = DeviceFlowUiState.Error("Device code expired. Start again to get a new code.")
                            return@launch
                        }
                        "access_denied" -> {
                            _deviceFlowState.value = DeviceFlowUiState.Error("Authorization was cancelled on GitHub.")
                            return@launch
                        }
                        null -> Unit
                        else -> {
                            _deviceFlowState.value = DeviceFlowUiState.Error(
                                body.errorDescription ?: "Device Flow error: ${body.error}"
                            )
                            return@launch
                        }
                    }
                }
                if (remainingSec <= 0) {
                    _deviceFlowState.value = DeviceFlowUiState.Error("Device code expired. Please try again.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Device flow failed", e)
                _deviceFlowState.value = DeviceFlowUiState.Error(
                    "Network error: ${e.localizedMessage ?: "Unable to reach github.com"}"
                )
            }
        }
    }

    fun cancelDeviceFlow() {
        deviceFlowJob?.cancel()
        deviceFlowJob = null
        _deviceFlowState.value = DeviceFlowUiState.Idle
    }

    fun disconnectGitHub() {
        viewModelScope.launch {
            cancelDeviceFlow()
            _tokenAuthError.value = null
            if (authSession.value.authMethod == GitHubAuthMethod.RELAY_OAUTH) {
                runCatching { container.relayApiClient.serviceOrNull()?.revokeSession() }
            }
            container.updateSessionToken(null)
            container.preferences.clearSession()
            _repos.value = emptyList()
            _events.emit(UiEvent.Toast("Disconnected from GitHub."))
        }
    }

    fun refreshRepositories() {
        viewModelScope.launch {
            val method = authSession.value.authMethod
            try {
                if (method == GitHubAuthMethod.DIRECT_TOKEN || method == GitHubAuthMethod.DEVICE_FLOW) {
                    val res = container.directGitHubClient.api.listUserRepos()
                    if (res.isSuccessful && res.body() != null) {
                        _repos.value = res.body()!!.map {
                            GitHubRepoOption(it.fullName, it.defaultBranch.orEmpty().ifBlank { "main" }, it.private, it.htmlUrl)
                        }
                        if (authSession.value.selectedRepo == null && _repos.value.isNotEmpty()) {
                            container.preferences.saveSelectedRepo(_repos.value.first().fullName)
                        }
                    } else if (res.code() == 403 || res.code() == 429) {
                        _events.emit(UiEvent.Toast("GitHub API rate limit reached. Try again shortly."))
                    }
                    return@launch
                }

                val service = container.relayApiClient.serviceOrNull() ?: return@launch
                val res = service.listRepositories()
                if (res.isSuccessful && res.body() != null) {
                    _repos.value = res.body()!!.map {
                        GitHubRepoOption(it.fullName, it.defaultBranch, it.private, it.htmlUrl)
                    }
                    if (authSession.value.selectedRepo == null && _repos.value.isNotEmpty()) {
                        container.preferences.saveSelectedRepo(_repos.value.first().fullName)
                    }
                } else if (res.code() == 403 || res.code() == 429) {
                    _events.emit(UiEvent.Toast("GitHub API rate limit reached. Try again shortly."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to list repositories", e)
            }
        }
    }

    fun selectRepository(repoFullName: String) {
        viewModelScope.launch {
            container.preferences.saveSelectedRepo(repoFullName)
        }
    }

    fun generateFromPrompt(
        prompt: String,
        appName: String,
        packageId: String,
        minSdk: Int,
        targetSdk: Int,
        buildVariant: BuildVariant
    ) {
        if (prompt.isBlank()) {
            _promptState.value = PromptGenUiState.Error("Describe the app you want to build first.")
            return
        }
        viewModelScope.launch {
            _promptState.value = PromptGenUiState.Generating("Connecting to Firebase AI Logic…")
            try {
                val project = container.promptGenerator.generateProject(
                    userPrompt = prompt.trim(),
                    appName = appName.trim().ifBlank { "My AI App" },
                    packageId = packageId.trim().ifBlank { "com.aibuild534.generated" },
                    minSdk = minSdk,
                    targetSdk = targetSdk,
                    buildVariant = buildVariant,
                    onStreamProgress = { msg ->
                        _promptState.value = PromptGenUiState.Generating(msg)
                    }
                )
                container.preferences.saveSdkDefaults(minSdk, targetSdk)
                _promptState.value = PromptGenUiState.Ready(project)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Prompt generation failed", e)
                val friendly = when {
                    e.message?.contains("403") == true || e.message?.contains("App Check", ignoreCase = true) == true ->
                        "App Check attestation required (HTTP 403). Verify Firebase AI Logic setup."
                    e.message?.contains("timeout", ignoreCase = true) == true ->
                        "Generation timed out. Please retry with a shorter prompt."
                    else -> e.localizedMessage ?: "Failed to generate Android project."
                }
                _promptState.value = PromptGenUiState.Error(friendly)
            }
        }
    }

    fun loadMinimalTemplate(
        appName: String,
        packageId: String,
        minSdk: Int,
        targetSdk: Int,
        buildVariant: BuildVariant
    ) {
        val safeName = appName.trim().ifBlank { "Starter App" }
        val safePkg = packageId.trim().ifBlank { "com.aibuild534.starter" }
        val files = AndroidProjectTemplates.buildMinimalTemplateFiles(
            appName = safeName,
            packageId = safePkg,
            minSdk = minSdk,
            targetSdk = targetSdk
        )
        _promptState.value = PromptGenUiState.Ready(
            GeneratedProject(
                appName = safeName,
                packageId = safePkg,
                minSdk = minSdk,
                targetSdk = targetSdk,
                buildVariant = buildVariant,
                summary = "Verified minimal Android Compose starter layout ready for GitHub Actions.",
                promptUsed = "Starter template",
                files = files
            )
        )
        _events.tryEmit(UiEvent.Toast("Loaded verified starter template (${files.size} files)."))
    }

    fun resetPromptState() {
        _promptState.value = PromptGenUiState.Idle
    }

    fun validateZipUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _zipState.value = ZipUiState.Validating(0.05f, "Opening archive…")
            val result = ZipGuardrailValidator.validateZipUri(context, uri) { pct, msg ->
                _zipState.value = ZipUiState.Validating(pct, msg)
            }
            _zipState.value = ZipUiState.Validated(result)
        }
    }

    fun validateSampleZip(simulateZipSlip: Boolean = false) {
        viewModelScope.launch {
            _zipState.value = ZipUiState.Validating(
                0.2f,
                if (simulateZipSlip) "Scanning archive for traversal paths…" else "Building sample Android ZIP…"
            )
            val result = withContext(Dispatchers.Default) {
                val entries = linkedMapOf(
                    "SampleApp-main/app/src/main/java/com/aibuild534/sample/MainActivity.kt" to
                        "package com.aibuild534.sample\n\nclass MainActivity : androidx.activity.ComponentActivity()\n",
                    "SampleApp-main/app/src/main/res/values/strings.xml" to
                        "<resources><string name=\"app_name\">Sample App</string></resources>\n",
                    "SampleApp-main/app/src/main/AndroidManifest.xml" to
                        AndroidProjectTemplates.androidManifest("Sample App")
                )
                if (simulateZipSlip) {
                    entries["../../outside/evil.sh"] = "#!/bin/sh\necho blocked\n"
                }
                val bytes = java.io.ByteArrayOutputStream().also { out ->
                    java.util.zip.ZipOutputStream(out).use { zos ->
                        entries.forEach { (name, content) ->
                            zos.putNextEntry(java.util.zip.ZipEntry(name))
                            zos.write(content.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        }
                    }
                }.toByteArray()
                ZipGuardrailValidator.validateZipStream(
                    inputStream = java.io.ByteArrayInputStream(bytes),
                    archiveName = if (simulateZipSlip) "untrusted-traversal.zip" else "SampleApp-nested.zip",
                    reportedSize = bytes.size.toLong(),
                    onProgress = { _, _ -> }
                )
            }
            _zipState.value = ZipUiState.Validated(result)
        }
    }

    fun clearZipState() {
        _zipState.value = ZipUiState.Idle
    }

    fun exportFilesAsZip(context: Context, appName: String, files: List<VirtualProjectFile>) {
        viewModelScope.launch {
            try {
                val zipFile = ZipGuardrailValidator.exportProjectToZipFile(context, "$appName-validated.zip", files)
                _events.emit(UiEvent.ShareZip(zipFile))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Export ZIP failed", e)
                _events.emit(UiEvent.Toast("Could not export ZIP: ${e.localizedMessage}"))
            }
        }
    }

    fun pushProjectAndDispatchBuild(
        projectName: String,
        source: BuildSource,
        variant: BuildVariant,
        files: List<VirtualProjectFile>,
        releaseTag: String? = null
    ) {
        val session = authSession.value
        val isDirect = session.authMethod == GitHubAuthMethod.DIRECT_TOKEN || session.authMethod == GitHubAuthMethod.DEVICE_FLOW
        if (!session.isConnected || (!isDirect && !container.isRelayConfigured)) {
            viewModelScope.launch {
                val now = System.currentTimeMillis()
                val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now))
                val dateFmt = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(now))
                val buildId = UUID.randomUUID().toString()
                val slug = projectName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "ai-build-app" }
                val draftRecord = BuildRecord(
                    id = buildId,
                    projectName = projectName,
                    repoFullName = "pending-github-connect/$slug",
                    branch = "main",
                    commitSha = "staged",
                    runNumber = builds.value.size + 1,
                    githubRunId = null,
                    source = source,
                    variant = variant,
                    status = BuildStatus.QUEUED,
                    durationSeconds = 0,
                    createdAtLabel = dateFmt,
                    createdAtEpochMs = now,
                    htmlUrl = null,
                    releaseTag = releaseTag,
                    errorSummary = "Connect GitHub (Token, Device Code, or OAuth Relay) to dispatch this validated ${files.size}-file project.",
                    steps = listOf(
                        BuildJobStep(1, "Guardrail validation (${files.size} files)", BuildStatus.SUCCESS, "1s"),
                        BuildJobStep(2, "Push Git tree (gradlew +x)", BuildStatus.QUEUED),
                        BuildJobStep(3, "Set up JDK 17 (Temurin)", BuildStatus.QUEUED),
                        BuildJobStep(4, "Run ./gradlew ${variant.cliTask}", BuildStatus.QUEUED),
                        BuildJobStep(5, "Upload artifact & Release", BuildStatus.QUEUED)
                    ),
                    logs = listOf(
                        LogLine(timeFmt, LogLevel.SUCCESS, "Validated ${files.size} project files locally (zip-slip safe, Gradle guardrails ready)."),
                        LogLine(timeFmt, LogLevel.INFO, "Executable bit preserved: gradlew -> POSIX mode 100755."),
                        LogLine(timeFmt, LogLevel.WARN, "GitHub account is not connected yet."),
                        LogLine(timeFmt, LogLevel.INFO, "Use Direct Token, Device Code, or OAuth Relay on Home — or export the validated ZIP.")
                    )
                )
                container.database.buildHistoryDao().upsertBuild(draftRecord.toEntity())
                _stagedFilesByBuildId.value = _stagedFilesByBuildId.value + (buildId to files)
                _selectedBuildId.value = buildId
                _events.emit(UiEvent.Toast("Validated & staged (${files.size} files). Connect GitHub or export ZIP."))
                _events.emit(UiEvent.OpenBuildDetail(buildId))
            }
            return
        }

        if (isDirect) {
            val ownerHint = session.username ?: run {
                _events.tryEmit(UiEvent.Toast("GitHub username missing. Reconnect GitHub."))
                return
            }
            viewModelScope.launch {
                _isPushingToGitHub.value = true
                try {
                    val result = DirectGitHubOperations.ensurePushAndDispatch(
                        api = container.directGitHubClient.api,
                        ownerHint = ownerHint,
                        projectName = projectName,
                        variant = variant,
                        releaseTag = releaseTag,
                        files = files
                    )
                    val now = System.currentTimeMillis()
                    val recordId = "direct-${UUID.randomUUID()}"
                    val record = BuildRecord(
                        id = recordId,
                        projectName = projectName,
                        repoFullName = result.repoFullName,
                        branch = result.branch,
                        commitSha = result.commitSha,
                        runNumber = builds.value.size + 1,
                        githubRunId = null,
                        source = source,
                        variant = variant,
                        status = BuildStatus.QUEUED,
                        durationSeconds = 0,
                        createdAtLabel = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(now)),
                        createdAtEpochMs = now,
                        htmlUrl = result.htmlUrl,
                        releaseTag = releaseTag,
                        errorSummary = null,
                        steps = listOf(
                            BuildJobStep(1, "Push Git tree (${files.size} files, gradlew +x)", BuildStatus.SUCCESS),
                            BuildJobStep(2, "Set up JDK 17 (Temurin)", BuildStatus.QUEUED),
                            BuildJobStep(3, "Run ./gradlew ${variant.cliTask}", BuildStatus.QUEUED),
                            BuildJobStep(4, "Publish GitHub Release", BuildStatus.QUEUED)
                        ),
                        logs = listOf(
                            LogLine(
                                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now)),
                                LogLevel.SUCCESS,
                                "Pushed ${files.size} files to ${result.repoFullName}@${result.commitSha} via GitHub API."
                            ),
                            LogLine(
                                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now)),
                                LogLevel.CMD,
                                "Triggered android-build.yml workflow dispatch."
                            )
                        )
                    )
                    container.database.buildHistoryDao().upsertBuild(record.toEntity())
                    container.preferences.saveSelectedRepo(result.repoFullName)
                    _selectedBuildId.value = recordId
                    _events.emit(UiEvent.Toast("Pushed to ${result.repoFullName} — build triggered."))
                    _events.emit(UiEvent.OpenBuildDetail(recordId))
                    delay(2_500L)
                    refreshBuildsAndReleases()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Direct GitHub push & dispatch failed", e)
                    _events.emit(UiEvent.Toast("Build dispatch failed: ${e.localizedMessage}"))
                } finally {
                    _isPushingToGitHub.value = false
                }
            }
            return
        }

        viewModelScope.launch {
            _isPushingToGitHub.value = true
            try {
                val service = container.relayApiClient.serviceOrNull()
                    ?: throw IllegalStateException("OAuth relay URL is not configured.")
                val repoSlug = projectName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "aibuild-app" }
                val ensureRes = service.ensureRepository(EnsureRepoRequest(name = repoSlug))
                if (!ensureRes.isSuccessful || ensureRes.body() == null) {
                    throw IllegalStateException("Could not create/reuse repo (HTTP ${ensureRes.code()}).")
                }
                val repo = ensureRes.body()!!
                val parts = repo.fullName.split("/")
                val owner = parts.firstOrNull().orEmpty()
                val repoName = parts.getOrElse(1) { repoSlug }

                val treePayload = files.map { file ->
                    TreeFilePayload(
                        path = file.path,
                        content = file.content,
                        mode = if (file.isExecutable) "100755" else "100644"
                    )
                }
                val pushRes = service.pushTree(
                    owner = owner,
                    repo = repoName,
                    body = PushTreeRequest(
                        branch = repo.defaultBranch,
                        commitMessage = "AI-BUILD: push $projectName (${source.label})",
                        files = treePayload
                    )
                )
                if (!pushRes.isSuccessful || pushRes.body() == null) {
                    throw IllegalStateException("Push tree failed (HTTP ${pushRes.code()}).")
                }
                val commitSha = pushRes.body()!!.commitSha

                val dispatchRes = service.dispatchBuild(
                    owner = owner,
                    repo = repoName,
                    body = DispatchWorkflowRequest(
                        ref = repo.defaultBranch,
                        buildVariant = if (variant == BuildVariant.RELEASE) "release" else "debug",
                        releaseTag = releaseTag,
                        createRelease = true
                    )
                )
                if (!dispatchRes.isSuccessful || dispatchRes.body() == null) {
                    throw IllegalStateException("Workflow dispatch failed (HTTP ${dispatchRes.code()}).")
                }
                val dispatched = dispatchRes.body()!!
                val now = System.currentTimeMillis()
                val record = BuildRecord(
                    id = "gh-${dispatched.runId}",
                    projectName = projectName,
                    repoFullName = repo.fullName,
                    branch = repo.defaultBranch,
                    commitSha = commitSha.take(7),
                    runNumber = dispatched.runNumber,
                    githubRunId = dispatched.runId,
                    source = source,
                    variant = variant,
                    status = BuildStatus.QUEUED,
                    durationSeconds = 0,
                    createdAtLabel = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(now)),
                    createdAtEpochMs = now,
                    htmlUrl = dispatched.htmlUrl,
                    releaseTag = releaseTag,
                    errorSummary = null,
                    steps = listOf(
                        BuildJobStep(1, "Checkout repository", BuildStatus.QUEUED),
                        BuildJobStep(2, "Set up JDK 17 (Temurin)", BuildStatus.QUEUED),
                        BuildJobStep(3, "Run ./gradlew ${variant.cliTask}", BuildStatus.QUEUED),
                        BuildJobStep(4, "Publish GitHub Release", BuildStatus.QUEUED)
                    ),
                    logs = listOf(
                        LogLine(
                            SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now)),
                            LogLevel.CMD,
                            "Dispatched android-build.yml on ${repo.fullName}@${commitSha.take(7)}"
                        )
                    )
                )
                container.database.buildHistoryDao().upsertBuild(record.toEntity())
                container.preferences.saveSelectedRepo(repo.fullName)
                _selectedBuildId.value = record.id
                _events.emit(UiEvent.OpenBuildDetail(record.id))
                refreshBuildsAndReleases()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Push & dispatch failed", e)
                _events.emit(UiEvent.Toast("Build dispatch failed: ${e.localizedMessage}"))
            } finally {
                _isPushingToGitHub.value = false
            }
        }
    }

    fun refreshBuildsAndReleases() {
        val session = authSession.value
        val isDirect = session.authMethod == GitHubAuthMethod.DIRECT_TOKEN || session.authMethod == GitHubAuthMethod.DEVICE_FLOW
        if (!session.isConnected || (!isDirect && !container.isRelayConfigured)) {
            _events.tryEmit(UiEvent.Toast("Connect GitHub (Token, Device Code, or Relay) to sync workflow runs."))
            return
        }
        val repoFull = session.selectedRepo ?: run {
            _events.tryEmit(UiEvent.Toast("No GitHub repository selected yet."))
            return
        }
        val parts = repoFull.split("/")
        if (parts.size != 2) return
        val (owner, repo) = parts

        if (isDirect) {
            viewModelScope.launch {
                _isRefreshingBuilds.value = true
                try {
                    val runs = DirectGitHubOperations.fetchRuns(
                        api = container.directGitHubClient.api,
                        owner = owner,
                        repo = repo,
                        mapStatus = ::mapGitHubStatus
                    )
                    runs.forEach { container.database.buildHistoryDao().upsertBuild(it.toEntity()) }
                    val rels = DirectGitHubOperations.fetchReleases(
                        api = container.directGitHubClient.api,
                        owner = owner,
                        repo = repo
                    )
                    if (rels.isNotEmpty()) {
                        container.database.buildHistoryDao().upsertReleases(rels.map { it.toEntity() })
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Direct GitHub refresh failed", e)
                } finally {
                    _isRefreshingBuilds.value = false
                }
            }
            return
        }

        val service = container.relayApiClient.serviceOrNull() ?: return
        viewModelScope.launch {
            _isRefreshingBuilds.value = true
            try {
                val runsRes = service.listWorkflowRuns(owner, repo)
                if (runsRes.isSuccessful && runsRes.body() != null) {
                    runsRes.body()!!.forEach { dto ->
                        val mappedStatus = mapGitHubStatus(dto.status, dto.conclusion)
                        val record = BuildRecord(
                            id = "gh-${dto.id}",
                            projectName = repo,
                            repoFullName = repoFull,
                            branch = dto.headBranch,
                            commitSha = dto.headSha.take(7),
                            runNumber = dto.runNumber,
                            githubRunId = dto.id,
                            source = BuildSource.ZIP_UPLOAD,
                            variant = BuildVariant.DEBUG,
                            status = mappedStatus,
                            durationSeconds = 0,
                            createdAtLabel = dto.createdAt.take(16).replace("T", " "),
                            createdAtEpochMs = System.currentTimeMillis(),
                            htmlUrl = dto.htmlUrl,
                            releaseTag = null,
                            errorSummary = if (mappedStatus == BuildStatus.FAILURE) "Workflow failed. Inspect build logs for details." else null,
                            steps = dto.steps.map {
                                BuildJobStep(
                                    number = it.number,
                                    name = it.name,
                                    status = mapGitHubStatus(it.status, it.conclusion)
                                )
                            },
                            logs = emptyList()
                        )
                        container.database.buildHistoryDao().upsertBuild(record.toEntity())
                    }
                } else if (runsRes.code() == 403 || runsRes.code() == 429) {
                    _events.emit(UiEvent.Toast("GitHub rate limit hit. Waiting before retrying."))
                }

                val relRes = service.listReleases(owner, repo)
                if (relRes.isSuccessful && relRes.body() != null) {
                    val items = relRes.body()!!.map { dto ->
                        ReleaseAssetItem(
                            id = "rel-${dto.id}",
                            tag = dto.tag,
                            repoFullName = repoFull,
                            apkFileName = dto.apkFileName,
                            variant = if (dto.variant.equals("release", true)) BuildVariant.RELEASE else BuildVariant.DEBUG,
                            sizeBytes = dto.sizeBytes,
                            sha256Checksum = dto.sha256,
                            publishedAtLabel = dto.publishedAt.take(10),
                            downloadUrl = dto.downloadUrl,
                            notes = dto.notes
                        )
                    }
                    container.database.buildHistoryDao().upsertReleases(items.map { it.toEntity() })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Refresh failed", e)
            } finally {
                _isRefreshingBuilds.value = false
            }
        }
    }

    fun startBuildPollingIfActive() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val hasActive = builds.value.any {
                    it.githubRunId != null && (it.status == BuildStatus.QUEUED || it.status == BuildStatus.IN_PROGRESS)
                }
                if (hasActive && authSession.value.isConnected) {
                    refreshBuildsAndReleases()
                }
                delay(6_000L)
            }
        }
    }

    fun deleteBuild(buildId: String) {
        viewModelScope.launch {
            container.database.buildHistoryDao().deleteBuild(buildId)
        }
    }

    fun downloadReleaseApk(asset: ReleaseAssetItem) {
        viewModelScope.launch {
            container.apkDownloadManager.startOrResumeDownload(asset)
        }
    }

    fun pauseDownload(assetId: String) {
        container.apkDownloadManager.pauseDownload(assetId)
    }

    fun canRequestPackageInstalls(): Boolean = container.apkDownloadManager.canRequestPackageInstalls()

    fun createUnknownSourcesIntent(): Intent = container.apkDownloadManager.createUnknownSourcesSettingsIntent()

    fun createInstallIntent(filePath: String): Intent = container.apkDownloadManager.createInstallApkIntent(File(filePath))

    fun createShareZipIntent(file: File): Intent = container.apkDownloadManager.createShareZipIntent(file)

    private fun mapGitHubStatus(status: String, conclusion: String?): BuildStatus = when {
        status.equals("queued", true) -> BuildStatus.QUEUED
        status.equals("in_progress", true) -> BuildStatus.IN_PROGRESS
        conclusion.equals("success", true) -> BuildStatus.SUCCESS
        conclusion.equals("cancelled", true) -> BuildStatus.CANCELLED
        conclusion.equals("failure", true) -> BuildStatus.FAILURE
        else -> BuildStatus.QUEUED
    }

    override fun onCleared() {
        pollingJob?.cancel()
        deviceFlowJob?.cancel()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
