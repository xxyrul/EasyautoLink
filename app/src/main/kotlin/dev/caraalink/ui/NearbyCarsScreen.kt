package dev.caraalink.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.caraalink.R
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.LocalStatusColors
import dev.caraalink.wireless.NearbyDevice
import dev.caraalink.wireless.WirelessLink
import dev.caraalink.wireless.listOrder
import kotlinx.coroutines.delay
import java.net.InetAddress

internal val NEARBY_PERMISSION =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION

/** Pick the car once: a live Wi-Fi Direct scan with pull-to-refresh, remembered car first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyCarsScreen(onBack: () -> Unit, onConnecting: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val colors = MaterialTheme.colorScheme
    val remembered = remember { AppSettings.wirelessCar(context) }
    var granted by remember { mutableStateOf(context.checkSelfPermission(NEARBY_PERMISSION) == PackageManager.PERMISSION_GRANTED) }
    var asks by remember { mutableIntStateOf(0) }
    var wifiOn by remember { mutableStateOf(true) }
    var peers by remember { mutableStateOf(emptyList<NearbyDevice>()) }
    var connecting by remember { mutableStateOf<String?>(null) }
    var scanKey by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asks++
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                granted = context.checkSelfPermission(NEARBY_PERMISSION) == PackageManager.PERMISSION_GRANTED
                wifiOn = context.getSystemService(WifiManager::class.java)?.isWifiEnabled != false
                delay(2_000)
            }
        }
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(NEARBY_PERMISSION) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            delay(800)
            refreshing = false
        }
    }

    if (granted && wifiOn) {
        DisposableEffect(scanKey) {
            val link = WirelessLink(context, DiagnosticLogger(context, "wireless"), object : WirelessLink.Listener {
                override fun onPeers(found: List<NearbyDevice>) {
                    if (connecting == null) peers = listOrder(found, remembered)
                }
                override fun onCarReachable(host: String, local: InetAddress?) {}
                override fun onGroupLost() {}
                override fun onWifiOff() { wifiOn = false }
            })
            link.scan()
            onDispose { link.close() }
        }
    }

    OneUiSubScreen(stringResource(R.string.nearby_title), onBack, scrollable = false) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                peers = emptyList()
                scanKey++
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                when {
                    !granted -> NoticeCard(
                        title = stringResource(R.string.nearby_permission_title),
                        body = stringResource(R.string.nearby_permission_body),
                        button = stringResource(R.string.setup_perm_button),
                    ) {
                        if (asks > 0 && activity?.shouldShowRequestPermissionRationale(NEARBY_PERMISSION) == false) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } else {
                            ask.launch(NEARBY_PERMISSION)
                        }
                    }
                    !wifiOn -> NoticeCard(
                        title = stringResource(R.string.home_wifi_off_title),
                        body = stringResource(R.string.home_wifi_off_body),
                        button = stringResource(R.string.home_wifi_settings),
                        amber = true,
                    ) { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) }
                    else -> {
                        Text(
                            stringResource(R.string.nearby_looking),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        ExpressiveWavyProgressIndicator(progress = null)
                        Spacer(Modifier.height(16.dp))

                        if (peers.isEmpty()) {
                            EmptyCarsCard(onScanAgain = { scanKey++ })
                        } else {
                            peers.forEach { device ->
                                val isRemembered = remembered?.address.equals(device.address, ignoreCase = true)
                                val note = when {
                                    connecting == device.address -> R.string.home_connecting_title
                                    isRemembered -> R.string.nearby_your_car
                                    else -> R.string.nearby_tap
                                }
                                NearbyRow(
                                    device = device,
                                    note = stringResource(note),
                                    isRemembered = isRemembered,
                                    enabled = connecting == null,
                                ) {
                                    connecting = device.address
                                    startWireless(context, device.address, device.name)
                                    onConnecting()
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.nearby_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun NearbyRow(
    device: NearbyDevice,
    note: String,
    isRemembered: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(24.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(if (isRemembered) 1.5.dp else 1.dp, if (isRemembered) colors.primary else status.cardBorder), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIconBadge(
            icon = if (device.isCar) Icons.Rounded.DirectionsCar else Icons.Rounded.Devices,
            tint = if (device.isCar) colors.primary else colors.onSurfaceVariant,
            container = if (device.isCar) colors.primaryContainer else colors.surfaceVariant,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (isRemembered) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colors.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    stringResource(R.string.nearby_your_car),
                    color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun EmptyCarsCard(onScanAgain: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, status.cardBorder), shape)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TintedIconBadge(Icons.Rounded.WifiOff)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.nearby_empty_title), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.nearby_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        ExpressiveQuietLink(stringResource(R.string.nearby_scan_again), onScanAgain)
    }
}

@Composable
private fun NoticeCard(title: String, body: String, button: String, amber: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, status.cardBorder), shape)
            .padding(22.dp),
    ) {
        Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(body, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        if (amber) ExpressiveAmberButton(button, onClick) else ExpressivePrimaryButton(button, onClick)
    }
}
