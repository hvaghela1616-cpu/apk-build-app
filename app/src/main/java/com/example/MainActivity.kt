package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.data.remote.OAuthPkceHelper
import com.example.data.templates.AndroidProjectTemplates
import com.example.domain.model.VirtualProjectFile
import com.example.ui.components.BlueprintsBottomSheet
import com.example.ui.components.CodeViewerBottomSheet
import com.example.ui.components.GitHubConnectSheet
import com.example.ui.screens.BuildsScreen
import com.example.ui.screens.CreateScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReleasesScreen
import com.example.ui.state.MainViewModel
import com.example.ui.state.UiEvent
import com.example.ui.theme.AiBuildTheme
import com.example.ui.theme.CyanMint
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface

private enum class AppDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    CREATE(R.string.nav_create, Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline, "nav_create"),
    BUILDS(R.string.nav_builds, Icons.Filled.Terminal, Icons.Outlined.Terminal, "nav_builds"),
    RELEASES(R.string.nav_releases, Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "nav_releases")
}

class MainActivity : ComponentActivity() {

    private var pendingCallbackIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE any UI or ViewModel creation
        configureAppCheck(this, intent)

        pendingCallbackIntent = intent
        enableEdgeToEdge()

        val appContainer = (application as AiBuildApplication).container
        setContent {
            AiBuildTheme {
                val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(appContainer))

                LaunchedEffect(pendingCallbackIntent) {
                    val data = pendingCallbackIntent
                    if (data?.data?.scheme == "aibuild534") {
                        vm.handleOAuthCallbackIntent(data)
                        pendingCallbackIntent = null
                    }
                    vm.startBuildPollingIfActive()
                }

                AiBuildAppRoot(viewModel = vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingCallbackIntent = intent
    }
}

@Composable
private fun AiBuildAppRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val authSession by viewModel.authSession.collectAsStateWithLifecycle()
    val builds by viewModel.builds.collectAsStateWithLifecycle()
    val releases by viewModel.releases.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val promptState by viewModel.promptState.collectAsStateWithLifecycle()
    val zipState by viewModel.zipState.collectAsStateWithLifecycle()
    val isPushing by viewModel.isPushingToGitHub.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingBuilds.collectAsStateWithLifecycle()
    val selectedBuildId by viewModel.selectedBuildId.collectAsStateWithLifecycle()
    val stagedFilesByBuildId by viewModel.stagedFilesByBuildId.collectAsStateWithLifecycle()
    val pkcePreview by viewModel.lastPkcePreview.collectAsStateWithLifecycle()
    val isConnectingToken by viewModel.isConnectingToken.collectAsStateWithLifecycle()
    val tokenAuthError by viewModel.tokenAuthError.collectAsStateWithLifecycle()
    val deviceFlowState by viewModel.deviceFlowState.collectAsStateWithLifecycle()

