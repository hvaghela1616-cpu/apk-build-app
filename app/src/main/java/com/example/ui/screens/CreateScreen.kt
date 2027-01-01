package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.templates.AndroidProjectTemplates
import com.example.data.zip.ZipGuardrailValidator
import com.example.domain.model.BuildSource
import com.example.domain.model.BuildVariant
import com.example.domain.model.VirtualProjectFile
import com.example.ui.components.ProjectFileRow
import com.example.ui.components.SeverityBadge
import com.example.ui.state.PromptGenUiState
import com.example.ui.state.ZipUiState
import com.example.ui.theme.BuildCrimson
import com.example.ui.theme.BuildCrimsonContainer
import com.example.ui.theme.BuildEmerald
import com.example.ui.theme.CyanMint
import com.example.ui.theme.DeepInk
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg

@Composable
fun CreateScreen(
    initialMode: Int,
    promptState: PromptGenUiState,
    zipState: ZipUiState,
    isPushing: Boolean,
    onGeneratePrompt: (prompt: String, appName: String, packageId: String, minSdk: Int, targetSdk: Int, variant: BuildVariant) -> Unit,
    onLoadMinimalTemplate: (appName: String, packageId: String, minSdk: Int, targetSdk: Int, variant: BuildVariant) -> Unit,
    onValidateZip: (Uri) -> Unit,
    onValidateSampleZip: (simulateZipSlip: Boolean) -> Unit,
    onClearZip: () -> Unit,
    onExportZip: (String, List<VirtualProjectFile>) -> Unit,
    onPushAndBuild: (projectName: String, source: BuildSource, variant: BuildVariant, files: List<VirtualProjectFile>, tag: String?) -> Unit,
    onInspectFile: (VirtualProjectFile) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mode by rememberSaveable(initialMode) { mutableIntStateOf(initialMode) } // 0 = Prompt, 1 = ZIP
    var promptText by rememberSaveable { mutableStateOf(AndroidProjectTemplates.PROMPT_PRESETS.first().prompt) }
    var appName by rememberSaveable { mutableStateOf(AndroidProjectTemplates.PROMPT_PRESETS.first().suggestedAppName) }
    var packageId by rememberSaveable { mutableStateOf(AndroidProjectTemplates.PROMPT_PRESETS.first().suggestedPackage) }
    var minSdk by rememberSaveable { mutableIntStateOf(24) }
    var targetSdk by rememberSaveable { mutableIntStateOf(35) }
    var buildVariant by rememberSaveable { mutableStateOf(BuildVariant.DEBUG) }
    var releaseTag by rememberSaveable { mutableStateOf("v1.0.0") }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onValidateZip(uri)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(zipState) {
        if (mode == 1 && zipState is ZipUiState.Validated) {
            listState.animateScrollToItem(3)
        }
    }
    LaunchedEffect(promptState) {
        if (mode == 0 && (promptState is PromptGenUiState.Ready || promptState is PromptGenUiState.Error)) {
            listState.animateScrollToItem(4)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Create & Validate",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Generate via Gemini AI or audit a project ZIP before GitHub Actions builds it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Segmented Mode Toggle
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("mode_prompt_tab"),
                    icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("AI Prompt", maxLines = 1)
                }
                SegmentedButton(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.testTag("mode_zip_tab"),
                    icon = { Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("ZIP Upload", maxLines = 1)
                }
            }
        }

        if (mode == 0) {
            // Presets Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "STARTER PRESETS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AndroidProjectTemplates.PROMPT_PRESETS.forEach { preset ->
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        appName = preset.suggestedAppName
                                        packageId = preset.suggestedPackage
                                        promptText = preset.prompt
                                    }
                                    .testTag("preset_${preset.id}"),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CyanMint
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Prompt Editor Form
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            label = { Text("Describe your Android app") },
                            placeholder = { Text("e.g., Dark-mode workout timer with interval presets, audio cues, and session history.") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prompt_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = appName,
                                onValueChange = { appName = it },
                                label = { Text("App Name") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("app_name_input")
                            )
                            OutlinedTextField(
                                value = releaseTag,
                                onValueChange = { releaseTag = it },
                                label = { Text("Release Tag") },
                                singleLine = true,
                                modifier = Modifier.width(110.dp)
                            )
                        }

                        OutlinedTextField(
                            value = packageId,
                            onValueChange = { packageId = it },
                            label = { Text("Package / Namespace ID") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("package_id_input")
                        )

                        // SDK Selectors
                        Text("MIN / TARGET SDK", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(24, 26, 28).forEach { sdk ->
                                FilterChip(
                                    selected = minSdk == sdk,
                                    onClick = { minSdk = sdk },
                                    label = { Text("min $sdk") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricSky.copy(alpha = 0.2f),
                                        selectedLabelColor = ElectricSky
                                    )
                                )
                            }
                            listOf(34, 35, 36).forEach { sdk ->
                                FilterChip(
                                    selected = targetSdk == sdk,
                                    onClick = { targetSdk = sdk },
                                    label = { Text("target $sdk") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanMint.copy(alpha = 0.2f),
                                        selectedLabelColor = CyanMint
                                    )
                                )
                            }
                        }

                        // Variant Selector
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuildVariant.entries.forEach { v ->
                                FilterChip(
                                    selected = buildVariant == v,
                                    onClick = { buildVariant = v },
                                    label = { Text(v.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanMint.copy(alpha = 0.18f),
                                        selectedLabelColor = CyanMint
                                    )
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onLoadMinimalTemplate(appName, packageId, minSdk, targetSdk, buildVariant)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("load_template_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Template", maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    onGeneratePrompt(promptText, appName, packageId, minSdk, targetSdk, buildVariant)
                                },
                                enabled = promptState !is PromptGenUiState.Generating,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("generate_project_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanMint,
                                    contentColor = DeepInk
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Generate", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Prompt Generation Output State
            when (promptState) {
                PromptGenUiState.Idle -> Unit
                is PromptGenUiState.Generating -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp,
                                    color = CyanMint
                                )
                                Column {
                                    Text(
                                        "Generating Kotlin + Gradle Tree",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        promptState.statusMessage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanMint
                                    )
                                }
                            }
                        }
                    }
                }
                is PromptGenUiState.Error -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = BuildCrimsonContainer,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(1.dp, BuildCrimson.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = BuildCrimson)
                                    Text(
                                        text = promptState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        onLoadMinimalTemplate(appName, packageId, minSdk, targetSdk, buildVariant)
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Use Validated Starter Template")
                                }
                            }
                        }
                    }
                }
                is PromptGenUiState.Ready -> {
                    val project = promptState.project
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(1.dp, CyanMint.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${project.appName} • ${project.files.size} files ready",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CyanMint
                                )
                                Text(
                                    text = project.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { onExportZip(project.appName, project.files) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("export_generated_zip_button"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Export ZIP", maxLines = 1)
                                    }
                                    Button(
                                        onClick = {
                                            onPushAndBuild(
                                                project.appName,
                                                BuildSource.AI_PROMPT,
                                                project.buildVariant,
                                                project.files,
                                                releaseTag.ifBlank { null }
                                            )
                                        },
                                        enabled = !isPushing,
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .height(48.dp)
                                            .testTag("push_generated_build_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CyanMint,
                                            contentColor = DeepInk
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Push & Build", maxLines = 1, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            text = "GENERATED FILE TREE (TAP TO INSPECT)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlate
                        )
                    }
                    items(project.files, key = { it.path }) { file ->
                        ProjectFileRow(file = file, onClick = { onInspectFile(file) })
                    }
                }
            }
        } else {
            // ZIP UPLOAD & GUARDRAILS MODE
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                        }
                        .testTag("select_zip_dropzone"),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, ElectricSky.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ElectricSky.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.CloudUpload,
                                contentDescription = null,
                                tint = ElectricSky,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.action_select_zip),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Zero-permission Storage Picker • Max 150 MB • Zip-slip protected • Auto-scaffolds missing Gradle files",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onValidateSampleZip(false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("try_sample_zip_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sample ZIP", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onValidateSampleZip(true) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("test_zip_slip_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test Zip-Slip", maxLines = 1)
                    }
                }
            }

            when (zipState) {
                ZipUiState.Idle -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = BuildEmerald, modifier = Modifier.size(18.dp))
                                    Text("Mandatory Guardrails Checked", style = MaterialTheme.typography.titleSmall)
                                }
                                listOf(
                                    "settings.gradle.kts & build.gradle.kts (root + app)",
                                    "gradle.properties (AndroidX + -Xmx4g JVM heap)",
                                    "gradlew / gradlew.bat with POSIX +x (100755)",
                                    "gradle-wrapper.properties & jar presence",
                                    "AndroidManifest.xml namespace alignment",
                                    "app/proguard-rules.pro for release builds",
                                    "Zip-slip (../) & nested root folder normalization"
                                ).forEach { itemText ->
                                    Text("• $itemText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                is ZipUiState.Validating -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(zipState.message, style = MaterialTheme.typography.titleSmall, color = ElectricSky)
                                LinearProgressIndicator(
                                    progress = { zipState.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = ElectricSky
                                )
                            }
                        }
                    }
                }
                is ZipUiState.Validated -> {
                    val res = zipState.result
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("zip_result_card"),
                            color = if (res.isBlocked) BuildCrimsonContainer else MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        if (res.isBlocked) BuildCrimson else BuildEmerald.copy(alpha = 0.5f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = res.archiveName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${ZipGuardrailValidator.formatBytes(res.archiveSizeBytes)} • ${res.passCount} pass • ${res.autoFixedCount} fixed • ${res.warningCount} warn",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (res.isBlocked) BuildCrimson else CyanMint
                                        )
                                    }
                                    OutlinedButton(onClick = onClearZip) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = "Reset ZIP", modifier = Modifier.size(16.dp))
                                    }
                                }

                                if (res.isBlocked) {
                                    Text(
                                        text = res.blockingReason ?: "Archive rejected by security guardrails.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BuildCrimson
                                    )
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BuildVariant.entries.forEach { v ->
                                            FilterChip(
                                                selected = buildVariant == v,
                                                onClick = { buildVariant = v },
                                                label = { Text(v.label) }
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(
                                            onClick = { onExportZip(res.appName, res.files) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("export_repaired_zip_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Repaired ZIP", maxLines = 1)
                                        }
                                        Button(
                                            onClick = {
                                                onPushAndBuild(
                                                    res.appName,
                                                    BuildSource.ZIP_UPLOAD,
                                                    buildVariant,
                                                    res.files,
                                                    releaseTag.ifBlank { null }
                                                )
                                            },
                                            enabled = !isPushing,
                                            modifier = Modifier
                                                .weight(1.2f)
                                                .height(48.dp)
                                                .testTag("push_zip_build_button"),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = CyanMint,
                                                contentColor = DeepInk
                                            ),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Push & Build", maxLines = 1, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("GUARDRAIL AUDIT REPORT", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                    }
                    items(res.checks, key = { it.id }) { check ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SeverityBadge(check.severity)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(check.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    if (res.files.isNotEmpty()) {
                        item {
                            Text(
                                "NORMALIZED PROJECT FILES (${res.files.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate
                            )
                        }
                        items(res.files.take(40), key = { it.path }) { file ->
                            ProjectFileRow(file = file, onClick = { onInspectFile(file) })
                        }
                    }
                }
            }
        }
    }
}
