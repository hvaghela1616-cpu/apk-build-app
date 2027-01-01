package com.example.data.templates

import com.example.domain.model.BuildVariant
import com.example.domain.model.PromptPreset
import com.example.domain.model.VirtualProjectFile

object AndroidProjectTemplates {

    const val DEFAULT_RELAY_CALLBACK_URI = "aibuild534://oauth/callback"

    val PROMPT_PRESETS = listOf(
        PromptPreset(
            id = "habits",
            title = "Habit Pulse",
            subtitle = "Daily streaks & reminders",
            suggestedAppName = "Habit Pulse",
            suggestedPackage = "com.aibuild534.habitpulse",
            prompt = "Build a sleek dark-mode habit tracker with daily check-in cards, streak counter badges, a 7-day completion strip, and a quick add dialog."
        ),
        PromptPreset(
            id = "expenses",
            title = "SplitEase",
            subtitle = "Trip expense splitter",
            suggestedAppName = "SplitEase",
            suggestedPackage = "com.aibuild534.splitease",
            prompt = "Create a group expense splitter app where users add bills, assign participants, view per-person balances, and calculate minimal settlement transfers."
        ),
        PromptPreset(
            id = "pomodoro",
            title = "FocusTimer",
            subtitle = "Pomodoro & ambient log",
            suggestedAppName = "FocusTimer",
            suggestedPackage = "com.aibuild534.focustimer",
            prompt = "Design a minimal Pomodoro timer with 25/5/15 minute mode chips, circular animated countdown ring, start/pause/reset controls, and session counter."
        ),
        PromptPreset(
            id = "converter",
            title = "UnitLab",
            subtitle = "Fast dev unit converter",
            suggestedAppName = "UnitLab",
            suggestedPackage = "com.aibuild534.unitlab",
            prompt = "Build a developer and engineering unit converter supporting length, weight, temperature, data sizes (KB/MB/GB/MiB), and px/dp conversions with live calculation."
        )
    )

    val GITHUB_ACTIONS_WORKFLOW_YAML = """
name: Android CI/CD APK Build

on:
  workflow_dispatch:
    inputs:
      build_variant:
        description: "Build variant to compile (debug or release)"
        required: true
        default: "debug"
        type: choice
        options:
          - debug
          - release
      release_tag:
        description: "Optional GitHub Release tag (e.g. v1.0.0)"
        required: false
        default: ""
        type: string
      create_release:
        description: "Publish APK as a GitHub Release asset"
        required: false
        default: true
        type: boolean
  push:
    branches: ["main"]
    tags: ["v*"]

permissions:
  contents: write
  actions: read

env:
  JAVA_VERSION: "17"
  GRADLE_OPTS: "-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8"

jobs:
  build:
    name: Build Android APK
    runs-on: ubuntu-latest
    timeout-minutes: 30

    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17 (Temurin)
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: ${'$'}{{ env.JAVA_VERSION }}

      - name: Setup Gradle & cache packages
        uses: gradle/actions/setup-gradle@v4
        with:
          cache-read-only: false

      - name: Ensure gradlew is executable
        run: chmod +x gradlew

      - name: Compile APK
        run: |
          if [[ "${'$'}{{ inputs.build_variant }}" == "release" ]]; then
            ./gradlew assembleRelease --stacktrace --no-daemon
          else
            ./gradlew assembleDebug --stacktrace --no-daemon
          fi

      - name: Upload APK & SHA-256 checksum
        uses: actions/upload-artifact@v4
        with:
          name: apk-${'$'}{{ inputs.build_variant || 'debug' }}-${'$'}{{ github.run_number }}
          path: app/build/outputs/apk/**/*.apk
          retention-days: 30

      - name: Publish GitHub Release asset
        if: ${'$'}{{ inputs.create_release == true || startsWith(github.ref, 'refs/tags/v') }}
        env:
          GH_TOKEN: ${'$'}{{ secrets.GITHUB_TOKEN }}
        run: |
          TAG="${'$'}{{ inputs.release_tag || github.ref_name }}"
          APK=$(find app/build/outputs/apk -name "*.apk" | head -n 1)
          sha256sum "${'$'}APK" > "${'$'}APK.sha256"
          gh release create "${'$'}TAG" "${'$'}APK" "${'$'}APK.sha256" --title "AI-BUILD ${'$'}TAG" --latest
""".trimIndent()

