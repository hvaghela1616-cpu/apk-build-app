package com.example.data.zip

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.templates.AndroidProjectTemplates
import com.example.domain.model.GuardrailCheck
import com.example.domain.model.GuardrailSeverity
import com.example.domain.model.VirtualProjectFile
import com.example.domain.model.ZipValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipGuardrailValidator {

    const val MAX_ARCHIVE_BYTES = 150L * 1024L * 1024L // 150 MB
    const val MAX_UNCOMPRESSED_BYTES = 400L * 1024L * 1024L // 400 MB
    const val MAX_ENTRIES = 6000
    const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024 // 512 KB

    private val TEXT_EXTENSIONS = setOf(
        "kt", "kts", "java", "xml", "gradle", "properties", "pro",
        "json", "yml", "yaml", "md", "txt", "toml", "bat", "sh", "gitignore"
    )

    suspend fun validateZipUri(
        context: Context,
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): ZipValidationResult = withContext(Dispatchers.IO) {
        val (displayName, reportedSize) = queryDisplayNameAndSize(context, uri)
        onProgress(0.05f, "Inspecting archive metadata…")

        if (reportedSize > MAX_ARCHIVE_BYTES) {
            return@withContext ZipValidationResult(
                archiveName = displayName,
                archiveSizeBytes = reportedSize,
                uncompressedBytes = 0L,
                normalizedRootPrefix = null,
                appName = "Unknown",
                packageId = "com.example.app",
                checks = listOf(
                    GuardrailCheck(
                        id = "size_limit",
                        title = "Archive size exceeds 150 MB limit",
                        detail = "Detected ${formatBytes(reportedSize)}. Remove build/ or .gradle/ caches before uploading.",
                        severity = GuardrailSeverity.BLOCKED
                    )
                ),
                files = emptyList(),
                isBlocked = true,
                blockingReason = "Archive exceeds maximum upload limit of 150 MB."
            )
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return@withContext ZipValidationResult(
                archiveName = displayName,
                archiveSizeBytes = reportedSize,
                uncompressedBytes = 0L,
                normalizedRootPrefix = null,
                appName = "Unknown",
                packageId = "com.example.app",
                checks = listOf(
                    GuardrailCheck(
                        id = "read_error",
                        title = "Cannot open selected ZIP",
                        detail = "Storage provider returned no readable stream for $displayName.",
                        severity = GuardrailSeverity.BLOCKED
                    )
                ),
                files = emptyList(),
                isBlocked = true,
                blockingReason = "Unable to open selected ZIP archive."
            )

        inputStream.use { stream ->
            validateZipStream(stream, displayName, reportedSize, onProgress)
        }
    }

    fun validateZipStream(
        inputStream: InputStream,
        archiveName: String,
        reportedSize: Long,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ZipValidationResult {
        val rawEntries = LinkedHashMap<String, RawEntry>()
        val checks = mutableListOf<GuardrailCheck>()
        var totalUncompressed = 0L
        var entryCount = 0
        var hasBinaryWrapperJar = false

        try {
            ZipInputStream(inputStream).use { zis ->
                val buffer = ByteArray(8192)
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        checks.add(
                            GuardrailCheck(
                                id = "entry_count",
                                title = "Too many archive entries",
                                detail = "Archive exceeds $MAX_ENTRIES entries (possible zip bomb or build cache).",
                                severity = GuardrailSeverity.BLOCKED
                            )
                        )
                        return blockedResult(archiveName, reportedSize, totalUncompressed, checks, "Too many entries in archive.")
                    }

                    val rawName = entry.name
                    if (!isSafeRelativePath(rawName)) {
                        checks.add(
                            GuardrailCheck(
                                id = "zip_slip",
                                title = "Zip-slip path traversal blocked",
                                detail = "Unsafe archive entry rejected: \"$rawName\". Remove relative parent (../) or absolute paths.",
                                severity = GuardrailSeverity.BLOCKED,
                                affectedPath = rawName
                            )
                        )
                        return blockedResult(archiveName, reportedSize, totalUncompressed, checks, "Unsafe path traversal entry detected: $rawName")
                    }

                    if (!entry.isDirectory) {
                        val normalizedEntry = rawName.replace('\\', '/').trimStart('/')
                        if (normalizedEntry.endsWith("gradle/wrapper/gradle-wrapper.jar")) {
                            hasBinaryWrapperJar = true
                        }

                        val shouldSkipCache = normalizedEntry.contains("/build/") ||
                            normalizedEntry.startsWith("build/") ||
                            normalizedEntry.contains("/.gradle/") ||
                            normalizedEntry.startsWith(".gradle/")

                        val ext = normalizedEntry.substringAfterLast('.', "").lowercase()
                        val isText = ext in TEXT_EXTENSIONS ||
                            normalizedEntry.endsWith("/gradlew") ||
                            normalizedEntry == "gradlew"

                        val capture = ByteArrayOutputStream()
                        var entryBytes = 0L
                        var read: Int
                        while (zis.read(buffer).also { read = it } != -1) {
                            entryBytes += read
                            totalUncompressed += read
                            if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                                checks.add(
                                    GuardrailCheck(
                                        id = "uncompressed_limit",
                                        title = "Uncompressed size exceeds 400 MB",
                                        detail = "Potential zip bomb or bloated binary assets detected.",
                                        severity = GuardrailSeverity.BLOCKED
                                    )
                                )
                                return blockedResult(archiveName, reportedSize, totalUncompressed, checks, "Archive expands past 400 MB safety limit.")
                            }
                            if (!shouldSkipCache && isText && capture.size() < MAX_TEXT_PREVIEW_BYTES) {
                                val remaining = MAX_TEXT_PREVIEW_BYTES - capture.size()
                                capture.write(buffer, 0, read.coerceAtMost(remaining))
                            }
                        }

                        if (!shouldSkipCache) {
                            rawEntries[normalizedEntry] = RawEntry(
                                path = normalizedEntry,
                                content = if (isText) capture.toString(Charsets.UTF_8.name()) else "[binary asset • ${formatBytes(entryBytes)}]",
                                byteSize = entryBytes.toInt()
                            )
                        }

                        if (entryCount % 12 == 0) {
                            val pct = (0.15f + (entryCount.toFloat() / 200f).coerceAtMost(0.55f))
                            onProgress(pct, "Scanning $normalizedEntry…")
                        }
                    }

                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            checks.add(
                GuardrailCheck(
                    id = "corrupt_zip",
                    title = "Corrupted or unreadable ZIP",
                    detail = e.localizedMessage ?: "Failed while inflating archive entries.",
                    severity = GuardrailSeverity.BLOCKED
                )
            )
            return blockedResult(archiveName, reportedSize, totalUncompressed, checks, "Archive could not be extracted cleanly.")
        }

        if (rawEntries.isEmpty()) {
            checks.add(
                GuardrailCheck(
                    id = "empty_zip",
                    title = "Archive has no usable source files",
                    detail = "Upload a ZIP containing an Android project directory.",
                    severity = GuardrailSeverity.BLOCKED
                )
            )
            return blockedResult(archiveName, reportedSize, totalUncompressed, checks, "ZIP archive is empty.")
        }

        onProgress(0.75f, "Normalizing root folder & verifying Gradle guardrails…")

        // Security check passed
        checks.add(
            GuardrailCheck(
                id = "zip_slip_ok",
                title = "Zip-slip & path safety passed",
                detail = "Scanned $entryCount entries (${formatBytes(totalUncompressed)} uncompressed). No traversal paths found.",
                severity = GuardrailSeverity.PASS
            )
        )

        // Normalize redundant single root wrapper folder (e.g., MyApp-main/app/...)
        val rootPrefix = detectSingleRootPrefix(rawEntries.keys)
        val normalizedMap = LinkedHashMap<String, VirtualProjectFile>()
        rawEntries.forEach { (origPath, raw) ->
            val cleanPath = if (rootPrefix != null && origPath.startsWith(rootPrefix)) {
                origPath.removePrefix(rootPrefix)
            } else {
                origPath
            }
            if (cleanPath.isNotBlank()) {
                normalizedMap[cleanPath] = VirtualProjectFile(
                    path = cleanPath,
                    content = raw.content,
                    isExecutable = cleanPath == "gradlew",
                    isAutoScaffolded = false,
                    byteSize = raw.byteSize
                )
            }
        }

        if (rootPrefix != null) {
            checks.add(
                GuardrailCheck(
                    id = "root_norm",
                    title = "Normalized nested root folder",
                    detail = "Stripped wrapper directory \"$rootPrefix\" so Gradle files sit at repo root.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = rootPrefix
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "root_norm",
                    title = "Flat project root verified",
                    detail = "Project files are already located at archive root.",
                    severity = GuardrailSeverity.PASS
                )
            )
        }

        // Extract appName and package/namespace clues
        val derivedAppName = deriveAppName(normalizedMap, archiveName)
        val manifestText = normalizedMap["app/src/main/AndroidManifest.xml"]?.content
        val appGradleText = normalizedMap["app/build.gradle.kts"]?.content
            ?: normalizedMap["app/build.gradle"]?.content
        val derivedPackage = extractNamespaceOrPackage(appGradleText, manifestText)
            ?: "com.aibuild534.${derivedAppName.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "app" }}"

        // Auto-scaffold mandatory Gradle files
        val hasSettings = normalizedMap.containsKey("settings.gradle.kts") || normalizedMap.containsKey("settings.gradle")
        if (!hasSettings) {
            normalizedMap["settings.gradle.kts"] = VirtualProjectFile(
                path = "settings.gradle.kts",
                content = AndroidProjectTemplates.rootSettingsGradle(derivedAppName),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "settings_gradle",
                    title = "Auto-scaffolded settings.gradle.kts",
                    detail = "Added pluginManagement, dependencyResolutionManagement, and include(\":app\").",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "settings.gradle.kts"
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "settings_gradle",
                    title = "settings.gradle(.kts) present",
                    detail = "Project modules configuration verified.",
                    severity = GuardrailSeverity.PASS
                )
            )
        }

        val hasRootBuild = normalizedMap.containsKey("build.gradle.kts") || normalizedMap.containsKey("build.gradle")
        if (!hasRootBuild) {
            normalizedMap["build.gradle.kts"] = VirtualProjectFile(
                path = "build.gradle.kts",
                content = AndroidProjectTemplates.rootBuildGradle(),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "root_build",
                    title = "Auto-scaffolded root build.gradle.kts",
                    detail = "Added AGP & Kotlin Compose plugin declarations (apply false).",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "build.gradle.kts"
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "root_build",
                    title = "Root build.gradle(.kts) present",
                    detail = "Top-level Gradle plugins configuration detected.",
                    severity = GuardrailSeverity.PASS
                )
            )
        }

        if (appGradleText == null) {
            normalizedMap["app/build.gradle.kts"] = VirtualProjectFile(
                path = "app/build.gradle.kts",
                content = AndroidProjectTemplates.appBuildGradle(derivedPackage),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "app_build",
                    title = "Auto-scaffolded app/build.gradle.kts",
                    detail = "Generated Compose + Material 3 module script with namespace \"$derivedPackage\".",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "app/build.gradle.kts"
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "app_build",
                    title = "app/build.gradle(.kts) present",
                    detail = "App module build script detected.",
                    severity = GuardrailSeverity.PASS
                )
            )
        }

        // Check gradle.properties for AndroidX and heap flags
        val existingProps = normalizedMap["gradle.properties"]?.content
        if (existingProps == null) {
            normalizedMap["gradle.properties"] = VirtualProjectFile(
                path = "gradle.properties",
                content = AndroidProjectTemplates.gradleProperties(),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "gradle_props",
                    title = "Auto-scaffolded gradle.properties",
                    detail = "Added android.useAndroidX=true and org.gradle.jvmargs=-Xmx4g.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "gradle.properties"
                )
            )
        } else {
            val missingAndroidX = !existingProps.contains("android.useAndroidX=true")
            val missingHeap = !existingProps.contains("org.gradle.jvmargs")
            if (missingAndroidX || missingHeap) {
                val patched = buildString {
                    append(existingProps.trimEnd())
                    if (missingAndroidX) append("\nandroid.useAndroidX=true")
                    if (missingHeap) append("\norg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8")
                    append("\n")
                }
                normalizedMap["gradle.properties"] = VirtualProjectFile(
                    path = "gradle.properties",
                    content = patched,
                    isAutoScaffolded = true
                )
                checks.add(
                    GuardrailCheck(
                        id = "gradle_props",
                        title = "Patched gradle.properties",
                        detail = "Injected missing AndroidX / 4 GB JVM heap flags for GitHub runners.",
                        severity = GuardrailSeverity.AUTO_FIXED,
                        affectedPath = "gradle.properties"
                    )
                )
            } else {
                checks.add(
                    GuardrailCheck(
                        id = "gradle_props",
                        title = "gradle.properties verified",
                        detail = "AndroidX and JVM memory flags are configured.",
                        severity = GuardrailSeverity.PASS
                    )
                )
            }
        }

        // Check gradlew + gradlew.bat
        val hasGradlew = normalizedMap.containsKey("gradlew")
        val hasGradlewBat = normalizedMap.containsKey("gradlew.bat")
        if (!hasGradlew) {
            normalizedMap["gradlew"] = VirtualProjectFile(
                path = "gradlew",
                content = AndroidProjectTemplates.gradlewScript(),
                isExecutable = true,
                isAutoScaffolded = true
            )
        } else {
            normalizedMap["gradlew"] = normalizedMap["gradlew"]!!.copy(isExecutable = true)
        }
        if (!hasGradlewBat) {
            normalizedMap["gradlew.bat"] = VirtualProjectFile(
                path = "gradlew.bat",
                content = AndroidProjectTemplates.gradlewBatScript(),
                isAutoScaffolded = true
            )
        }
        if (!hasGradlew || !hasGradlewBat) {
            checks.add(
                GuardrailCheck(
                    id = "gradlew",
                    title = "Auto-scaffolded Gradle wrapper scripts",
                    detail = "Added missing gradlew/gradlew.bat with POSIX executable mode (100755).",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "gradlew"
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "gradlew",
                    title = "gradlew executable (+x) preserved",
                    detail = "POSIX mode 100755 flag will be preserved in Git tree push.",
                    severity = GuardrailSeverity.PASS,
                    affectedPath = "gradlew"
                )
            )
        }

        // Check gradle-wrapper.properties & gradle-wrapper.jar
        if (!normalizedMap.containsKey("gradle/wrapper/gradle-wrapper.properties")) {
            normalizedMap["gradle/wrapper/gradle-wrapper.properties"] = VirtualProjectFile(
                path = "gradle/wrapper/gradle-wrapper.properties",
                content = AndroidProjectTemplates.gradleWrapperProperties(),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "wrapper_props",
                    title = "Auto-scaffolded gradle-wrapper.properties",
                    detail = "Pinned Gradle 8.11.1 distribution URL for JDK 17/21 runners.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "gradle/wrapper/gradle-wrapper.properties"
                )
            )
        }
        if (!hasBinaryWrapperJar) {
            checks.add(
                GuardrailCheck(
                    id = "wrapper_jar",
                    title = "gradle-wrapper.jar missing in ZIP",
                    detail = "Workflow will bootstrap Gradle via gradle/actions/setup-gradle@v4 or request wrapper regeneration.",
                    severity = GuardrailSeverity.WARNING,
                    affectedPath = "gradle/wrapper/gradle-wrapper.jar"
                )
            )
        } else {
            checks.add(
                GuardrailCheck(
                    id = "wrapper_jar",
                    title = "gradle-wrapper.jar verified",
                    detail = "Binary wrapper archive present for deterministic CI builds.",
                    severity = GuardrailSeverity.PASS,
                    affectedPath = "gradle/wrapper/gradle-wrapper.jar"
                )
            )
        }

        // Check AndroidManifest.xml & namespace alignment
        if (manifestText == null) {
            normalizedMap["app/src/main/AndroidManifest.xml"] = VirtualProjectFile(
                path = "app/src/main/AndroidManifest.xml",
                content = AndroidProjectTemplates.androidManifest(derivedAppName),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "manifest",
                    title = "Auto-scaffolded AndroidManifest.xml",
                    detail = "Created valid manifest with exported launcher MainActivity.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "app/src/main/AndroidManifest.xml"
                )
            )
        } else {
            val manifestPkg = Regex("""package\s*=\s*"([^"]+)"""").find(manifestText)?.groupValues?.get(1)
            val gradleNs = appGradleText?.let {
                Regex("""namespace\s*=\s*["']([^"']+)["']""").find(it)?.groupValues?.get(1)
            }
            if (manifestPkg != null && gradleNs != null && manifestPkg != gradleNs) {
                checks.add(
                    GuardrailCheck(
                        id = "manifest",
                        title = "Manifest package vs namespace mismatch",
                        detail = "Manifest declares \"$manifestPkg\" while Gradle namespace is \"$gradleNs\". Modern AGP expects namespace in build.gradle.kts.",
                        severity = GuardrailSeverity.WARNING,
                        affectedPath = "app/src/main/AndroidManifest.xml"
                    )
                )
            } else {
                checks.add(
                    GuardrailCheck(
                        id = "manifest",
                        title = "AndroidManifest.xml aligned",
                        detail = "Namespace \"$derivedPackage\" matches launcher declaration.",
                        severity = GuardrailSeverity.PASS,
                        affectedPath = "app/src/main/AndroidManifest.xml"
                    )
                )
            }
        }

        // Check proguard-rules.pro
        if (!normalizedMap.containsKey("app/proguard-rules.pro")) {
            normalizedMap["app/proguard-rules.pro"] = VirtualProjectFile(
                path = "app/proguard-rules.pro",
                content = AndroidProjectTemplates.proguardRules(),
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "proguard",
                    title = "Auto-scaffolded app/proguard-rules.pro",
                    detail = "Added baseline R8 keep rules for signed release APK compilation.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = "app/proguard-rules.pro"
                )
            )
        }

        // Ensure GitHub Actions workflow exists
        if (!normalizedMap.containsKey(".github/workflows/android-build.yml")) {
            normalizedMap[".github/workflows/android-build.yml"] = VirtualProjectFile(
                path = ".github/workflows/android-build.yml",
                content = AndroidProjectTemplates.GITHUB_ACTIONS_WORKFLOW_YAML,
                isAutoScaffolded = true
            )
            checks.add(
                GuardrailCheck(
                    id = "workflow",
                    title = "Injected .github/workflows/android-build.yml",
                    detail = "Added Temurin JDK 17 + Gradle cache + Artifact & GitHub Release workflow.",
                    severity = GuardrailSeverity.AUTO_FIXED,
                    affectedPath = ".github/workflows/android-build.yml"
                )
            )
        }

        onProgress(1f, "Validation complete.")
        return ZipValidationResult(
            archiveName = archiveName,
            archiveSizeBytes = reportedSize,
            uncompressedBytes = totalUncompressed,
            normalizedRootPrefix = rootPrefix,
            appName = derivedAppName,
            packageId = derivedPackage,
            checks = checks,
            files = normalizedMap.values.sortedBy { it.path },
            isBlocked = false
        )
    }

    suspend fun exportProjectToZipFile(
        context: Context,
        zipName: String,
        files: List<VirtualProjectFile>
    ): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = zipName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .let { if (it.endsWith(".zip")) it else "$it.zip" }
        val outFile = File(exportDir, safeName)
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            files.forEach { file ->
                if (!isSafeRelativePath(file.path)) return@forEach
                val entry = ZipEntry(file.path)
                zos.putNextEntry(entry)
                zos.write(file.content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        outFile
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isSafeRelativePath(rawPath: String): Boolean {
        if (rawPath.isBlank()) return false
        if (rawPath.contains('\u0000')) return false
        val normalized = rawPath.replace('\\', '/')
        if (normalized.startsWith("/")) return false
        if (Regex("^[a-zA-Z]:").containsMatchIn(normalized)) return false
        val segments = normalized.split('/')
        return segments.none { it == ".." }
    }

    private fun detectSingleRootPrefix(paths: Collection<String>): String? {
        if (paths.isEmpty()) return null
        val firstSegments = paths.mapNotNull { path ->
            val idx = path.indexOf('/')
            if (idx > 0) path.substring(0, idx + 1) else return null
        }.toSet()
        return if (firstSegments.size == 1) firstSegments.first() else null
    }

    private fun deriveAppName(files: Map<String, VirtualProjectFile>, archiveName: String): String {
        val settings = files["settings.gradle.kts"]?.content ?: files["settings.gradle"]?.content
        val rootMatch = settings?.let {
            Regex("""rootProject\.name\s*=\s*["']([^"']+)["']""").find(it)?.groupValues?.get(1)
        }
        if (!rootMatch.isNullOrBlank()) return rootMatch
        val strings = files["app/src/main/res/values/strings.xml"]?.content
        val appMatch = strings?.let {
            Regex("""<string name="app_name">([^<]+)</string>""").find(it)?.groupValues?.get(1)
        }
        if (!appMatch.isNullOrBlank()) return appMatch
        return archiveName.removeSuffix(".zip").replace(Regex("[_-]+"), " ").trim().ifBlank { "MyApp" }
    }

    private fun extractNamespaceOrPackage(appGradle: String?, manifest: String?): String? {
        appGradle?.let {
            Regex("""namespace\s*=\s*["']([^"']+)["']""").find(it)?.groupValues?.get(1)?.let { return it }
            Regex("""applicationId\s*=\s*["']([^"']+)["']""").find(it)?.groupValues?.get(1)?.let { return it }
        }
        manifest?.let {
            Regex("""package\s*=\s*"([^"]+)"""").find(it)?.groupValues?.get(1)?.let { return it }
        }
        return null
    }

    private fun blockedResult(
        name: String,
        reportedSize: Long,
        uncompressed: Long,
        checks: List<GuardrailCheck>,
        reason: String
    ) = ZipValidationResult(
        archiveName = name,
        archiveSizeBytes = reportedSize,
        uncompressedBytes = uncompressed,
        normalizedRootPrefix = null,
        appName = "Blocked",
        packageId = "",
        checks = checks,
        files = emptyList(),
        isBlocked = true,
        blockingReason = reason
    )

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = "project.zip"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        return name to size
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        if (mb < 1024) return "%.1f MB".format(mb)
        val gb = mb / 1024.0
        return "%.2f GB".format(gb)
    }

    private data class RawEntry(
        val path: String,
        val content: String,
        val byteSize: Int
    )
}
