package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.BuildRecord
import com.example.domain.model.BuildStatus
import com.example.domain.model.LogLevel
import com.example.ui.components.StatusPill
import com.example.ui.theme.BuildCrimson
import com.example.ui.theme.BuildEmerald
import com.example.ui.theme.CyanMint
import com.example.ui.theme.DeepInk
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TerminalBg

@Composable
fun BuildsScreen(
    builds: List<BuildRecord>,
    selectedBuildId: String?,
    stagedFilesByBuildId: Map<String, List<com.example.domain.model.VirtualProjectFile>>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSelectBuild: (String?) -> Unit,
    onDeleteBuild: (String) -> Unit,
    onExportStagedZip: (String, List<com.example.domain.model.VirtualProjectFile>) -> Unit,
    onGoCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDetail = remember(builds, selectedBuildId) {
        builds.firstOrNull { it.id == selectedBuildId }
    }

    if (activeDetail != null) {
        BackHandler { onSelectBuild(null) }
        val stagedFiles = stagedFilesByBuildId[activeDetail.id]
        BuildDetailView(
            build = activeDetail,
            stagedFiles = stagedFiles,
            onExportZip = {
                if (!stagedFiles.isNullOrEmpty()) {
                    onExportStagedZip(activeDetail.projectName, stagedFiles)
                }
            },
            onBack = { onSelectBuild(null) },
            onDelete = {
                onDeleteBuild(activeDetail.id)
                onSelectBuild(null)
            },
            onRefresh = onRefresh,
            modifier = modifier
        )
        return
    }

    var statusFilter by remember { mutableStateOf<BuildStatus?>(null) }
    val filtered = remember(builds, statusFilter) {
        if (statusFilter == null) builds else builds.filter { it.status == statusFilter }
    }
    val previewEmpty = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_builds_1798771946669)
    } else null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Builds & Logs", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Real-time GitHub Actions runs & staged builds",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_builds_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CyanMint)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                    }
                }
            }
        }

        if (builds.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All (${builds.size})") }
                    )
                    listOf(BuildStatus.QUEUED, BuildStatus.IN_PROGRESS, BuildStatus.SUCCESS, BuildStatus.FAILURE).forEach { st ->
                        val count = builds.count { it.status == st }
                        if (count > 0) {
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = if (statusFilter == st) null else st },
                                label = { Text("${st.label} ($count)") }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = R.drawable.img_empty_builds_1798771946669,
                            contentDescription = stringResource(R.string.cd_empty_builds),
                            placeholder = previewEmpty,
                            error = previewEmpty,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.85f)
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Text("No pipeline runs yet", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Create a project from a prompt or upload an Android ZIP to monitor live workflow runs and logs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onGoCreate,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Start First Build")
                        }
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { build ->
                BuildSummaryRow(build = build, onClick = { onSelectBuild(build.id) })
            }
        }
    }
}

@Composable
private fun BuildDetailView(
    build: BuildRecord,
    stagedFiles: List<com.example.domain.model.VirtualProjectFile>?,
    onExportZip: () -> Unit,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var logSearch by remember { mutableStateOf("") }
    val filteredLogs = remember(build.logs, logSearch) {
        if (logSearch.isBlank()) build.logs else build.logs.filter {
            it.text.contains(logSearch, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("build_detail_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(build.projectName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${build.repoFullName} • #${build.runNumber} • ${build.commitSha}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove build record", tint = BuildCrimson)
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(build.status)
                        Text(
                            text = "${build.variant.label} • ${build.source.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanMint
                        )
                    }
                    if (!build.errorSummary.isNullOrBlank()) {
                        Text(
                            text = build.errorSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = ForgeAmber
                        )
                    }
                    if (!stagedFiles.isNullOrEmpty()) {
                        Button(
                            onClick = onExportZip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("export_staged_zip_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanMint,
                                contentColor = DeepInk
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Export Validated ZIP (${stagedFiles.size} files)")
                        }
                    }
                }
            }
        }

        // Pipeline Steps
        item {
            Text("PIPELINE STEPS", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
        }
        items(build.steps, key = { it.number }) { step ->
            val (icon, tint) = when (step.status) {
                BuildStatus.SUCCESS -> Icons.Outlined.CheckCircle to BuildEmerald
                BuildStatus.FAILURE -> Icons.Outlined.ErrorOutline to BuildCrimson
                BuildStatus.IN_PROGRESS -> Icons.Outlined.Terminal to ElectricSky
                else -> Icons.Outlined.Schedule to MutedSlate
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${step.number}. ${step.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (step.durationLabel.isNotBlank()) {
                        Text(step.durationLabel, style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                    }
                }
            }
        }

        // Live Terminal Logs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("STREAMING LOGS", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                OutlinedButton(
                    onClick = {
                        val all = build.logs.joinToString("\n") { "[${it.timestamp}] ${it.text}" }
                        clipboard.setText(AnnotatedString(all))
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
            }
        }

        if (build.logs.size > 3) {
            item {
                OutlinedTextField(
                    value = logSearch,
                    onValueChange = { logSearch = it },
                    placeholder = { Text("Filter log lines…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(TerminalBg)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (filteredLogs.isEmpty()) {
                        Text(
                            text = "No log lines recorded yet for this run.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlate
                        )
                    } else {
                        filteredLogs.forEach { line ->
                            val color = when (line.level) {
                                LogLevel.SUCCESS -> BuildEmerald
                                LogLevel.WARN -> ForgeAmber
                                LogLevel.ERROR -> BuildCrimson
                                LogLevel.CMD -> ElectricSky
                                LogLevel.INFO -> Color(0xFFCBD5E1)
                            }
                            Text(
                                text = "${line.timestamp}  ${line.text}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = color
                            )
                        }
                    }
                }
            }
        }
    }
}
