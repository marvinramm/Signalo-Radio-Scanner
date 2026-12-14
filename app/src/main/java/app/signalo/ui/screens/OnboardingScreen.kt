package app.signalo.ui.screens

import android.Manifest
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.signalo.R
import app.signalo.ui.SectionTitle
import app.signalo.ui.Good

/** What the first-start introduction shows and can do. */
class OnboardingState(
    val missing: List<String>,
    val locationOn: Boolean,
    val bluetoothOn: Boolean,
    /** Wi-Fi scan throttling: true = on, false = off, null = unknown. */
    val wifiThrottle: Boolean?,
    val rttSupported: Boolean,
)

class OnboardingActions(
    val allow: () -> Unit = {},
    val openLocation: () -> Unit = {},
    val openBluetooth: () -> Unit = {},
    val openDeveloperOptions: () -> Unit = {},
    val done: () -> Unit = {},
)

/** First-start introduction: required permissions, what else helps, and how to make Wi-Fi scans faster. */
@Composable
fun OnboardingContent(s: OnboardingState, a: OnboardingActions) {
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(24.dp))) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.onb_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.onb_subtitle), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { SectionTitle(stringResource(R.string.onb_required)) }
        item {
            val loc = s.missing.none { it == Manifest.permission.ACCESS_FINE_LOCATION }
            val bt = s.missing.none { it == Manifest.permission.BLUETOOTH_SCAN || it == Manifest.permission.BLUETOOTH_CONNECT }
            val wifi = s.missing.none { it == Manifest.permission.NEARBY_WIFI_DEVICES }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Item(Icons.Filled.LocationOn, R.string.onb_perm_location, R.string.onb_perm_location_why, loc)
                    Item(Icons.Filled.Bluetooth, R.string.onb_perm_nearby, R.string.onb_perm_nearby_why, bt)
                    Item(Icons.Filled.Wifi, R.string.onb_perm_wifi, R.string.onb_perm_wifi_why, wifi)
                    if (s.missing.isNotEmpty()) {
                        Button(onClick = a.allow, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_allow)) }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.onb_recommended)) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Item(Icons.Filled.NearMe, R.string.onb_location_on, R.string.onb_location_on_why, s.locationOn) {
                        TextButton(onClick = a.openLocation) { Text(stringResource(R.string.action_settings)) }
                    }
                    Item(Icons.Filled.Bluetooth, R.string.onb_bt_on, R.string.onb_bt_on_why, s.bluetoothOn) {
                        TextButton(onClick = a.openBluetooth) { Text(stringResource(R.string.action_settings)) }
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.onb_faster_wifi)) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.onb_wifi_auto), style = MaterialTheme.typography.bodyMedium)
                    if (s.rttSupported) {
                        Text(stringResource(R.string.onb_wifi_rtt), style = MaterialTheme.typography.bodySmall, color = Good)
                    }
                    Item(
                        Icons.Filled.DeveloperMode, R.string.onb_throttle, R.string.onb_throttle_why,
                        ok = s.wifiThrottle == false,
                    ) {
                        TextButton(onClick = a.openDeveloperOptions) { Text(stringResource(R.string.action_settings)) }
                    }
                    Text(
                        stringResource(R.string.onb_throttle_steps), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Button(onClick = a.done, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.onb_start), style = MaterialTheme.typography.titleMedium)
            }
            if (s.missing.isNotEmpty()) {
                Text(
                    stringResource(R.string.onb_later), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Item(
    icon: ImageVector,
    title: Int,
    why: Int,
    ok: Boolean,
    action: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok) {
            Icon(Icons.Filled.CheckCircle, null, tint = Good, modifier = Modifier.size(24.dp))
        } else {
            action?.invoke()
        }
    }
}
