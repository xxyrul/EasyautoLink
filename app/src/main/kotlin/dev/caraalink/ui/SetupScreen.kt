package dev.caraalink.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.caraalink.R
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.aa.HeadUnitAutoStarter
import dev.caraalink.settings.AppSettings
import dev.caraalink.shizuku.RootStatus
import dev.caraalink.shizuku.ShizukuClient
import dev.caraalink.shizuku.ShizukuStatus
import dev.caraalink.ui.theme.ExpressiveMotion
import dev.caraalink.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun locationAndWifiGranted(context: Context): Boolean {
    val hasLoc = context.granted(Manifest.permission.ACCESS_COARSE_LOCATION) ||
        context.granted(Manifest.permission.ACCESS_FINE_LOCATION)
    val hasNearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.granted(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
        true
    }
    return hasLoc && hasNearby
}

private fun bluetoothGranted(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.granted(Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        true
    }

fun permissionsGranted(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (context.granted(Manifest.permission.ACCESS_COARSE_LOCATION) || context.granted(Manifest.permission.ACCESS_FINE_LOCATION)) &&
        context.granted(Manifest.permission.RECORD_AUDIO)

private fun missingRequiredPermissions(context: Context): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !NotificationManagerCompat.from(context).areNotificationsEnabled()
    ) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !context.granted(Manifest.permission.NEARBY_WIFI_DEVICES)
    ) {
        add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }
    if (!context.granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
        !context.granted(Manifest.permission.ACCESS_COARSE_LOCATION)
    ) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    if (!context.granted(Manifest.permission.RECORD_AUDIO)) {
        add(Manifest.permission.RECORD_AUDIO)
    }
}.toTypedArray()

private fun progress(context: Context, serverRunning: Boolean) = SetupProgress(
    permissionsGranted = permissionsGranted(context),
    devModeConfirmed = AppSettings.devModeConfirmed(context),
    serverRunning = serverRunning,
    carConnectedOnce = AppSettings.carConnectedOnce(context),
)

