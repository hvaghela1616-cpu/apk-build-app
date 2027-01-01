package com.example.data.ai

import android.util.Log
import com.example.data.templates.AndroidProjectTemplates
import com.example.domain.model.BuildVariant
import com.example.domain.model.GeneratedProject
import com.example.domain.model.VirtualProjectFile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PromptProjectGen"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class PromptProjectGenerator {

    private val projectSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "One-sentence summary of the generated Android Compose app."),
            "files" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "path" to Schema.string(description = "Relative file path under app/src/main/java/<pkg>/ or app/src/main/res/"),
                        "content" to Schema.string(description = "Complete valid Kotlin or XML source file content.")
                    )
                ),
                description = "Kotlin Jetpack Compose source files (MainActivity.kt, UiState/Screen/Theme helpers) that compile cleanly under JDK 17."
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = projectSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemPrompt = content {
        text(
            """
            You are an expert Android Kotlin & Jetpack Compose engineer generating minimal, clean, compilable Android source files.
            Rules:
            1. Always emit complete Kotlin files using Jetpack Compose Material 3 (`androidx.compose.material3.*`) and `ComponentActivity` + `enableEdgeToEdge()`.
            2. Do NOT use external libraries beyond standard `androidx.core`, `androidx.activity`, `androidx.compose.*`, and `material-icons-extended`.
            3. Always include `MainActivity.kt` inside the requested package path.
            4. Never include markdown fences, comments saying TODO, or hardcoded secrets.
            5. Keep code concise, idiomatic, bug-free, and ready to compile with `./gradlew assembleDebug` under JDK 17.
            """.trimIndent()
        )
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun generateProject(
        userPrompt: String,
        appName: String,
        packageId: String,
        minSdk: Int,
        targetSdk: Int,
        buildVariant: BuildVariant,
        onStreamProgress: (String) -> Unit
    ): GeneratedProject {
        val safePackage = packageId.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9.]"), "")
            .ifBlank { "com.aibuild534.generated" }
        val pkgPath = safePackage.replace('.', '/')

        val instruction = """
            Generate the Android Jetpack Compose source files for:
            - App Name: $appName
            - Package ID / Namespace: $safePackage
            - MainActivity path: app/src/main/java/$pkgPath/MainActivity.kt
            - minSdk: $minSdk, targetSdk: $targetSdk
            - User requirements: $userPrompt
            Return compact valid JSON matching the schema with 1 to 2 clean, focused files (MainActivity.kt must be complete and under ~140 lines so the response never truncates).
        """.trimIndent()

        val rawJson = runWithFallback { model ->
            onStreamProgress("Synthesizing Kotlin & Compose files…")
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val charCount = buffer.length
                    onStreamProgress("Streaming source tree ($charCount chars)…")
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI generator returned an empty response. Please try again.")
        }

        val json = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            Log.e(TAG, "Malformed JSON from AI model (len=${rawJson.length})", e)
            throw IllegalStateException("AI output was cut off before completing valid JSON. Try a shorter prompt or tap Template.")
        }
        val summary = json.optString("summary", "Generated Jetpack Compose project for $appName.")
        val aiFilesArray = json.optJSONArray("files")
            ?: throw IllegalStateException("AI generator response did not include a files array.")

        val aiFiles = mutableListOf<VirtualProjectFile>()
        for (i in 0 until aiFilesArray.length()) {
            val obj = aiFilesArray.getJSONObject(i)
            val path = obj.optString("path").trim().removePrefix("/")
            val content = obj.optString("content")
            if (path.isNotBlank() && content.isNotBlank() && !path.contains("..")) {
                aiFiles.add(
                    VirtualProjectFile(
                        path = path,
                        content = content,
                        isAiGenerated = true
                    )
                )
            }
        }

        if (aiFiles.isEmpty()) {
            throw IllegalStateException("No valid source files were returned. Refine your prompt and retry.")
        }

        // Merge with guaranteed valid Gradle wrapper, build scripts, manifest, proguard, and GitHub Actions workflow
        val merged = LinkedHashMap<String, VirtualProjectFile>()
        merged["settings.gradle.kts"] = VirtualProjectFile(
            "settings.gradle.kts",
            AndroidProjectTemplates.rootSettingsGradle(appName),
            isAutoScaffolded = true
        )
        merged["build.gradle.kts"] = VirtualProjectFile(
            "build.gradle.kts",
            AndroidProjectTemplates.rootBuildGradle(),
            isAutoScaffolded = true
        )
        merged["gradle.properties"] = VirtualProjectFile(
            "gradle.properties",
            AndroidProjectTemplates.gradleProperties(),
            isAutoScaffolded = true
        )
        merged["gradlew"] = VirtualProjectFile(
            "gradlew",
            AndroidProjectTemplates.gradlewScript(),
            isExecutable = true,
            isAutoScaffolded = true
        )
        merged["gradlew.bat"] = VirtualProjectFile(
            "gradlew.bat",
            AndroidProjectTemplates.gradlewBatScript(),
            isAutoScaffolded = true
        )
        merged["gradle/wrapper/gradle-wrapper.properties"] = VirtualProjectFile(
            "gradle/wrapper/gradle-wrapper.properties",
            AndroidProjectTemplates.gradleWrapperProperties(),
            isAutoScaffolded = true
        )
        merged["app/build.gradle.kts"] = VirtualProjectFile(
            "app/build.gradle.kts",
            AndroidProjectTemplates.appBuildGradle(safePackage, minSdk, targetSdk),
            isAutoScaffolded = true
        )
        merged["app/proguard-rules.pro"] = VirtualProjectFile(
            "app/proguard-rules.pro",
            AndroidProjectTemplates.proguardRules(),
            isAutoScaffolded = true
        )
        merged["app/src/main/AndroidManifest.xml"] = VirtualProjectFile(
            "app/src/main/AndroidManifest.xml",
            AndroidProjectTemplates.androidManifest(appName),
            isAutoScaffolded = true
        )
        merged["app/src/main/res/values/strings.xml"] = VirtualProjectFile(
            "app/src/main/res/values/strings.xml",
            AndroidProjectTemplates.stringsXml(appName),
            isAutoScaffolded = true
        )
        merged[".github/workflows/android-build.yml"] = VirtualProjectFile(
            ".github/workflows/android-build.yml",
            AndroidProjectTemplates.GITHUB_ACTIONS_WORKFLOW_YAML,
            isAutoScaffolded = true
        )

        // Overlay AI-generated Kotlin/UI files
        aiFiles.forEach { f ->
            merged[f.path] = f
        }

        return GeneratedProject(
            appName = appName,
            packageId = safePackage,
            minSdk = minSdk,
            targetSdk = targetSdk,
            buildVariant = buildVariant,
            summary = summary,
            promptUsed = userPrompt,
            files = merged.values.sortedBy { it.path }
        )
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }
}