    val BACKEND_RELAY_CONTRACT_MD = """
# AI-BUILD Backend OAuth & Relay Contract

Zero-Manual-Config design: the Android client NEVER asks users for PAT tokens, server URLs, API keys, or keystore passwords.

## 1. Auth Flow (OAuth 2.0 PKCE + GitHub App)
- `GET /v1/auth/github/start?code_challenge=<S256>&state=<nonce>&redirect_uri=aibuild534://oauth/callback`
  - Returns `302` to GitHub App OAuth authorize URL.
- `POST /v1/auth/github/exchange`
  - Body: `{ "code": "...", "code_verifier": "...", "state": "..." }`
  - Relay validates PKCE verifier, exchanges code with GitHub using server-side client secret, and returns a short-lived scoped session token + connected user profile + GitHub App installation ID.
- `POST /v1/auth/github/refresh`
  - Rotates short-lived relay session tokens without exposing GitHub refresh tokens to the APK.
- `DELETE /v1/auth/session`
  - Revokes relay session and clears server-side token cache.

## 2. Repository & Build Relay Endpoints
- `GET /v1/repos` -> Lists repositories where the GitHub App is installed.
- `POST /v1/repos/ensure` -> Creates or reuses target repository (`{ "name": "...", "private": true }`).
- `POST /v1/repos/{owner}/{repo}/push-tree` -> Uploads validated file tree via Git Data API preserving POSIX mode `100755` for `gradlew`.
- `POST /v1/repos/{owner}/{repo}/dispatch` -> Triggers `.github/workflows/android-build.yml` (`build_variant`, `release_tag`, `create_release`).
- `GET /v1/repos/{owner}/{repo}/runs` -> Proxies GitHub Actions workflow runs with normalized status and rate-limit headers.
- `GET /v1/repos/{owner}/{repo}/runs/{runId}/logs` -> Streams job logs (NDJSON / SSE).
- `GET /v1/repos/{owner}/{repo}/releases` -> Lists Release tags, APK assets, byte sizes, SHA-256 checksums, and signed direct download URLs supporting HTTP `Range` requests.

## 3. Signing Secrets (Never in Client APK)
Configure on GitHub Repository/Organization Secrets:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_STORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

## 4. Webhooks (Optional Push Updates)
- `POST /webhooks/github` (verifies `X-Hub-Signature-256` HMAC)
  - Handles `workflow_run`, `workflow_job`, and `release` events to update relay status cache and reduce REST polling.
""".trimIndent()

    val SAMPLE_ZIP_LAYOUT_TREE = """
my-android-app/
├── .github/
│   └── workflows/
│       └── android-build.yml
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar          # Required binary in real Gradle builds
│       └── gradle-wrapper.properties   # Pinned Gradle 8.11.1 distribution
├── app/
│   ├── build.gradle.kts                # AGP + Kotlin Compose + namespace
│   ├── proguard-rules.pro              # Release R8 rules
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml     # Aligned package / activity export
│           ├── java/com/aibuild534/sample/
│           │   └── MainActivity.kt
│           └── res/
│               └── values/
│                   ├── strings.xml
│                   └── themes.xml
├── build.gradle.kts                    # Root plugins (apply false)
├── settings.gradle.kts                 # Repos & include(":app")
├── gradle.properties                   # android.useAndroidX=true, -Xmx4g
├── gradlew                             # POSIX mode 100755 (+x)
└── gradlew.bat
""".trimIndent()

    fun rootSettingsGradle(appName: String): String = """
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "${appName.replace("\"", "")}"
include(":app")
""".trimIndent()

    fun rootBuildGradle(): String = """
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}
""".trimIndent()

