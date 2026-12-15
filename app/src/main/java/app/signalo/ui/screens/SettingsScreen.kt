package app.signalo.ui.screens

import app.signalo.settings.Settings
import app.signalo.showThirdPartyNotices
import app.signalo.settings.VibrationStyle
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.signalo.BuildConfig
import app.signalo.R
import app.signalo.settings.AppSettings
import app.signalo.settings.BleScanMode
import app.signalo.settings.Palette
import app.signalo.settings.Smoothing
import app.signalo.settings.StartTab
import app.signalo.settings.TextSize
import app.signalo.settings.ThemeMode
import app.signalo.settings.VibrationStrength
import app.signalo.ui.theme.dynamicColorAvailable
import kotlin.math.roundToInt

private const val REPO_URL = "https://github.com/marvinramm/Signalo-Radio-Scanner"

@Composable
fun SettingsScreen(s: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onReset: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    fun set(f: (AppSettings) -> AppSettings) = onChange(f)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }

        item {
            Group(Icons.Outlined.Palette, stringResource(R.string.set_group_appearance)) {
                Label(stringResource(R.string.set_theme))
                Segmented(
                    ThemeMode.entries, s.themeMode, { set { st -> st.copy(themeMode = it) } },
                    listOf(R.string.set_theme_system, R.string.set_theme_light, R.string.set_theme_dark),
                )
                Divider()
                Label(stringResource(R.string.set_palette), stringResource(R.string.set_palette_hint).takeIf { s.dynamicColor && dynamicColorAvailable })
                PalettePicker(s.palette, enabled = !(s.dynamicColor && dynamicColorAvailable)) { p -> set { it.copy(palette = p) } }
                if (dynamicColorAvailable) {
                    Toggle(stringResource(R.string.set_dynamic), stringResource(R.string.set_dynamic_hint), s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } }
                }
                Toggle(stringResource(R.string.set_pure_black), stringResource(R.string.set_pure_black_hint), s.pureBlack) { v -> set { it.copy(pureBlack = v) } }
                Divider()
                SliderSetting(
                    stringResource(R.string.set_corners), "${s.cornerRadius} dp", s.cornerRadius.toFloat(), 0f..32f, 7,
                ) { v -> set { it.copy(cornerRadius = v.roundToInt()) } }
                Label(stringResource(R.string.set_text_size))
                Segmented(
                    TextSize.entries, s.textSize, { set { st -> st.copy(textSize = it) } },
                    listOf(R.string.set_size_small, R.string.set_size_normal, R.string.set_size_large, R.string.set_size_huge),
                )
                Divider()
                Toggle(stringResource(R.string.set_nav_labels), null, s.navLabels) { v -> set { it.copy(navLabels = v) } }
                Label(stringResource(R.string.set_start_tab))
                Segmented(
                    StartTab.entries, s.startTab, { set { st -> st.copy(startTab = it) } },
                    listOf(R.string.tab_short_bluetooth, R.string.tab_short_wifi, R.string.tab_short_cell, R.string.tab_short_gnss, R.string.tab_short_locate),
                )
            }
        }

        item {
            Group(Icons.Outlined.Bluetooth, stringResource(R.string.tab_bluetooth)) {
                Label(stringResource(R.string.set_ble_mode), stringResource(R.string.set_ble_mode_hint))
                Segmented(
                    BleScanMode.entries, s.bleScanMode, { set { st -> st.copy(bleScanMode = it) } },
                    listOf(R.string.set_ble_mode_fast, R.string.set_ble_mode_balanced, R.string.set_ble_mode_saver),
                )
                Toggle(stringResource(R.string.set_ble_classic), stringResource(R.string.set_ble_classic_hint), s.bleClassicOnStart) { v -> set { it.copy(bleClassicOnStart = v) } }
                Toggle(stringResource(R.string.set_tracker_warning), stringResource(R.string.set_tracker_warning_hint), s.trackerWarning) { v -> set { it.copy(trackerWarning = v) } }
                MinRssi(s.bleMinRssi) { v -> set { it.copy(bleMinRssi = v) } }
                ForgetAfter(s.bleForgetMin) { v -> set { it.copy(bleForgetMin = v) } }
                Divider()
                Label(stringResource(R.string.set_distance_model), stringResource(R.string.set_distance_model_hint))
                SliderSetting(
                    stringResource(R.string.set_ble_ref), "${s.bleRefPower} dBm", s.bleRefPower.toFloat(), -80f..-40f, 39,
                ) { v -> set { it.copy(bleRefPower = v.roundToInt()) } }
                PathLoss(s.blePathLoss) { v -> set { it.copy(blePathLoss = v) } }
            }
        }

        item {
            Group(Icons.Outlined.Wifi, stringResource(R.string.tab_wifi)) {
                Toggle(stringResource(R.string.set_wifi_fast), stringResource(R.string.set_wifi_fast_hint), s.wifiFastOnStart) { v -> set { it.copy(wifiFastOnStart = v) } }
                MinRssi(s.wifiMinRssi) { v -> set { it.copy(wifiMinRssi = v) } }
                ForgetAfter(s.wifiForgetMin) { v -> set { it.copy(wifiForgetMin = v) } }
                Divider()
                Label(stringResource(R.string.set_distance_model), stringResource(R.string.set_distance_model_hint))
                SliderSetting(
                    stringResource(R.string.set_wifi_tx), "${s.wifiTxPower} dBm", s.wifiTxPower.toFloat(), 10f..30f, 19,
                ) { v -> set { it.copy(wifiTxPower = v.roundToInt()) } }
                PathLoss(s.wifiPathLoss) { v -> set { it.copy(wifiPathLoss = v) } }
            }
        }

        item {
            Group(Icons.Outlined.CellTower, stringResource(R.string.tab_cell)) {
                SliderSetting(
                    stringResource(R.string.set_cell_refresh), "${s.cellRefreshSec} s", s.cellRefreshSec.toFloat(), 1f..10f, 8,
                ) { v -> set { it.copy(cellRefreshSec = v.roundToInt()) } }
            }
        }

        item {
            Group(Icons.Outlined.Explore, stringResource(R.string.tab_locate)) {
                Label(stringResource(R.string.set_smoothing), stringResource(R.string.set_smoothing_hint))
                Segmented(
                    Smoothing.entries, s.smoothing, { set { st -> st.copy(smoothing = it) } },
                    listOf(R.string.set_smoothing_low, R.string.set_smoothing_medium, R.string.set_smoothing_high),
                )
                SliderSetting(
                    stringResource(R.string.set_geiger_volume),
                    if (s.geigerVolume == 0) stringResource(R.string.set_off) else "${s.geigerVolume} %",
                    s.geigerVolume.toFloat(), 0f..100f, 9,
                ) { v -> set { it.copy(geigerVolume = v.roundToInt()) } }
                Divider()
                Toggle(stringResource(R.string.set_vibrate), stringResource(R.string.set_vibrate_hint), s.vibrate) { v -> set { it.copy(vibrate = v) } }
                Label(stringResource(R.string.set_vib_style), stringResource(R.string.set_vib_style_hint))
                Segmented(
                    VibrationStyle.entries, s.vibrationStyle, { set { st -> st.copy(vibrationStyle = it) } },
                    listOf(R.string.set_vib_precision, R.string.set_vib_wave, R.string.set_vib_pulses),
                )
                Label(stringResource(R.string.set_vib_strength))
                Segmented(
                    VibrationStrength.entries, s.vibrationStrength, { set { st -> st.copy(vibrationStrength = it) } },
                    listOf(R.string.set_vib_light, R.string.set_vib_medium, R.string.set_vib_strong),
                )
                Toggle(stringResource(R.string.set_vib_peak), stringResource(R.string.set_vib_peak_hint), s.vibratePeak) { v -> set { it.copy(vibratePeak = v) } }
                Toggle(stringResource(R.string.set_vib_aim), stringResource(R.string.set_vib_aim_hint), s.vibrateAim) { v -> set { it.copy(vibrateAim = v) } }
                Divider()
                Toggle(stringResource(R.string.set_keep_screen), stringResource(R.string.set_keep_screen_hint), s.keepScreenOn) { v -> set { it.copy(keepScreenOn = v) } }
            }
        }

        item {
            Group(Icons.Outlined.Tune, stringResource(R.string.set_group_general)) {
                Label(stringResource(R.string.set_units))
                Segmented(
                    listOf(false, true), s.imperial, { set { st -> st.copy(imperial = it) } },
                    listOf(R.string.set_units_metric, R.string.set_units_imperial),
                )
                Label(stringResource(R.string.set_csv), stringResource(R.string.set_csv_hint))
                Segmented(
                    listOf(false, true), s.csvComma, { set { st -> st.copy(csvComma = it) } },
                    listOf(R.string.set_csv_semicolon, R.string.set_csv_comma),
                )
                Divider()
                OutlinedButton(onClick = { confirmReset = true }) {
                    Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.set_reset))
                }
            }
        }

        item {
            Group(Icons.Outlined.Info, stringResource(R.string.set_group_about)) {
                Text("Signalo ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.set_about_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { Settings.setOnboardingDone(false) }) { Text(stringResource(R.string.set_show_intro)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { open(context, REPO_URL) }) { Text(stringResource(R.string.set_source)) }
                    TextButton(onClick = { open(context, "$REPO_URL/blob/main/LICENSE.md") }) { Text(stringResource(R.string.set_license)) }
                }
                TextButton(onClick = { showThirdPartyNotices(context) }) { Text(stringResource(R.string.open_source_licenses)) }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.set_reset)) },
            text = { Text(stringResource(R.string.set_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onReset()
                }) { Text(stringResource(R.string.set_reset_action)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

private fun open(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: android.content.ActivityNotFoundException) {
    }
}

@Composable
private fun Group(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

@Composable
private fun Label(title: String, hint: String? = null) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Toggle(title: String, hint: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onChange(!value) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { Label(title, hint) }
        Spacer(Modifier.width(12.dp))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Segmented(options: List<T>, selected: T, onSelect: (T) -> Unit, labels: List<Int>) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, o ->
            SegmentedButton(
                selected = o == selected,
                onClick = { onSelect(o) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
            ) { Text(stringResource(labels[i]), maxLines = 1, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun SliderSetting(title: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = current, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@Composable
private fun MinRssi(value: Int, onChange: (Int) -> Unit) {
    SliderSetting(
        stringResource(R.string.set_min_rssi),
        if (value <= -110) stringResource(R.string.set_all) else "≥ $value dBm",
        value.toFloat(), -110f..-50f, 11,
    ) { onChange(it.roundToInt()) }
}

private val forgetSteps = listOf(1, 3, 5, 10, 30, 60)

@Composable
private fun ForgetAfter(value: Int, onChange: (Int) -> Unit) {
    val idx = forgetSteps.indexOf(value).takeIf { it >= 0 } ?: 2
    SliderSetting(
        stringResource(R.string.set_forget), "$value min", idx.toFloat(), 0f..(forgetSteps.size - 1).toFloat(), forgetSteps.size - 2,
    ) { onChange(forgetSteps[it.roundToInt()]) }
}

@Composable
private fun PathLoss(value: Double, onChange: (Double) -> Unit) {
    SliderSetting(
        stringResource(R.string.set_path_loss), "n = %.1f".format(value), value.toFloat(), 1.6f..4.0f, 23,
    ) { onChange((it * 10).roundToInt() / 10.0) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PalettePicker(selected: Palette, enabled: Boolean, onSelect: (Palette) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Palette.entries.forEach { p ->
            val isSel = p == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(p.secondary), Color(p.primary), Color(p.tertiary))))
                        .border(
                            if (isSel) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(0.dp, Color.Transparent),
                            CircleShape,
                        )
                        .clickable(enabled = enabled) { onSelect(p) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSel) Icon(Icons.Filled.Check, null, tint = Color.White)
                }
                Text(
                    stringResource(paletteName(p)), style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private fun paletteName(p: Palette) = when (p) {
    Palette.SIGNALO -> R.string.palette_signalo
    Palette.OCEAN -> R.string.palette_ocean
    Palette.FOREST -> R.string.palette_forest
    Palette.SUNSET -> R.string.palette_sunset
    Palette.ROSE -> R.string.palette_rose
    Palette.GRAPHITE -> R.string.palette_graphite
}