    var canInstallUnknownApps by remember { mutableStateOf(viewModel.canRequestPackageInstalls()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstallUnknownApps = viewModel.canRequestPackageInstalls()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var currentTab by rememberSaveable { mutableStateOf(AppDestination.HOME) }
    var createInitialMode by rememberSaveable { mutableIntStateOf(0) }
    var inspectedFile by remember { mutableStateOf<VirtualProjectFile?>(null) }
    var showBlueprints by remember { mutableStateOf(false) }
    var showConnectSheet by remember { mutableStateOf(false) }
    var connectSheetInitialTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Toast -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.OpenUrl -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, event.uri))
                }.onFailure {
                    snackbarHostState.showSnackbar("No browser available to open GitHub OAuth.")
                }
                is UiEvent.ShareZip -> runCatching {
                    val shareIntent = Intent.createChooser(
                        viewModel.createShareZipIntent(event.file),
                        "Export Validated Android Project ZIP"
                    )
                    context.startActivity(shareIntent)
                }.onFailure {
                    snackbarHostState.showSnackbar("Saved ZIP at ${event.file.name}")
                }
                is UiEvent.OpenBuildDetail -> {
                    viewModel.selectBuild(event.buildId)
                    currentTab = AppDestination.BUILDS
                }
                UiEvent.ShowRelaySetupSheet -> {
                    connectSheetInitialTab = 2
                    showConnectSheet = true
                }
                UiEvent.CloseConnectSheet -> showConnectSheet = false
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanMint,
                                    selectedTextColor = CyanMint,
                                    indicatorColor = CyanMint.copy(alpha = 0.14f),
                                    unselectedIconColor = MutedSlate,
                                    unselectedTextColor = MutedSlate
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                    ) {
                        when (currentTab) {
                            AppDestination.HOME -> HomeScreen(
                                authSession = authSession,
                                recentBuilds = builds,
                                releaseCount = releases.size,
                                onContinueWithGitHub = {
                                    connectSheetInitialTab = if (authSession.relayConfigured) 2 else 1
                                    showConnectSheet = true
                                },
                                onOpenTokenConnect = {
                                    connectSheetInitialTab = 0
                                    showConnectSheet = true
                                },
                                onDisconnectGitHub = { viewModel.disconnectGitHub() },
                                onOpenPromptStudio = {
                                    createInitialMode = 0
                                    currentTab = AppDestination.CREATE
                                },
                                onOpenZipValidator = {
                                    createInitialMode = 1
                                    currentTab = AppDestination.CREATE
                                },
                                onOpenBuildDetail = { id ->
                                    viewModel.selectBuild(id)
                                    currentTab = AppDestination.BUILDS
                                },
                                onOpenBlueprints = { showBlueprints = true }
                            )

                            AppDestination.CREATE -> CreateScreen(
                                initialMode = createInitialMode,
                                promptState = promptState,
                                zipState = zipState,
                                isPushing = isPushing,
                                onGeneratePrompt = { p, n, pkg, min, tgt, variant ->
                                    viewModel.generateFromPrompt(p, n, pkg, min, tgt, variant)
                                },
                                onLoadMinimalTemplate = { n, pkg, min, tgt, variant ->
                                    viewModel.loadMinimalTemplate(n, pkg, min, tgt, variant)
                                },
                                onValidateZip = { uri -> viewModel.validateZipUri(context, uri) },
                                onValidateSampleZip = { slip -> viewModel.validateSampleZip(slip) },
                                onClearZip = { viewModel.clearZipState() },
                                onExportZip = { name, files -> viewModel.exportFilesAsZip(context, name, files) },
                                onPushAndBuild = { name, src, variant, files, tag ->
                                    viewModel.pushProjectAndDispatchBuild(name, src, variant, files, tag)
                                },
                                onInspectFile = { inspectedFile = it }
                            )

                            AppDestination.BUILDS -> BuildsScreen(
                                builds = builds,
                                selectedBuildId = selectedBuildId,
                                stagedFilesByBuildId = stagedFilesByBuildId,
                                isRefreshing = isRefreshing,
                                onRefresh = { viewModel.refreshBuildsAndReleases() },
                                onSelectBuild = { viewModel.selectBuild(it) },
                                onDeleteBuild = { viewModel.deleteBuild(it) },
                                onExportStagedZip = { name, files -> viewModel.exportFilesAsZip(context, name, files) },
                                onGoCreate = { currentTab = AppDestination.CREATE }
                            )

                            AppDestination.RELEASES -> ReleasesScreen(
                                releases = releases,
                                downloads = downloads,
                                canInstallUnknownApps = canInstallUnknownApps,
                                onRequestInstallPermission = {
                                    runCatching { context.startActivity(viewModel.createUnknownSourcesIntent()) }
                                },
                                onStartOrResumeDownload = { asset -> viewModel.downloadReleaseApk(asset) },
                                onPauseDownload = { id -> viewModel.pauseDownload(id) },
                                onInstallApk = { path ->
                                    if (!viewModel.canRequestPackageInstalls()) {
                                        runCatching { context.startActivity(viewModel.createUnknownSourcesIntent()) }
                                    } else {
                                        runCatching { context.startActivity(viewModel.createInstallIntent(path)) }
                                    }
                                },
                                onOpenBlueprints = { showBlueprints = true }
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedFile?.let { file ->
        CodeViewerBottomSheet(file = file, onDismiss = { inspectedFile = null })
    }

    if (showBlueprints) {
        BlueprintsBottomSheet(
            onDismiss = { showBlueprints = false },
            onExportTemplateZip = {
                val files = AndroidProjectTemplates.buildMinimalTemplateFiles()
                viewModel.exportFilesAsZip(context, "ai-build-starter-template", files)
            }
        )
    }

    if (showConnectSheet) {
        GitHubConnectSheet(
            initialTab = connectSheetInitialTab,
            relayConfigured = authSession.relayConfigured,
            defaultClientId = viewModel.defaultGitHubClientId,
            isConnectingToken = isConnectingToken,
            tokenError = tokenAuthError,
            deviceFlowState = deviceFlowState,
            pkcePreview = pkcePreview,
            onConnectToken = { viewModel.connectWithDirectToken(it) },
            onOpenTokenCreationPage = {
                val url = "https://github.com/settings/tokens/new?scopes=repo,workflow&description=AI-BUILD"
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onStartDeviceFlow = { viewModel.startGitHubDeviceFlow(it) },
            onCancelDeviceFlow = { viewModel.cancelDeviceFlow() },
            onOpenVerificationUrl = { url ->
                val safeUrl = if (OAuthPkceHelper.isSafeHttpsUrl(url)) url else "https://github.com/login/device"
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                }
            },
            onStartRelayOAuth = { viewModel.startGitHubOAuthPkce() },
            onOpenBlueprints = { showBlueprints = true },
            onDismiss = {
                viewModel.cancelDeviceFlow()
                showConnectSheet = false
            }
        )
    }
}
