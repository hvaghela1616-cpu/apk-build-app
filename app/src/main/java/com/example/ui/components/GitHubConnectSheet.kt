package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.PkceChallenge
import com.example.data.templates.AndroidProjectTemplates
import com.example.domain.model.DeviceFlowUiState
import com.example.ui.theme.BuildCrimson
import com.example.ui.theme.BuildCrimsonContainer
import com.example.ui.theme.BuildEmerald
import com.example.ui.theme.BuildEmeraldContainer
import com.example.ui.theme.CyanMint
import com.example.ui.theme.DeepInk
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.ElectricSkyContainer
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeAmberContainer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.TerminalBg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubConnectSheet(
    initialTab: Int = 0, // 0 = Token, 1 = Device Code, 2 = OAuth Relay
    relayConfigured: Boolean,
    defaultClientId: String,
    isConnectingToken: Boolean,
    tokenError: String?,
    deviceFlowState: DeviceFlowUiState,
    pkcePreview: PkceChallenge?,
    onConnectToken: (String) -> Unit,
    onOpenTokenCreationPage: () -> Unit,
    onStartDeviceFlow: (clientId: String) -> Unit,
    onCancelDeviceFlow: () -> Unit,
    onOpenVerificationUrl: (String) -> Unit,
    onStartRelayOAuth: () -> Unit,
    onOpenBlueprints: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    var tokenInput by rememberSaveable { mutableStateOf("") }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var clientIdInput by rememberSaveable { mutableStateOf(defaultClientId) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tabs = listOf("Token", "Device Code", "OAuth Relay")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                        text = "Connect GitHub",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose any method to link your account",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = CyanMint
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        modifier = Modifier.testTag("github_tab_$idx"),
                        text = { Text(title, maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    // OPTION 1: Direct GitHub Personal Access Token (Works immediately, no relay server needed)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BuildEmeraldContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.Security, contentDescription = null, tint = BuildEmerald, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Works instantly with no backend server. Your token is encrypted on-device with Android Keystore AES-256-GCM and cleared anytime on disconnect.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenTokenCreationPage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_github_token_page_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create Token on GitHub (repo + workflow)")
                    }

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("GitHub Token (ghp_ or github_pat_)") },
                        placeholder = { Text("Paste your personal access token") },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showToken) "Hide token" else "Show token"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_token_input")
                    )

                    if (!tokenError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BuildCrimsonContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tokenError,
                                style = MaterialTheme.typography.bodySmall,
                                color = BuildCrimson,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Button(
                        onClick = { onConnectToken(tokenInput) },
                        enabled = !isConnectingToken && tokenInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("verify_connect_token_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isConnectingToken) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = DeepInk)
                            Spacer(Modifier.width(8.dp))
                            Text("Verifying…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Verify & Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                1 -> {
                    // OPTION 2: Official GitHub OAuth Device Code Flow (No backend relay required)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricSkyContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.PhonelinkLock, contentDescription = null, tint = ElectricSky, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Browser sign-in with a short 8-character code on github.com/login/device. No relay server or client secret required—just a GitHub OAuth App Client ID with Device Flow enabled.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        label = { Text("GitHub OAuth App Client ID") },
                        placeholder = { Text("Ov23li...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("device_client_id_input")
                    )

                    when (deviceFlowState) {
                        DeviceFlowUiState.Idle -> {
                            Button(
                                onClick = { onStartDeviceFlow(clientIdInput) },
                                enabled = clientIdInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("start_device_flow_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Get Device Code", fontWeight = FontWeight.Bold)
                            }
                        }

                        DeviceFlowUiState.RequestingCode -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = CyanMint)
                                Spacer(Modifier.width(10.dp))
                                Text("Requesting code from GitHub…", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        is DeviceFlowUiState.AwaitingUser -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TerminalBg)
                                    .border(1.dp, CyanMint.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Enter this code on GitHub", style = MaterialTheme.typography.labelSmall, color = CyanMint)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = deviceFlowState.userCode,
                                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = Color.White
                                    )
                                    IconButton(onClick = { clipboard.setText(AnnotatedString(deviceFlowState.userCode)) }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy device code", tint = CyanMint)
                                    }
                                }
                                Text(
                                    "Waiting for browser approval • expires in ${deviceFlowState.secondsRemaining}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onCancelDeviceFlow,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = { onOpenVerificationUrl(deviceFlowState.verificationUri) },
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .height(48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk)
                                ) {
                                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open GitHub", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        is DeviceFlowUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BuildCrimsonContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = deviceFlowState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BuildCrimson,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Button(
                                onClick = { onStartDeviceFlow(clientIdInput) },
                                enabled = clientIdInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk)
                            ) {
                                Text("Retry Device Code")
                            }
                        }
                    }
                }

                else -> {
                    // OPTION 3: Zero-Manual-Config OAuth 2.0 PKCE Relay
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
                                    "OAUTH_RELAY_BASE_URL is not configured in this build yet. Use the Token or Device Code tab right now, or deploy the relay service later."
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
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenBlueprints()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Relay Contract", maxLines = 1)
                        }
                        Button(
                            onClick = onStartRelayOAuth,
                            enabled = relayConfigured,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanMint, contentColor = DeepInk)
                        ) {
                            Text("Continue", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