@Composable
fun SetupScreen(
    onDone: () -> Unit,
    onOpenNearby: () -> Unit,
    btCarName: String? = null,
    onPickBtCar: (() -> Unit)? = null,
    batteryRestricted: Boolean = false,
    onOpenBatterySettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    var step by remember { mutableIntStateOf(progress(context, serverRunning = false).currentStep()) }
    var permTick by remember { mutableIntStateOf(0) }
    var requestedBatch by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val shizukuStatus by ShizukuClient.status.collectAsState()
    val rootStatus by ShizukuClient.rootStatus.collectAsState()

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ShizukuClient.refreshStatus(context)
            permTick++
            while (true) {
                val running = withContext(Dispatchers.IO) { AndroidAutoServer.isRunning() }
                step = progress(context, running).currentStep()
                if (step == 5) {
                    AppSettings.setSetupComplete(context, true)
                    onDone()
                    return@repeatOnLifecycle
                }
                delay(2_000)
            }
        }
    }

    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permTick++
    }

    // Re-read live permission states whenever permTick increments.
    val notifOk = remember(permTick) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val locWifiOk = remember(permTick) { locationAndWifiGranted(context) }
    val micOk = remember(permTick) { context.granted(Manifest.permission.RECORD_AUDIO) }
    val btOk = remember(permTick) { bluetoothGranted(context) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBackdrop(status.idleGlow)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        BrandBar()
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.displaySmall, color = colors.onBackground)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.setup_subtitle), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))

            val progressFraction = ((step - 1).coerceIn(0, 4)) / 4f
            ExpressiveWavyProgressIndicator(progress = progressFraction)
            Spacer(Modifier.height(20.dp))

            StepCard(1, step, R.string.setup_perm_title, R.string.setup_perm_body) {
                Column(Modifier.fillMaxWidth()) {
                    PermissionExplainRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.setup_perm_notif_title),
                        reason = stringResource(R.string.setup_perm_notif_desc),
                        granted = notifOk,
                        optional = false,
                        onAllow = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            } else {
                                openAppSettings(context)
                            }
                        },
                    )
                    HorizontalDivider(color = status.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                    PermissionExplainRow(
                        icon = Icons.Rounded.LocationOn,
                        title = stringResource(R.string.setup_perm_wifi_loc_title),
                        reason = stringResource(R.string.setup_perm_wifi_loc_desc),
                        granted = locWifiOk,
                        optional = false,
                        onAllow = {
                            val req = buildList {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.NEARBY_WIFI_DEVICES)
                                }
                                add(Manifest.permission.ACCESS_FINE_LOCATION)
                                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }.toTypedArray()
                            askPermissions.launch(req)
                        },
                    )
                    HorizontalDivider(color = status.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                    PermissionExplainRow(
                        icon = Icons.Rounded.Mic,
                        title = stringResource(R.string.setup_perm_mic_title),
                        reason = stringResource(R.string.setup_perm_mic_desc),
                        granted = micOk,
                        optional = false,
                        onAllow = { askPermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = status.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                        PermissionExplainRow(
                            icon = Icons.Rounded.Bluetooth,
                            title = stringResource(R.string.setup_perm_bt_title),
                            reason = stringResource(R.string.setup_perm_bt_desc),
                            granted = btOk,
                            optional = true,
                            onAllow = { askPermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) },
                        )
                    }

                    // Show Shizuku only when Shizuku is running on this phone (never clutters stock phones).
                    val shizukuRunning = shizukuStatus in setOf(
                        ShizukuStatus.PERMISSION_REQUIRED,
                        ShizukuStatus.READY_SHELL,
                        ShizukuStatus.READY_ROOT,
                    )
                    if (shizukuRunning) {
                        HorizontalDivider(color = status.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                        PermissionExplainRow(
                            icon = Icons.Rounded.Terminal,
                            title = stringResource(R.string.setup_perm_shizuku_title),
                            reason = stringResource(R.string.setup_perm_shizuku_desc),
                            granted = shizukuStatus == ShizukuStatus.READY_SHELL || shizukuStatus == ShizukuStatus.READY_ROOT,
                            optional = true,
                            onAllow = { ShizukuClient.requestPermission() },
                        )
                    } else if (rootStatus != RootStatus.UNAVAILABLE) {
                        // Show Root only when `su` is detected on this phone.
                        HorizontalDivider(color = status.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                        PermissionExplainRow(
                            icon = Icons.Rounded.Terminal,
                            title = stringResource(R.string.setup_perm_root_title),
                            reason = stringResource(R.string.setup_perm_root_desc),
                            granted = rootStatus == RootStatus.GRANTED,
                            optional = true,
                            onAllow = {
                                scope.launch {
                                    val next = withContext(Dispatchers.IO) { ShizukuClient.requestOrVerifyRootAccess() }
                                    if (next == RootStatus.GRANTED) {
                                        AppSettings.setRootAutoStartAuthorized(context, true)
                                        AppSettings.setRootDirectStartEnabled(context, true)
                                    }
                                    val msg = if (next == RootStatus.GRANTED) {
                                        "Root access granted"
                                    } else {
                                        "Grant EasyautoLink in Magisk / KernelSU / APatch Manager"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    val missing = missingRequiredPermissions(context)
                    ExpressivePrimaryButton(
                        text = stringResource(R.string.setup_perm_allow_required),
                        onClick = {
                            if (missing.isEmpty() || requestedBatch) {
                                openAppSettings(context)
                            } else {
                                requestedBatch = true
                                askPermissions.launch(missing)
                            }
                        },
                    )
                    if (requestedBatch) {
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            ExpressiveQuietLink(
                                text = stringResource(R.string.setup_perm_open_settings),
                                onClick = { openAppSettings(context) },
                            )
                        }
                    }
                }
            }
            StepCard(2, step, R.string.setup_dev_title, R.string.setup_dev_body) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ExpressivePrimaryButton(
                        stringResource(R.string.open_aa),
                        { AndroidAutoServer.openSettings(context) },
                    )
                    Spacer(Modifier.height(4.dp))
                    ExpressiveQuietLink(
                        text = stringResource(R.string.setup_dev_done),
                        onClick = {
                            AppSettings.setDevModeConfirmed(context, true)
                            step = 3
                        },
                    )
                }
            }
            StepCard(3, step, R.string.setup_server_title, R.string.setup_server_body) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MenuHint(stringResource(R.string.menu_start_server))
                    Spacer(Modifier.height(14.dp))
                    ExpressivePrimaryButton(stringResource(R.string.open_aa), {
                        if (AppSettings.headUnitStartMode(context) != AppSettings.HeadUnitStartMode.MANUAL) {
                            Thread({
                                HeadUnitAutoStarter.ensureServerRunning(
                                    context,
                                    HeadUnitAutoStarter.Trigger.MANUAL,
                                )
                            }, "SetupAutoStart").start()
                        } else {
                            AndroidAutoServer.openSettings(context)
                        }
                    })
                }
            }
            StepCard(4, step, R.string.setup_car_title, R.string.setup_car_body) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ExpressivePrimaryButton(stringResource(R.string.home_connect_wireless), onOpenNearby)
                    if (onPickBtCar != null) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = onPickBtCar) {
                            Text(
                                if (btCarName != null) stringResource(R.string.setup_bt_optional_done, btCarName)
                                else stringResource(R.string.setup_bt_optional),
                            )
                        }
                    }
                    if (batteryRestricted && onOpenBatterySettings != null) {
                        TextButton(onClick = onOpenBatterySettings) {
                            Text(stringResource(R.string.setup_battery_unrestricted))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                SendLogsLink()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun PermissionExplainRow(
    icon: ImageVector,
    title: String,
    reason: String,
    granted: Boolean,
    optional: Boolean,
    onAllow: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                if (optional) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.setup_perm_optional_tag),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.setup_perm_allowed),
                tint = colors.primary,
                modifier = Modifier.size(22.dp),
            )
        } else {
            TextButton(onClick = onAllow) {
                Text(
                    text = stringResource(R.string.setup_perm_allow_one),
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
    }
}

@Composable
private fun StepCard(
    number: Int,
    current: Int,
    title: Int,
    body: Int,
    action: (@Composable () -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val done = number < current
    val active = number == current
    val shape = RoundedCornerShape(24.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(shape)
            .background(if (active) colors.surfaceContainer else colors.surfaceContainerLow)
            .border(
                BorderStroke(if (active) 1.5.dp else 1.dp, if (active) colors.primary.copy(alpha = 0.45f) else status.cardBorder),
                shape,
            )
            .animateContentSize(ExpressiveMotion.defaultSpatial())
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            done -> colors.primary
                            active -> colors.primaryContainer
                            else -> colors.surfaceContainerHigh
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                } else {
                    Text(
                        number.toString(),
                        color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = stringResource(title),
                color = if (done) colors.onSurfaceVariant else colors.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            )
        }
        AnimatedVisibility(visible = active) {
            Column {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(body),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (action != null) {
                    Spacer(Modifier.height(16.dp))
                    action()
                }
            }
        }
    }
}
