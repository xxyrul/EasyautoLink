package dev.caraalink.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.aa.AaReconnectBus
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.aa.HeadUnitAutoStarter
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.HeadUnitStartMode
import dev.caraalink.settings.AppSettings.NightModePreference
import dev.caraalink.settings.AppSettings.ThemeMode
import dev.caraalink.settings.SettingsActivity
import dev.caraalink.shizuku.RootStatus
import dev.caraalink.shizuku.ShizukuClient
import dev.caraalink.shizuku.ShizukuHeadUnitStarter
import dev.caraalink.shizuku.ShizukuStatus
import dev.caraalink.shizuku.ShizukuUiAutoStarter
import dev.caraalink.shizuku.UiAutoTapResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onAbout: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenUpdates: () -> Unit,
    onThemeChanged: () -> Unit,
    updateBadgeCount: Int = 0,
    liveUpdatesSubtitle: String? = null,
    onOpenLiveUpdates: (() -> Unit)? = null,
    btAutoStartEnabled: Boolean = false,
    btCarName: String? = null,
    onToggleBtAutoStart: ((Boolean) -> Unit)? = null,
    onPickBtCar: (() -> Unit)? = null,
    batteryRestricted: Boolean = false,
    onOpenBatterySettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rememberedCar by remember { mutableStateOf(AppSettings.wirelessCar(context)) }
    var themeMode by remember { mutableStateOf(AppSettings.themeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppSettings.dynamicColor(context)) }
    var downscale720p by remember { mutableStateOf(AppSettings.videoDownscale720p(context)) }
    var fps by remember { mutableIntStateOf(AppSettings.frameRate(context)) }
    var nightPref by remember { mutableStateOf(AppSettings.nightModePreference(context)) }
    var showCarStats by remember { mutableStateOf(AppSettings.debugOverlay(context)) }

    var btKeepAlive by remember { mutableStateOf(AppSettings.btKeepActiveWhileStreaming(context)) }
    var bootCheckEnabled by remember { mutableStateOf(AppSettings.bootServerCheckEnabled(context)) }
    var startMode by remember { mutableStateOf(AppSettings.headUnitStartMode(context)) }
    var shizukuAutoTap by remember { mutableStateOf(AppSettings.shizukuAutoTapEnabled(context)) }
    var shizukuQueueUnlock by remember { mutableStateOf(AppSettings.shizukuQueueOnUnlock(context)) }
    var shizukuReturnAfter by remember { mutableStateOf(AppSettings.shizukuReturnAfterStart(context)) }
    var rootDirectEnabled by remember { mutableStateOf(AppSettings.rootDirectStartEnabled(context)) }
    val shizukuStatus by ShizukuClient.status.collectAsState()
    val rootStatus by ShizukuClient.rootStatus.collectAsState()
    val isSamsungDevice = remember(context) { isSamsungRoutinesSupported(context) }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showVideoDialog by remember { mutableStateOf(false) }
    var showNightDialog by remember { mutableStateOf(false) }
    var showStartModeDialog by remember { mutableStateOf(false) }
    var showShizukuDialog by remember { mutableStateOf(false) }
    var showRootDialog by remember { mutableStateOf(false) }
    var showSamsungDialog by remember { mutableStateOf(false) }
    var showResetProfileDialog by remember { mutableStateOf(false) }

    OneUiSubScreen(stringResource(R.string.settings), onBack) {
        // Card 1: Your car
        GroupedCard(title = stringResource(R.string.settings_section_car)) {
            val carName = rememberedCar?.name
            SettingsItemRow(
                icon = Icons.Rounded.DirectionsCar,
                title = carName ?: stringResource(R.string.settings_no_car),
                subtitle = if (carName != null) stringResource(R.string.nearby_your_car) else stringResource(R.string.settings_no_car_hint),
                onClick = if (carName == null) onOpenNearby else null,
                trailing = if (carName != null) {
                    {
                        TextButton(onClick = {
                            AppSettings.setWirelessCar(context, null)
                            rememberedCar = null
                        }) {
                            Text(
                                stringResource(R.string.settings_forget),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else {
                    null
                },
            )
            if (onToggleBtAutoStart != null) {
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = stringResource(R.string.settings_bt_title),
                    subtitle = if (btCarName != null) {
                        stringResource(R.string.settings_bt_subtitle_on, btCarName)
                    } else {
                        stringResource(R.string.settings_bt_subtitle_off)
                    },
                    checked = btAutoStartEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && btCarName == null && onPickBtCar != null) {
                            onPickBtCar()
                        } else {
                            onToggleBtAutoStart(enabled)
                        }
                    },
                )
            }
            if (btAutoStartEnabled && onPickBtCar != null && btCarName != null) {
                SettingsDivider()
                SettingsItemRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = stringResource(R.string.settings_bt_pick),
                    subtitle = btCarName,
                    onClick = onPickBtCar,
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = stringResource(R.string.settings_bt_keep_alive_title),
                    subtitle = stringResource(R.string.settings_bt_keep_alive_sub),
                    checked = btKeepAlive,
                    onCheckedChange = {
                        btKeepAlive = it
                        AppSettings.setBtKeepActiveWhileStreaming(context, it)
                    },
                )
            }
            if (batteryRestricted && onOpenBatterySettings != null) {
                SettingsDivider()
                SettingsItemRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = stringResource(R.string.settings_battery_title),
                    subtitle = stringResource(R.string.settings_battery_restricted),
                    onClick = onOpenBatterySettings,
                )
            }
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.BatteryChargingFull,
                title = stringResource(R.string.settings_aa_battery_title),
                subtitle = stringResource(R.string.settings_aa_battery_sub),
                onClick = { AndroidAutoServer.openAndroidAutoAppInfo(context) },
            )
        }

        // Card 1b: Smooth connection
        GroupedCard(title = stringResource(R.string.settings_section_smooth)) {
            SettingsItemRow(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.settings_autostart_mode_title),
                subtitle = startModeLabel(startMode),
                onClick = { showStartModeDialog = true },
            )
            SettingsDivider()
            val shizukuSubtitle = when (shizukuStatus) {
                ShizukuStatus.READY_ROOT -> stringResource(R.string.settings_shizuku_ready_root)
                ShizukuStatus.READY_SHELL -> stringResource(R.string.settings_shizuku_ready_shell)
                ShizukuStatus.PERMISSION_REQUIRED -> stringResource(R.string.settings_shizuku_perm)
                ShizukuStatus.NOT_RUNNING -> stringResource(R.string.settings_shizuku_not_running)
                ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.settings_shizuku_not_installed)
            }
            SettingsItemRow(
                icon = Icons.Rounded.Terminal,
                title = stringResource(R.string.settings_shizuku_title),
                subtitle = shizukuSubtitle,
                onClick = {
                    ShizukuClient.refreshStatus(context)
                    showShizukuDialog = true
                },
            )
            SettingsDivider()
            val rootSubtitle = when {
                !rootDirectEnabled && startMode != HeadUnitStartMode.ROOT_DIRECT ->
                    stringResource(R.string.settings_root_sub_off)
                rootStatus == RootStatus.GRANTED ->
                    stringResource(R.string.settings_root_sub_ready)
                rootStatus == RootStatus.AVAILABLE_UNGRANTED ->
                    stringResource(R.string.settings_root_sub_ungranted)
                else ->
                    stringResource(R.string.settings_root_sub_unavailable)
            }
            SettingsItemRow(
                icon = Icons.Rounded.Security,
                title = stringResource(R.string.settings_root_title),
                subtitle = rootSubtitle,
                onClick = { showRootDialog = true },
            )
            if (isSamsungDevice) {
                SettingsDivider()
                SettingsItemRow(
                    icon = Icons.Rounded.TouchApp,
                    title = stringResource(R.string.settings_samsung_routines_title),
                    subtitle = stringResource(R.string.settings_samsung_routines_sub),
                    onClick = { showSamsungDialog = true },
                )
            }
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.PowerSettingsNew,
                title = stringResource(R.string.settings_boot_check_title),
                subtitle = stringResource(R.string.settings_boot_check_sub),
                checked = bootCheckEnabled,
                onCheckedChange = {
                    bootCheckEnabled = it
                    AppSettings.setBootServerCheckEnabled(context, it)
                },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.RestartAlt,
                title = stringResource(R.string.settings_reset_profile_title),
                subtitle = stringResource(R.string.settings_reset_profile_sub),
                onClick = { showResetProfileDialog = true },
            )
        }

        // Card 2: Display
        GroupedCard(title = stringResource(R.string.settings_section_display)) {
            SettingsItemRow(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.settings_theme),
                subtitle = themeLabel(themeMode) + if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) " · Dynamic" else "",
                onClick = { showThemeDialog = true },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.PlayArrow,
                title = stringResource(R.string.settings_video_quality),
                subtitle = "${if (downscale720p) "720p" else "1080p"} · $fps fps",
                onClick = { showVideoDialog = true },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.DarkMode,
                title = stringResource(R.string.settings_night_mode),
                subtitle = nightModeLabel(nightPref),
                onClick = { showNightDialog = true },
            )
        }

        // Card 3: Notifications
        GroupedCard(title = stringResource(R.string.settings_section_notifications)) {
            SettingsItemRow(
                icon = Icons.Rounded.NotificationsActive,
                title = stringResource(R.string.settings_live_updates),
                subtitle = liveUpdatesSubtitle ?: stringResource(R.string.settings_live_legacy),
                onClick = onOpenLiveUpdates,
            )
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.Speed,
                title = stringResource(R.string.settings_car_stats),
                checked = showCarStats,
                onCheckedChange = {
                    showCarStats = it
                    AppSettings.setDebugOverlay(context, it)
                },
            )
        }

        // Card 4: App & updates
        GroupedCard {
            SettingsItemRow(
                icon = Icons.Rounded.Refresh,
                title = stringResource(R.string.settings_updates),
                badgeCount = updateBadgeCount,
                onClick = onOpenUpdates,
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                title = stringResource(R.string.help),
                onClick = onHelp,
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.settings_about),
                onClick = onAbout,
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.settings_advanced),
                onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
            )
        }

        AppVersionFooter(Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.settings_theme)) },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        RadioOptionRow(
                            label = themeLabel(mode),
                            selected = themeMode == mode,
                            onClick = {
                                themeMode = mode
                                AppSettings.setThemeMode(context, mode)
                                onThemeChanged()
                            },
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    dynamicColor = !dynamicColor
                                    AppSettings.setDynamicColor(context, dynamicColor)
                                    onThemeChanged()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_dynamic_color), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.settings_dynamic_color_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = dynamicColor,
                                onCheckedChange = {
                                    dynamicColor = it
                                    AppSettings.setDynamicColor(context, it)
                                    onThemeChanged()
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    }

    if (showVideoDialog) {
        val presets = listOf(
            Triple("720p · 30 fps (recommended)", true, 30),
            Triple("720p · 60 fps", true, 60),
            Triple("1080p · 30 fps", false, 30),
            Triple("1080p · 60 fps", false, 60),
        )
        AlertDialog(
            onDismissRequest = { showVideoDialog = false },
            title = { Text(stringResource(R.string.settings_video_quality)) },
            text = {
                Column {
                    presets.forEach { (label, is720p, targetFps) ->
                        RadioOptionRow(
                            label = label,
                            selected = downscale720p == is720p && fps == targetFps,
                            onClick = {
                                downscale720p = is720p
                                fps = targetFps
                                AppSettings.setVideoDownscale720p(context, is720p)
                                AppSettings.setFrameRate(context, targetFps)
                                AaReconnectBus.onVideoSettingsChanged?.invoke()
                                showVideoDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVideoDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showNightDialog) {
        AlertDialog(
            onDismissRequest = { showNightDialog = false },
            title = { Text(stringResource(R.string.settings_night_mode)) },
            text = {
                Column {
                    NightModePreference.entries.forEach { pref ->
                        RadioOptionRow(
                            label = nightModeLabel(pref),
                            selected = nightPref == pref,
                            onClick = {
                                nightPref = pref
                                AppSettings.setNightModePreference(context, pref)
                                showNightDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNightDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showStartModeDialog) {
        AlertDialog(
            onDismissRequest = { showStartModeDialog = false },
            title = { Text(stringResource(R.string.settings_autostart_mode_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HeadUnitStartMode.entries.forEach { mode ->
                        RadioOptionWithSubtitleRow(
                            label = startModeLabel(mode),
                            subtitle = startModeSubtitle(mode),
                            selected = startMode == mode,
                            onClick = {
                                startMode = mode
                                AppSettings.setHeadUnitStartMode(context, mode)
                                if (mode == HeadUnitStartMode.ROOT_DIRECT) {
                                    rootDirectEnabled = true
                                    AppSettings.setRootDirectStartEnabled(context, true)
                                }
                                showStartModeDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStartModeDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showShizukuDialog) {
        val shizukuReady = shizukuStatus == ShizukuStatus.READY_SHELL ||
            shizukuStatus == ShizukuStatus.READY_ROOT
        val startedViaShizukuTapMsg = stringResource(R.string.aa_started_via_shizuku_tap)
        val devModeRequiredMsg = stringResource(R.string.shizuku_tap_dev_mode_required)
        AlertDialog(
            onDismissRequest = { showShizukuDialog = false },
            title = { Text(stringResource(R.string.settings_shizuku_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_shizuku_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    val liveDiag = buildString {
                        append("Status: ")
                        append(shizukuStatus.name)
                        val uid = ShizukuClient.currentServerUid()
                        if (uid >= 0) append(" (uid=$uid)")
                        ShizukuClient.lastDiagnostic?.let { append(" · $it") }
                    }
                    Text(
                        liveDiag,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    DialogSwitchRow(
                        title = stringResource(R.string.settings_shizuku_auto_tap_toggle),
                        subtitle = stringResource(R.string.settings_shizuku_auto_tap_sub),
                        checked = shizukuAutoTap,
                        onCheckedChange = {
                            shizukuAutoTap = it
                            AppSettings.setShizukuAutoTapEnabled(context, it)
                        },
                    )
                    DialogSwitchRow(
                        title = stringResource(R.string.settings_shizuku_queue_unlock_toggle),
                        subtitle = stringResource(R.string.settings_shizuku_queue_unlock_sub),
                        checked = shizukuQueueUnlock,
                        onCheckedChange = {
                            shizukuQueueUnlock = it
                            AppSettings.setShizukuQueueOnUnlock(context, it)
                        },
                    )
                    DialogSwitchRow(
                        title = stringResource(R.string.settings_shizuku_return_toggle),
                        subtitle = stringResource(R.string.settings_shizuku_return_sub),
                        checked = shizukuReturnAfter,
                        onCheckedChange = {
                            shizukuReturnAfter = it
                            AppSettings.setShizukuReturnAfterStart(context, it)
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        val next = ShizukuClient.refreshStatus(context)
                        val extra = ShizukuClient.lastDiagnostic?.let { " ($it)" }.orEmpty()
                        Toast.makeText(context, "Shizuku: $next$extra", Toast.LENGTH_LONG).show()
                    }) {
                        Text(stringResource(R.string.settings_shizuku_refresh))
                    }
                    if (shizukuReady) {
                        TextButton(onClick = {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    ShizukuHeadUnitStarter.grantBatteryWhitelist(
                                        context.applicationContext,
                                        allowSu = false,
                                    )
                                }
                                Toast.makeText(
                                    context,
                                    if (ok) "Unrestricted battery granted for EasyautoLink & Android Auto" else "Could not update battery whitelist via Shizuku",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }) {
                            Text(stringResource(R.string.settings_shizuku_one_tap))
                        }
                        TextButton(onClick = {
                            showShizukuDialog = false
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    HeadUnitAutoStarter.runShizukuAutoTapNow(context)
                                }
                                val detail = ShizukuUiAutoStarter.lastFailureDetail
                                val msg = when (result) {
                                    UiAutoTapResult.STARTED -> startedViaShizukuTapMsg
                                    UiAutoTapResult.ALREADY_RUNNING -> "Android Auto server is already running"
                                    UiAutoTapResult.DEV_MODE_REQUIRED -> devModeRequiredMsg
                                    UiAutoTapResult.NEEDS_UNLOCK -> "Unlock your phone to run Shizuku auto-tap"
                                    UiAutoTapResult.SHIZUKU_NOT_READY ->
                                        "Shizuku is not ready" + (detail?.let { ": $it" } ?: "")
                                    UiAutoTapResult.FAILED ->
                                        detail ?: "Could not locate Start head unit server automatically"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }) {
                            Text(stringResource(R.string.settings_shizuku_test_tap))
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED -> {
                        TextButton(onClick = {
                            ShizukuClient.requestPermission()
                            showShizukuDialog = false
                        }) {
                            Text(stringResource(R.string.settings_shizuku_grant))
                        }
                    }
                    !shizukuReady -> {
                        TextButton(onClick = {
                            showShizukuDialog = false
                            ShizukuClient.openShizukuApp(context)
                        }) {
                            Text(stringResource(R.string.settings_shizuku_open))
                        }
                    }
                    else -> {
                        TextButton(onClick = { showShizukuDialog = false }) {
                            Text(stringResource(R.string.done))
                        }
                    }
                }
            },
            dismissButton = if (!shizukuReady || shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                {
                    TextButton(onClick = { showShizukuDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            } else {
                null
            },
        )
    }

    if (showRootDialog) {
        val rootGranted = rootStatus == RootStatus.GRANTED
        val startedViaRootMsg = stringResource(R.string.aa_started_via_root)
        AlertDialog(
            onDismissRequest = { showRootDialog = false },
            title = { Text(stringResource(R.string.settings_root_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_root_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    DialogSwitchRow(
                        title = stringResource(R.string.settings_root_enable_toggle),
                        subtitle = stringResource(R.string.settings_root_enable_sub),
                        checked = rootDirectEnabled,
                        onCheckedChange = {
                            rootDirectEnabled = it
                            AppSettings.setRootDirectStartEnabled(context, it)
                            if (!it && startMode == HeadUnitStartMode.ROOT_DIRECT) {
                                startMode = HeadUnitStartMode.AUTO
                                AppSettings.setHeadUnitStartMode(context, HeadUnitStartMode.AUTO)
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        scope.launch {
                            val next = withContext(Dispatchers.IO) {
                                ShizukuClient.requestOrVerifyRootAccess()
                            }
                            if (next == RootStatus.GRANTED) {
                                AppSettings.setRootAutoStartAuthorized(context, true)
                                rootDirectEnabled = true
                                AppSettings.setRootDirectStartEnabled(context, true)
                            }
                            val msg = if (next == RootStatus.GRANTED) {
                                "Root (su) access granted"
                            } else {
                                "Root not granted. If using KernelSU Next / APatch, grant EasyautoLink in your root manager first."
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }) {
                        Text(stringResource(R.string.settings_shizuku_request_root))
                    }
                    if (rootGranted || rootDirectEnabled) {
                        TextButton(onClick = {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    ShizukuHeadUnitStarter.grantBatteryWhitelist(
                                        context.applicationContext,
                                        allowSu = true,
                                    )
                                }
                                Toast.makeText(
                                    context,
                                    if (ok) "Unrestricted battery granted for EasyautoLink & Android Auto" else "Could not update battery whitelist",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }) {
                            Text(stringResource(R.string.settings_shizuku_one_tap))
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    HeadUnitAutoStarter.runRootDirectStartNow(context.applicationContext)
                                }
                                Toast.makeText(
                                    context,
                                    if (ok) startedViaRootMsg else "Could not start Android Auto server via Root",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }) {
                            Text(stringResource(R.string.settings_root_test))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRootDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    }

    if (showSamsungDialog) {
        AlertDialog(
            onDismissRequest = { showSamsungDialog = false },
            title = { Text(stringResource(R.string.settings_samsung_routines_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_samsung_routines_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { openSamsungRoutines(context) }) {
                        Text(stringResource(R.string.settings_samsung_open_routines))
                    }
                    TextButton(onClick = { openSamsungGoodLock(context) }) {
                        Text(stringResource(R.string.settings_samsung_open_goodlock))
                    }
                    TextButton(onClick = { AndroidAutoServer.openSettings(context) }) {
                        Text(stringResource(R.string.open_aa))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSamsungDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    }

    if (showResetProfileDialog) {
        AlertDialog(
            onDismissRequest = { showResetProfileDialog = false },
            title = { Text(stringResource(R.string.settings_reset_profile_title)) },
            text = { Text(stringResource(R.string.settings_reset_profile_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    val gen = AppSettings.bumpAaProfileGeneration(context)
                    AaReconnectBus.onVideoSettingsChanged?.invoke()
                    showResetProfileDialog = false
                    Toast.makeText(
                        context,
                        "Car profile reset (#$gen). Reconnect to recreate it in Android Auto.",
                        Toast.LENGTH_LONG,
                    ).show()
                }) {
                    Text(stringResource(R.string.settings_reset_profile_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetProfileDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun RadioOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RadioOptionWithSubtitleRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DialogSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun startModeLabel(mode: HeadUnitStartMode): String = stringResource(
    when (mode) {
        HeadUnitStartMode.AUTO -> R.string.settings_autostart_mode_auto
        HeadUnitStartMode.SHIZUKU_AUTO_TAP -> R.string.settings_autostart_mode_shizuku
        HeadUnitStartMode.ROOT_DIRECT -> R.string.settings_autostart_mode_root
        HeadUnitStartMode.MANUAL -> R.string.settings_autostart_mode_manual
    },
)

@Composable
private fun startModeSubtitle(mode: HeadUnitStartMode): String = stringResource(
    when (mode) {
        HeadUnitStartMode.AUTO -> R.string.settings_autostart_mode_auto_sub
        HeadUnitStartMode.SHIZUKU_AUTO_TAP -> R.string.settings_autostart_mode_shizuku_sub
        HeadUnitStartMode.ROOT_DIRECT -> R.string.settings_autostart_mode_root_sub
        HeadUnitStartMode.MANUAL -> R.string.settings_autostart_mode_manual_sub
    },
)

private const val SAMSUNG_ROUTINES_PACKAGE = "com.samsung.android.app.routines"
private const val SAMSUNG_GOODLOCK_PACKAGE = "com.samsung.android.goodlock"

private fun isSamsungRoutinesSupported(context: Context): Boolean =
    Build.MANUFACTURER.equals("samsung", ignoreCase = true) ||
        context.packageManager.getLaunchIntentForPackage(SAMSUNG_ROUTINES_PACKAGE) != null

private fun openSamsungRoutines(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(SAMSUNG_ROUTINES_PACKAGE)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) return
    val settingsIntent = Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(settingsIntent) }
}

private fun openSamsungGoodLock(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(SAMSUNG_GOODLOCK_PACKAGE)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) return
    val galaxyStore = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("samsungapps://ProductDetail/$SAMSUNG_GOODLOCK_PACKAGE"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(galaxyStore) }.isSuccess) return
    val web = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://galaxystore.samsung.com/detail/$SAMSUNG_GOODLOCK_PACKAGE"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(web) }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
        ThemeMode.AMOLED -> R.string.settings_theme_amoled
    },
)

@Composable
private fun nightModeLabel(pref: NightModePreference): String = stringResource(
    when (pref) {
        NightModePreference.AUTO -> R.string.settings_night_auto
        NightModePreference.DAY -> R.string.settings_night_day
        NightModePreference.NIGHT -> R.string.settings_night_night
    },
)
