package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.PeripheralType
import com.example.ui.screens.AppearanceScreen
import com.example.ui.screens.DeviceSettingsScreen
import com.example.ui.screens.DisplayScreen
import com.example.ui.screens.EthernetScreen
import com.example.ui.screens.HubScreen
import com.example.ui.screens.KeyboardScreen
import com.example.ui.screens.MouseScreen
import com.example.ui.screens.PlayStationScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.screens.UsbSetupScreen
import com.example.ui.screens.WebcamScreen
import com.example.ui.screens.XboxScreen
import com.example.ui.theme.UsbHubTheme
import com.example.updater.UpdateNotificationHelper
import com.example.viewmodel.UsbHubViewModel

private sealed interface AppDestination {
    data object Hub : AppDestination
    data object Setup : AppDestination
    data object Appearance : AppDestination
    data object Updates : AppDestination
    data class Controller(val type: PeripheralType) : AppDestination
    data class Settings(val type: PeripheralType) : AppDestination
}

private enum class TopTab(val labelAr: String, val icon: ImageVector) {
    DEVICES("الأجهزة", Icons.Rounded.GridView),
    CONTROLLERS("التحكم", Icons.Rounded.SportsEsports),
    MEDIA_NET("الشاشة والشبكة", Icons.Rounded.CastConnected),
    SETUP("الربط", Icons.Rounded.Usb),
}

class MainActivity : ComponentActivity() {
    private val viewModel: UsbHubViewModel by viewModels()
    private val openUpdatesSignal = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleLaunchIntent(intent)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val openUpdates by openUpdatesSignal
            UsbHubTheme(appearance = state.appearance) {
                UsbHubApp(
                    viewModel = viewModel,
                    openUpdatesRequest = openUpdates,
                    onConsumeOpenUpdates = { openUpdatesSignal.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATES, false) == true) {
            openUpdatesSignal.value = true
            intent.removeExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATES)
        }
    }
}

