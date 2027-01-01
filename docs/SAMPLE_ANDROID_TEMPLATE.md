# Sample Valid Minimal Android Template ZIP Layout

Below is the minimal project structure expected by **AI-BUILD** and `.github/workflows/android-build.yml` for reliable JDK 17/21 compilation on GitHub Actions. If any mandatory Gradle or manifest file is missing from an uploaded ZIP, AI-BUILD auto-scaffolds it before pushing.

```text
my-android-app/
├── .github/
│   └── workflows/
│       └── android-build.yml            # Temurin JDK 17, Gradle cache, artifact & Release upload
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar           # Binary wrapper (required in CI)
│       └── gradle-wrapper.properties    # distributionUrl pinned to gradle-8.11.1-bin.zip
├── app/
│   ├── build.gradle.kts                 # namespace, applicationId, compileSdk, Compose BOM
│   ├── proguard-rules.pro               # R8 keep rules for signed release APKs
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml      # Exported launcher MainActivity aligned with namespace
│           ├── java/com/aibuild534/sample/
│           │   └── MainActivity.kt      # ComponentActivity + Jetpack Compose Material 3
│           └── res/
│               └── values/
│                   ├── strings.xml
│                   └── themes.xml
├── build.gradle.kts                     # Root plugins (apply false)
├── settings.gradle.kts                  # Repositories + include(":app")
├── gradle.properties                    # android.useAndroidX=true, org.gradle.jvmargs=-Xmx4g
├── gradlew                              # POSIX executable mode 100755 (+x)
└── gradlew.bat
```

## Security & Hygiene Rules Enforced on Upload
1. **Zip-slip rejection**: Any entry containing `../`, leading `/`, Windows drive prefixes (`C:\`), or null bytes is rejected immediately.
2. **Size guardrails**: Archives > 150 MB or expanding past 400 MB / 6,000 entries are blocked with actionable feedback.
3. **Root folder normalization**: Single nested wrapper directories (such as `Repo-main/app/...`) are stripped so Gradle files live at repository root.
4. **Build cache exclusion**: `build/` and `.gradle/` directories inside the ZIP are skipped cleanly.
5. **Executable preservation**: `gradlew` is flagged with POSIX mode `100755` for Git tree uploads and `chmod +x gradlew` runs inside GitHub Actions.