    fun appBuildGradle(packageId: String, minSdk: Int = 24, targetSdk: Int = 35): String = """
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "$packageId"
    compileSdk = $targetSdk

    defaultConfig {
        applicationId = "$packageId"
        minSdk = $minSdk
        targetSdk = $targetSdk
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("STORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
""".trimIndent()

    fun gradleProperties(): String = """
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
""".trimIndent()

    fun gradleWrapperProperties(): String = """
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.11.1-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
""".trimIndent()

    fun gradlewScript(): String = """
#!/bin/sh
# Minimal POSIX Gradle Wrapper launcher scaffolded by AI-BUILD.
APP_HOME=$(cd "$(dirname "$0")" && pwd)
CLASSPATH="${'$'}APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ -n "${'$'}JAVA_HOME" ]; then
    JAVACMD="${'$'}JAVA_HOME/bin/java"
else
    JAVACMD="java"
fi
if [ ! -f "${'$'}CLASSPATH" ]; then
    echo "ERROR: gradle/wrapper/gradle-wrapper.jar is missing." >&2
    exit 1
fi
exec "${'$'}JAVACMD" -Xmx64m -Xms64m -Dorg.gradle.appname=gradlew -classpath "${'$'}CLASSPATH" org.gradle.wrapper.GradleWrapperMain "${'$'}@"
""".trimIndent()

    fun gradlewBatScript(): String = """
@echo off
set APP_HOME=%~dp0
set CLASSPATH=%APP_HOME%gradle\wrapper\gradle-wrapper.jar
if not exist "%CLASSPATH%" (
    echo ERROR: gradle\wrapper\gradle-wrapper.jar is missing.
    exit /b 1
)
java -Xmx64m -Xms64m -Dorg.gradle.appname=gradlew -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
""".trimIndent()

    fun proguardRules(): String = """
# AI-BUILD default R8 / ProGuard rules for release builds
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class androidx.compose.** { *; }
-dontwarn kotlin.**
""".trimIndent()

    fun androidManifest(appName: String): String = """
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application
        android:allowBackup="true"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@android:style/Theme.Material.NoActionBar">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:label="@string/app_name">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
""".trimIndent()

    fun stringsXml(appName: String): String = """
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">${appName.replace("<", "").replace(">", "")}</string>
</resources>
""".trimIndent()

    fun buildMinimalTemplateFiles(
        appName: String = "Starter App",
        packageId: String = "com.aibuild534.starter",
        minSdk: Int = 24,
        targetSdk: Int = 35
    ): List<VirtualProjectFile> {
        val pkgPath = packageId.replace('.', '/')
        val mainActivity = """
package $packageId

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var count by remember { mutableIntStateOf(0) }
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("$appName", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { count++ }) {
                            Text("Tapped ${'$'}count times")
                        }
                    }
                }
            }
        }
    }
}
""".trimIndent()

        return listOf(
            VirtualProjectFile("settings.gradle.kts", rootSettingsGradle(appName)),
            VirtualProjectFile("build.gradle.kts", rootBuildGradle()),
            VirtualProjectFile("gradle.properties", gradleProperties()),
            VirtualProjectFile("gradlew", gradlewScript(), isExecutable = true),
            VirtualProjectFile("gradlew.bat", gradlewBatScript()),
            VirtualProjectFile("gradle/wrapper/gradle-wrapper.properties", gradleWrapperProperties()),
            VirtualProjectFile("app/build.gradle.kts", appBuildGradle(packageId, minSdk, targetSdk)),
            VirtualProjectFile("app/proguard-rules.pro", proguardRules()),
            VirtualProjectFile("app/src/main/AndroidManifest.xml", androidManifest(appName)),
            VirtualProjectFile("app/src/main/res/values/strings.xml", stringsXml(appName)),
            VirtualProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", mainActivity),
            VirtualProjectFile(".github/workflows/android-build.yml", GITHUB_ACTIONS_WORKFLOW_YAML)
        )
    }

    fun scaffoldWorkflowComment(variant: BuildVariant): String =
        "# Triggered for ${variant.label} via AI-BUILD"
}
