package com.example

import com.example.data.zip.ZipGuardrailValidator
import com.example.domain.model.GuardrailSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipGuardrailValidatorTest {

    @Test
    fun blocksZipSlipTraversalEntry() {
        val zipBytes = createZip(
            mapOf("../evil.sh" to "#!/bin/sh\necho pwned")
        )
        val result = ZipGuardrailValidator.validateZipStream(
            inputStream = ByteArrayInputStream(zipBytes),
            archiveName = "bad.zip",
            reportedSize = zipBytes.size.toLong()
        )
        assertTrue(result.isBlocked)
        assertTrue(result.checks.any { it.id == "zip_slip" && it.severity == GuardrailSeverity.BLOCKED })
    }

    @Test
    fun normalizesNestedRootAndAutoScaffoldsMissingGradleFiles() {
        val zipBytes = createZip(
            mapOf(
                "MyDemoApp-main/app/src/main/java/com/demo/MainActivity.kt" to "package com.demo\nclass MainActivity"
            )
        )
        val result = ZipGuardrailValidator.validateZipStream(
            inputStream = ByteArrayInputStream(zipBytes),
            archiveName = "demo.zip",
            reportedSize = zipBytes.size.toLong()
        )
        assertFalse(result.isBlocked)
        assertEquals("MyDemoApp-main/", result.normalizedRootPrefix)
        val paths = result.files.map { it.path }.toSet()
        assertTrue(paths.contains("settings.gradle.kts"))
        assertTrue(paths.contains("build.gradle.kts"))
        assertTrue(paths.contains("app/build.gradle.kts"))
        assertTrue(paths.contains("gradle.properties"))
        assertTrue(paths.contains("gradlew"))
        assertTrue(paths.contains("gradlew.bat"))
        assertTrue(paths.contains("gradle/wrapper/gradle-wrapper.properties"))
        assertTrue(paths.contains("app/src/main/AndroidManifest.xml"))
        assertTrue(paths.contains("app/proguard-rules.pro"))
        assertTrue(paths.contains(".github/workflows/android-build.yml"))
        assertTrue(result.files.first { it.path == "gradlew" }.isExecutable)
    }

    private fun createZip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
