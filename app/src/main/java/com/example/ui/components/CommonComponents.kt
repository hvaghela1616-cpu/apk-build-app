package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.PkceChallenge
import com.example.data.templates.AndroidProjectTemplates
import com.example.domain.model.BuildStatus
import com.example.domain.model.GuardrailSeverity
import com.example.domain.model.VirtualProjectFile
import com.example.ui.theme.BuildCrimson
import com.example.ui.theme.BuildCrimsonContainer
import com.example.ui.theme.BuildEmerald
import com.example.ui.theme.BuildEmeraldContainer
import com.example.ui.theme.CyanMint
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.ElectricSkyContainer
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeAmberContainer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.TerminalBg

@Composable
fun StatusPill(status: BuildStatus, modifier: Modifier = Modifier) {
    val (bg, fg, icon) = when (status) {
        BuildStatus.SUCCESS -> Triple(BuildEmeraldContainer, BuildEmerald, Icons.Outlined.CheckCircle)
        BuildStatus.FAILURE -> Triple(BuildCrimsonContainer, BuildCrimson, Icons.Outlined.ErrorOutline)
        BuildStatus.IN_PROGRESS -> Triple(ElectricSkyContainer, ElectricSky, Icons.Outlined.Terminal)
        BuildStatus.VALIDATING -> Triple(ForgeAmberContainer, ForgeAmber, Icons.Outlined.Security)
        BuildStatus.QUEUED -> Triple(ForgeAmberContainer, ForgeAmber, Icons.Outlined.Schedule)
        BuildStatus.CANCELLED -> Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MutedSlate, Icons.Outlined.Close)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = status.label, tint = fg, modifier = Modifier.size(13.dp))
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun SeverityBadge(severity: GuardrailSeverity, modifier: Modifier = Modifier) {
    val (bg, fg, label) = when (severity) {
        GuardrailSeverity.PASS -> Triple(BuildEmeraldContainer, BuildEmerald, "PASS")
        GuardrailSeverity.AUTO_FIXED -> Triple(ElectricSkyContainer, ElectricSky, "FIXED")
        GuardrailSeverity.WARNING -> Triple(ForgeAmberContainer, ForgeAmber, "WARN")
        GuardrailSeverity.BLOCKED -> Triple(BuildCrimsonContainer, BuildCrimson, "BLOCK")
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

@Composable
fun ProjectFileRow(
    file: VirtualProjectFile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("file_row_${file.path.replace('/', '_')}"),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val icon = when {
                file.isAiGenerated -> Icons.Outlined.AutoFixHigh
                file.path.endsWith(".yml") -> Icons.Outlined.Terminal
                file.path.endsWith(".kt") -> Icons.Outlined.Code
                else -> Icons.Outlined.Description
            }
            val tint = when {
                file.isAiGenerated -> CyanMint
                file.isAutoScaffolded -> ElectricSky
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.path,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (file.isAiGenerated) {
                        Text("AI generated", style = MaterialTheme.typography.labelSmall, color = CyanMint)
                    } else if (file.isAutoScaffolded) {
                        Text("Auto-scaffolded", style = MaterialTheme.typography.labelSmall, color = ElectricSky)
                    }
                    if (file.isExecutable) {
                        Text("+x (100755)", style = MaterialTheme.typography.labelSmall, color = BuildEmerald)
                    }
                }
            }
            Text(
                text = if (file.byteSize < 1024) "${file.byteSize} B" else "${file.byteSize / 1024} KB",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlate
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeViewerBottomSheet(
    file: VirtualProjectFile,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.path,
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanMint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            if (file.isAiGenerated) append("AI Generated • ")
                            if (file.isAutoScaffolded) append("Guardrail Scaffold • ")
                            if (file.isExecutable) append("POSIX 100755 (+x) • ")
                            append("${file.byteSize} bytes")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(file.content)) },
                    modifier = Modifier.testTag("copy_code_button")
                ) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_text),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 460.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TerminalBg)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = file.content,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
                    ),
                    color = Color(0xFFE2E8F0)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlueprintsBottomSheet(
    onDismiss: () -> Unit,
    onExportTemplateZip: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tabs = listOf("Workflow YAML", "OAuth Relay", "Sample ZIP")
    val contentText = when (selectedTab) {
        0 -> AndroidProjectTemplates.GITHUB_ACTIONS_WORKFLOW_YAML
        1 -> AndroidProjectTemplates.BACKEND_RELAY_CONTRACT_MD
        else -> AndroidProjectTemplates.SAMPLE_ZIP_LAYOUT_TREE
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CI/CD & Relay Blueprints",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Ready-to-use workflow, backend contract & ZIP layout",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(contentText)) },
                    modifier = Modifier.testTag("copy_blueprint_button")
                ) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_text)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = CyanMint
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 380.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TerminalBg)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = contentText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = Color(0xFFCBD5E1)
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString(contentText)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                Button(
                    onClick = {
                        onExportTemplateZip()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_sample_template_zip"),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanMint)
                ) {
                    Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Starter ZIP", maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubRelaySetupSheet(
    relayConfigured: Boolean,
    pkcePreview: PkceChallenge?,
    onOpenBlueprints: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ElectricSkyContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null, tint = ElectricSky)
                }
                Column {
                    Text(
                        text = "Zero-Config GitHub OAuth PKCE",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "No PAT tokens, server URLs, or keys stored on device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (relayConfigured) BuildEmeraldContainer else ForgeAmberContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        if (relayConfigured) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = if (relayConfigured) BuildEmerald else ForgeAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (relayConfigured) {
                            "OAuth relay service is configured and ready for GitHub App installation."
                        } else {
                            "Relay backend URL is not yet set in this build (OAUTH_RELAY_BASE_URL). Configure it in Secrets/CI to enable live browser sign-in—users never paste secrets in the app."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(TerminalBg)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("PKCE Handshake Ready", style = MaterialTheme.typography.labelLarge, color = CyanMint)
                Text(
                    "Redirect URI: ${AndroidProjectTemplates.DEFAULT_RELAY_CALLBACK_URI}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (pkcePreview != null) {
                    Text(
                        "S256 Challenge: ${pkcePreview.codeChallenge.take(28)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "CSRF State: ${pkcePreview.state.take(20)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenBlueprints()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("View Relay Contract", maxLines = 1)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanMint)
                ) {
                    Text("Done")
                }
            }
        }
    }
}