@Composable
private fun UsbHubApp(
    viewModel: UsbHubViewModel,
    openUpdatesRequest: Boolean,
    onConsumeOpenUpdates: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val displayFrame by viewModel.displayFrame.collectAsStateWithLifecycle()
    val displayBitrate by viewModel.displayBitrateMbps.collectAsStateWithLifecycle()
    val displaySize by viewModel.displayFrameSize.collectAsStateWithLifecycle()
    val installerRunning by viewModel.installerRunning.collectAsStateWithLifecycle()
    val installerDownloads by viewModel.installerDownloads.collectAsStateWithLifecycle()
    val updateConfig by viewModel.updateConfig.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val hasUnseenUpdate by viewModel.hasUnseenUpdate.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var destination by remember { mutableStateOf<AppDestination>(AppDestination.Hub) }
    var activeTab by remember { mutableStateOf(TopTab.DEVICES) }

    LaunchedEffect(openUpdatesRequest) {
        if (openUpdatesRequest) {
            destination = AppDestination.Updates
            onConsumeOpenUpdates()
        }
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    // Back handling for secondary screens
    BackHandler(enabled = destination !is AppDestination.Hub) {
        destination = when (val cur = destination) {
            is AppDestination.Settings -> AppDestination.Controller(cur.type)
            is AppDestination.Controller -> AppDestination.Hub
            AppDestination.Appearance -> AppDestination.Hub
            AppDestination.Updates -> AppDestination.Hub
            is AppDestination.Setup -> {
                activeTab = TopTab.DEVICES
                AppDestination.Hub
            }
            AppDestination.Hub -> AppDestination.Hub
        }
    }

    fun navigateToTab(tab: TopTab) {
        activeTab = tab
        destination = when (tab) {
            TopTab.DEVICES -> AppDestination.Hub
            TopTab.CONTROLLERS -> AppDestination.Controller(
                if (state.activePeripheral in listOf(
                        PeripheralType.MOUSE,
                        PeripheralType.KEYBOARD,
                        PeripheralType.PLAYSTATION,
                        PeripheralType.XBOX,
                    )
                ) state.activePeripheral else PeripheralType.PLAYSTATION
            )
            TopTab.MEDIA_NET -> AppDestination.Controller(
                if (state.activePeripheral in listOf(
                        PeripheralType.DISPLAY,
                        PeripheralType.WEBCAM,
                        PeripheralType.ETHERNET,
                    )
                ) state.activePeripheral else PeripheralType.DISPLAY
            )
            TopTab.SETUP -> AppDestination.Setup
        }
    }

    fun openPeripheral(type: PeripheralType) {
        viewModel.selectPeripheral(type)
        activeTab = when (type) {
            PeripheralType.MOUSE, PeripheralType.KEYBOARD,
            PeripheralType.PLAYSTATION, PeripheralType.XBOX -> TopTab.CONTROLLERS
            PeripheralType.DISPLAY, PeripheralType.WEBCAM,
            PeripheralType.ETHERNET -> TopTab.MEDIA_NET
        }
        destination = AppDestination.Controller(type)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 680.dp
        val isFullScreenGamepad = (destination as? AppDestination.Controller)?.type in listOf(
            PeripheralType.PLAYSTATION,
            PeripheralType.XBOX,
        )
        val curType = (destination as? AppDestination.Controller)?.type
        val isEdgeToEdgeWhiteGamepad =
            (curType == PeripheralType.PLAYSTATION && state.playStationSettings.visualSkin == "DualSense الأبيض") ||
                (curType == PeripheralType.XBOX && state.xboxSettings.visualSkin == "Xbox الأبيض")
        val showChrome = destination !is AppDestination.Settings &&
            destination !is AppDestination.Appearance &&
            destination !is AppDestination.Updates &&
            !isFullScreenGamepad
        val showBottomNav = !isWide && showChrome

        Scaffold(
            contentWindowInsets = if (isEdgeToEdgeWhiteGamepad) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomNav) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        TopTab.entries.forEach { tab ->
                            val selected = activeTab == tab && destination !is AppDestination.Settings
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                label = { Text(tab.labelAr) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isWide && showChrome) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        TopTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { navigateToTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.labelAr) },
                                label = { Text(tab.labelAr) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (val cur = destination) {
                        AppDestination.Hub -> HubScreen(
                            state = state,
                            isWideScreen = isWide,
                            onOpenPeripheral = ::openPeripheral,
                            onOpenSettings = { t ->
                                viewModel.selectPeripheral(t)
                                destination = AppDestination.Settings(t)
                            },
                            onSelectTransport = viewModel::setTransportMode,
                            onRefresh = viewModel::refreshHardware,
                            onOpenAppearance = { destination = AppDestination.Appearance },
                            onOpenUpdates = { destination = AppDestination.Updates },
                            hasUnseenUpdate = hasUnseenUpdate,
                            onOpenSetup = { navigateToTab(TopTab.SETUP) },
                        )

                        AppDestination.Appearance -> AppearanceScreen(
                            appearance = state.appearance,
                            onSelectPreset = viewModel::setThemePreset,
                            onUpdateAppearance = viewModel::updateAppearance,
                            onResetToThemeDefaults = viewModel::resetAppearanceToThemeDefaults,
                            onBack = { destination = AppDestination.Hub },
                        )

                        AppDestination.Updates -> UpdatesScreen(
                            config = updateConfig,
                            updateState = updateState,
                            onCheckForUpdates = viewModel::checkForUpdates,
                            onDownloadUpdate = viewModel::downloadAppUpdate,
                            onInstallUpdate = viewModel::installAppUpdate,
                            onSaveRepository = viewModel::saveUpdateRepository,
                            onToggleAutoCheck = viewModel::setUpdateAutoCheck,
                            onTogglePreReleases = viewModel::setUpdatePreReleases,
                            onOpenNotificationSettings = viewModel::openNotificationSettings,
                            onMarkViewed = viewModel::markUpdatesViewed,
                            onBack = { destination = AppDestination.Hub },
                        )

                        AppDestination.Setup -> UsbSetupScreen(
                            state = state,
                            installerRunning = installerRunning,
                            installerDownloads = installerDownloads,
                            onToggleInstaller = viewModel::toggleInstallerServer,
                            onSelectTransport = viewModel::setTransportMode,
                            onRestartBridge = viewModel::restartHidBridge,
                            onClearLogs = viewModel::clearLogs,
                            onNotify = viewModel::notifyToast,
                            onOpenUpdates = { destination = AppDestination.Updates },
                            hasUnseenUpdate = hasUnseenUpdate,
                        )

                        is AppDestination.Settings -> DeviceSettingsScreen(
                            type = cur.type,
                            state = state,
                            onSave = { s, name -> viewModel.saveSettings(cur.type, s, name) },
                            onActivateProfile = { id -> viewModel.activateProfile(cur.type, id) },
                            onDeleteProfile = { id -> viewModel.deleteProfile(cur.type, id) },
                            onReset = { viewModel.resetSettings(cur.type) },
                            onBack = { destination = AppDestination.Controller(cur.type) },
                        )

                        is AppDestination.Controller -> when (cur.type) {
                            PeripheralType.MOUSE -> MouseScreen(
                                settings = state.mouseSettings,
                                connectionState = state.connectionState,
                                lastPacketHex = state.lastPacketHex,
                                gyroEngine = viewModel.gyroEngine,
                                onSendMouse = viewModel::sendMouse,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.MOUSE) },
                            )

                            PeripheralType.KEYBOARD -> KeyboardScreen(
                                settings = state.keyboardSettings,
                                connectionState = state.connectionState,
                                macros = state.macrosFor(PeripheralType.KEYBOARD),
                                onSendKey = viewModel::sendKey,
                                onSendCombo = viewModel::sendKeyCombo,
                                onSendText = viewModel::sendText,
                                onAddMacro = { lbl, combo -> viewModel.addMacro(PeripheralType.KEYBOARD, lbl, combo) },
                                onDeleteMacro = viewModel::deleteMacro,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.KEYBOARD) },
                            )

                            PeripheralType.PLAYSTATION -> PlayStationScreen(
                                settings = state.playStationSettings,
                                connectionState = state.connectionState,
                                gyroEngine = viewModel.gyroEngine,
                                onSendPlayStation = viewModel::sendPlayStation,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.PLAYSTATION) },
                                onSkinChanged = { skin ->
                                    viewModel.saveSettings(
                                        PeripheralType.PLAYSTATION,
                                        state.playStationSettings.copy(visualSkin = skin),
                                    )
                                },
                            )

                            PeripheralType.XBOX -> XboxScreen(
                                settings = state.xboxSettings,
                                connectionState = state.connectionState,
                                paddles = state.macrosFor(PeripheralType.XBOX),
                                onSendXbox = viewModel::sendXbox,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.XBOX) },
                                onSkinChanged = { skin ->
                                    viewModel.saveSettings(
                                        PeripheralType.XBOX,
                                        state.xboxSettings.copy(visualSkin = skin),
                                    )
                                },
                            )

                            PeripheralType.DISPLAY -> DisplayScreen(
                                settings = state.displaySettings,
                                connectionState = state.connectionState,
                                serverRunning = state.displayServerRunning,
                                liveFps = state.displayFps,
                                liveBitrateMbps = displayBitrate,
                                liveFrameSize = displaySize,
                                frameBitmap = displayFrame,
                                onToggleReceiver = viewModel::toggleDisplayReceiver,
                                onSendTouch = viewModel::sendDisplayTouch,
                                onSyncConfig = viewModel::sendDisplayConfig,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.DISPLAY) },
                            )

                            PeripheralType.WEBCAM -> WebcamScreen(
                                settings = state.webcamSettings,
                                connectionState = state.connectionState,
                                serverRunning = state.webcamServerRunning,
                                viewerCount = state.webcamViewerCount,
                                framesStreamed = state.webcamFramesStreamed,
                                onToggleServer = viewModel::toggleWebcamServer,
                                onPushFrame = viewModel::pushWebcamFrame,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.WEBCAM) },
                            )

                            PeripheralType.ETHERNET -> EthernetScreen(
                                settings = state.ethernetSettings,
                                telemetry = state.ethernetTelemetry,
                                connectionState = state.connectionState,
                                onRunPing = viewModel::runPingCheck,
                                onBack = { navigateToTab(TopTab.DEVICES) },
                                onOpenSettings = { destination = AppDestination.Settings(PeripheralType.ETHERNET) },
                            )
                        }
                    }
                }
            }
        }
    }
}
