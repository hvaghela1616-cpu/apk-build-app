package com.example.domain.model

enum class BuildVariant(val cliTask: String, val label: String) {
    DEBUG("assembleDebug", "Debug APK"),
    RELEASE("assembleRelease", "Signed Release")
}

enum class BuildStatus(val label: String) {
    QUEUED("Queued"),
    VALIDATING("Validating"),
    IN_PROGRESS("Building"),
    SUCCESS("Succeeded"),
    FAILURE("Failed"),
    CANCELLED("Cancelled")
}

enum class BuildSource(val label: String) {
    AI_PROMPT("AI Prompt"),
    ZIP_UPLOAD("ZIP Upload"),
    TEMPLATE("Template")
}

enum class GuardrailSeverity {
    PASS,
    AUTO_FIXED,
    WARNING,
    BLOCKED
}

data class VirtualProjectFile(
    val path: String,
    val content: String,
    val isExecutable: Boolean = false,
    val isAutoScaffolded: Boolean = false,
    val isAiGenerated: Boolean = false,
    val byteSize: Int = content.toByteArray(Charsets.UTF_8).size
)

data class GuardrailCheck(
    val id: String,
    val title: String,
    val detail: String,
    val severity: GuardrailSeverity,
    val affectedPath: String? = null
)

data class ZipValidationResult(
    val archiveName: String,
    val archiveSizeBytes: Long,
    val uncompressedBytes: Long,
    val normalizedRootPrefix: String?,
    val appName: String,
    val packageId: String,
    val checks: List<GuardrailCheck>,
    val files: List<VirtualProjectFile>,
    val isBlocked: Boolean,
    val blockingReason: String? = null
) {
    val autoFixedCount: Int get() = checks.count { it.severity == GuardrailSeverity.AUTO_FIXED }
    val warningCount: Int get() = checks.count { it.severity == GuardrailSeverity.WARNING }
    val passCount: Int get() = checks.count { it.severity == GuardrailSeverity.PASS }
}

data class GeneratedProject(
    val appName: String,
    val packageId: String,
    val minSdk: Int,
    val targetSdk: Int,
    val buildVariant: BuildVariant,
    val summary: String,
    val promptUsed: String,
    val files: List<VirtualProjectFile>
)

data class PromptPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val suggestedAppName: String,
    val suggestedPackage: String,
    val prompt: String
)

enum class GitHubAuthMethod(val badge: String, val label: String) {
    RELAY_OAUTH("OAUTH RELAY", "OAuth PKCE Relay"),
    DEVICE_FLOW("DEVICE FLOW", "GitHub Device Flow"),
    DIRECT_TOKEN("DIRECT TOKEN", "Personal Access Token")
}

sealed interface DeviceFlowUiState {
    data object Idle : DeviceFlowUiState
    data object RequestingCode : DeviceFlowUiState
    data class AwaitingUser(
        val userCode: String,
        val verificationUri: String,
        val secondsRemaining: Int
    ) : DeviceFlowUiState
    data class Error(val message: String) : DeviceFlowUiState
}

data class GitHubAuthSession(
    val isConnected: Boolean = false,
    val relayConfigured: Boolean = false,
    val authMethod: GitHubAuthMethod? = null,
    val username: String? = null,
    val avatarUrl: String? = null,
    val selectedRepo: String? = null,
    val installationId: String? = null,
    val sessionToken: String? = null,
    val rateLimitRemaining: Int? = null,
    val rateLimitResetEpochSec: Long? = null
)

data class GitHubRepoOption(
    val fullName: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val htmlUrl: String
)

data class BuildJobStep(
    val number: Int,
    val name: String,
    val status: BuildStatus,
    val durationLabel: String = ""
)

data class LogLine(
    val timestamp: String,
    val level: LogLevel,
    val text: String
)

enum class LogLevel {
    INFO,
    CMD,
    SUCCESS,
    WARN,
    ERROR
}

data class BuildRecord(
    val id: String,
    val projectName: String,
    val repoFullName: String,
    val branch: String,
    val commitSha: String,
    val runNumber: Int,
    val githubRunId: Long?,
    val source: BuildSource,
    val variant: BuildVariant,
    val status: BuildStatus,
    val durationSeconds: Int,
    val createdAtLabel: String,
    val createdAtEpochMs: Long,
    val htmlUrl: String?,
    val releaseTag: String?,
    val errorSummary: String?,
    val steps: List<BuildJobStep>,
    val logs: List<LogLine>
)

data class ReleaseAssetItem(
    val id: String,
    val tag: String,
    val repoFullName: String,
    val apkFileName: String,
    val variant: BuildVariant,
    val sizeBytes: Long,
    val sha256Checksum: String,
    val publishedAtLabel: String,
    val downloadUrl: String,
    val isVerifiedChecksum: Boolean = true,
    val notes: String = ""
)

data class DownloadProgressState(
    val assetId: String,
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val localFilePath: String? = null,
    val sha256Verified: Boolean? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED
}
