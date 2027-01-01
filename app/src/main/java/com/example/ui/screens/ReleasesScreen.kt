package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.zip.ZipGuardrailValidator
import com.example.domain.model.DownloadProgressState
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ReleaseAssetItem
import com.example.ui.theme.BuildCrimson
import com.example.ui.theme.BuildEmerald
import com.example.ui.theme.BuildEmeraldContainer
import com.example.ui.theme.CyanMint
import com.example.ui.theme.DeepInk
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeAmberContainer
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg

@Composable
fun ReleasesScreen(
    releases: List<ReleaseAssetItem>,
    downloads: Map<String, DownloadProgressState>,
    canInstallUnknownApps: Boolean,
    onRequestInstallPermission: () -> Unit,
    onStartOrResumeDownload: (ReleaseAssetItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onInstallApk: (String) -> Unit,
    onOpenBlueprints: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val previewEmpty = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_releases_1798771947226)
    } else null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Releases", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Direct resumable downloads for large APKs (up to GitHub Release 2 GB limit) with SHA-256 checks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // REQUEST_INSTALL_PACKAGES guidance card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (canInstallUnknownApps) BuildEmeraldContainer else ForgeAmberContainer
            ) {
                Row(
                    modifier = Modifier
                        .border(
                            1.dp,
                            (if (canInstallUnknownApps) BuildEmerald else ForgeAmber).copy(alpha = 0.35f),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        if (canInstallUnknownApps) Icons.Outlined.Verified else Icons.Outlined.Security,
                        contentDescription = null,
                        tint = if (canInstallUnknownApps) BuildEmerald else ForgeAmber
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (canInstallUnknownApps) "Direct APK install ready" else "Install permission needed",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (canInstallUnknownApps) {
                                "This device allows installing verified APKs downloaded from your GitHub Releases."
                            } else {
                                "Grant \"Install unknown apps\" (REQUEST_INSTALL_PACKAGES) for one-tap APK installs."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!canInstallUnknownApps) {
                        OutlinedButton(
                            onClick = onRequestInstallPermission,
                            modifier = Modifier.testTag("grant_install_permission_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Allow", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (releases.isEmpty()) {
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
                            model = R.drawable.img_empty_releases_1798771947226,
                            contentDescription = stringResource(R.string.cd_empty_releases),
                            placeholder = previewEmpty,
                            error = previewEmpty,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.82f)
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Text("No published releases yet", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Once a GitHub Actions workflow finishes compiling, your signed APK, size, and SHA-256 checksum will appear here for resumable direct download.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenBlueprints,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Inspect Release Workflow YAML")
                        }
                    }
                }
            }
        } else {
            items(releases, key = { it.id }) { asset ->
                val dl = downloads[asset.id]
                ReleaseAssetCard(
                    asset = asset,
                    downloadState = dl,
                    onCopySha = { clipboard.setText(AnnotatedString(asset.sha256Checksum)) },
                    onDownload = { onStartOrResumeDownload(asset) },
                    onPause = { onPauseDownload(asset.id) },
                    onInstall = { dl?.localFilePath?.let(onInstallApk) }
                )
            }
        }
    }
}

@Composable
private fun ReleaseAssetCard(
    asset: ReleaseAssetItem,
    downloadState: DownloadProgressState?,
    onCopySha: () -> Unit,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onInstall: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ElectricSky.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(asset.tag, style = MaterialTheme.typography.labelSmall, color = ElectricSky)
                        }
                        Text(
                            asset.variant.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanMint
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        asset.apkFileName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    ZipGuardrailValidator.formatBytes(asset.sizeBytes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // SHA-256 Checksum row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SHA-256: ${asset.sha256Checksum.take(18)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopySha) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_text),
                        modifier = Modifier.size(16.dp),
                        tint = MutedSlate
                    )
                }
            }

            // Download progress or action controls
            when (downloadState?.status) {
                DownloadStatus.DOWNLOADING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadState.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = CyanMint
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${ZipGuardrailValidator.formatBytes(downloadState.bytesDownloaded)} / ${ZipGuardrailValidator.formatBytes(downloadState.totalBytes)} • ${ZipGuardrailValidator.formatBytes(downloadState.speedBytesPerSec)}/s",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanMint
                            )
                            OutlinedButton(onClick = onPause) {
                                Icon(Icons.Outlined.Pause, contentDescription = stringResource(R.string.cd_pause_download), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pause")
                            }
                        }
                    }
                }
                DownloadStatus.PAUSED -> {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeAmber, contentColor = DeepInk)
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = stringResource(R.string.cd_resume_download), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume (${(downloadState.progressFraction * 100).toInt()}%)")
                    }
                }
                DownloadStatus.VERIFYING -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(modifier = Modifier.weight(1f), color = BuildEmerald)
                        Text("Verifying SHA-256…", style = MaterialTheme.typography.labelSmall, color = BuildEmerald)
                    }
                }
                DownloadStatus.COMPLETED -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (downloadState.sha256Verified == false) BuildCrimson else BuildEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                if (downloadState.sha256Verified == false) "Checksum mismatch — verify source!" else "Downloaded & SHA-256 verified",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (downloadState.sha256Verified == false) BuildCrimson else BuildEmerald
                            )
                        }
                        Button(
                            onClick = onInstall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BuildEmerald, contentColor = DeepInk)
                        ) {
                            Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_install_now), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                DownloadStatus.FAILED -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            downloadState.errorMessage ?: "Download failed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = BuildCrimson
                        )
                        OutlinedButton(
                            onClick = onDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Retry Download")
                        }
                    }
                }
                else -> {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_release_${asset.id}"),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Direct Download APK", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
