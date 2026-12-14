package app.signalo.ui

import app.signalo.ui.screens.OnboardingState
import app.signalo.ui.screens.OnboardingContent
import app.signalo.ui.screens.OnboardingActions
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.locator.LocatorTarget
import app.signalo.ui.screens.BleScreen
import app.signalo.ui.screens.CellScreen
import app.signalo.ui.screens.GnssScreen
import app.signalo.ui.screens.LocatorScreen
import app.signalo.ui.screens.SettingsScreen
import app.signalo.ui.screens.WifiScreen
import app.signalo.settings.Settings as AppPrefs

enum class Tab(val label: Int, val icon: ImageVector) {
    BLE(R.string.tab_bluetooth, Icons.Filled.Bluetooth),
    WIFI(R.string.tab_wifi, Icons.Filled.Wifi),
    CELL(R.string.tab_cell, Icons.Filled.CellTower),
    GNSS(R.string.tab_gnss, Icons.Filled.SatelliteAlt),
    LOCATE(R.string.tab_locate, Icons.Filled.Explore),
}

object Perms {
    fun required(): List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }

    fun missing(context: Context): List<String> =
        required().filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
}

@Composable
fun SignaloRoot(container: AppContainer) {
    val context = LocalContext.current
    val settings by AppPrefs.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.entries[AppPrefs.current.startTab.ordinal]) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var missing by remember { mutableStateOf(Perms.missing(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var btOn by remember { mutableStateOf(true) }
    var locationOn by remember { mutableStateOf(true) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        missing = Perms.missing(context)
    }
    val onboardingDone by AppPrefs.onboardingDone.collectAsStateWithLifecycle()
    LaunchedEffect(onboardingDone) {
        // The introduction asks for the permissions itself; without it (it was completed earlier) ask once directly.
        if (onboardingDone && missing.isNotEmpty() && !asked) {
            asked = true
            launcher.launch(missing.toTypedArray())
        }
    }
    LifecycleResumeEffect(Unit) {
        missing = Perms.missing(context)
        btOn = container.ble.isBluetoothEnabled
        locationOn = container.gnss.isLocationEnabled
        onPauseOrDispose { }
    }
    val granted = missing.isEmpty()
    val onLocate: (LocatorTarget) -> Unit = {
        container.locator.setTarget(it)
        tab = Tab.LOCATE
    }

    if (!onboardingDone) {
        Scaffold { padding ->
            Box(Modifier.padding(padding)) {
                OnboardingContent(
                    OnboardingState(missing, locationOn, btOn, container.wifi.scanThrottleEnabled, container.wifi.rttSupported),
                    OnboardingActions(
                        allow = {
                            if (asked && missing.isNotEmpty()) {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                )
                            } else {
                                asked = true
                                launcher.launch(missing.toTypedArray())
                            }
                        },
                        openLocation = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                        openBluetooth = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                        openDeveloperOptions = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                            } catch (_: android.content.ActivityNotFoundException) {
                                // Developer options are not unlocked yet: open "About phone", where they are unlocked.
                                context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                            }
                        },
                        done = {
                            AppPrefs.setOnboardingDone(true)
                            showSettings = false
                        },
                    ),
                )
            }
        }
        return
    }

    BackHandler(showSettings) { showSettings = false }
    AnimatedContent(
        showSettings,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
            } else {
                fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            }
        },
        label = "settings",
    ) { show ->
        if (show) {
            Scaffold { padding ->
                Box(Modifier.padding(padding)) {
                    SettingsScreen(settings, { AppPrefs.update(it) }, { AppPrefs.reset() }) { showSettings = false }
                }
            }
        } else {
            CompositionLocalProvider(LocalOpenSettings provides { showSettings = true }) {
                SignaloFrame(tab, { tab = it }, navLabels = settings.navLabels, banner = {
                    if (!granted) {
                        Box(Modifier.padding(12.dp)) {
                            MessageCard(
                                stringResource(R.string.permissions_missing), Bad, warning = true,
                                action = stringResource(R.string.action_allow),
                                onAction = {
                                    if (asked) {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                        )
                                    } else {
                                        asked = true
                                        launcher.launch(missing.toTypedArray())
                                    }
                                },
                            )
                        }
                    } else if (!locationOn && tab != Tab.BLE) {
                        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                            MessageCard(
                                stringResource(R.string.location_off), Weak, warning = true,
                                action = stringResource(R.string.action_settings),
                                onAction = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                            )
                        }
                    } else if (!btOn && tab == Tab.BLE) {
                        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                            MessageCard(
                                stringResource(R.string.problem_bluetooth_off), Weak, warning = true,
                                action = stringResource(R.string.action_settings),
                                onAction = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                            )
                        }
                    }
                }) {
                    when (tab) {
                        Tab.BLE -> BleScreen(container, granted, onLocate)
                        Tab.WIFI -> WifiScreen(container, granted, onLocate)
                        Tab.CELL -> CellScreen(container, granted, onLocate)
                        Tab.GNSS -> GnssScreen(container, granted)
                        Tab.LOCATE -> LocatorScreen(container, granted)
                    }
                }
            }
        }
    }
}

/** Bottom navigation, an optional hint banner and the content of the selected tab. */
@Composable
fun SignaloFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    navLabels: Boolean = true,
    banner: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { onTab(t) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        alwaysShowLabel = navLabels,
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            banner()
            Box(Modifier.weight(1f)) { content() }
        }
    }
}
