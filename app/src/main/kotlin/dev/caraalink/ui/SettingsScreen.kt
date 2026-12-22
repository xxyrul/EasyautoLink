package dev.caraalink.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.aa.AaReconnectBus
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.NightModePreference
import dev.caraalink.settings.AppSettings.ThemeMode
import dev.caraalink.settings.SettingsActivity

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
    var rememberedCar by remember { mutableStateOf(AppSettings.wirelessCar(context)) }
    var themeMode by remember { mutableStateOf(AppSettings.themeMode(context)) }
    var dynamicColor by remember { mutableStateOf(AppSettings.dynamicColor(context)) }
    var downscale720p by remember { mutableStateOf(AppSettings.videoDownscale720p(context)) }
    var fps by remember { mutableIntStateOf(AppSettings.frameRate(context)) }
    var nightPref by remember { mutableStateOf(AppSettings.nightModePreference(context)) }
    var showCarStats by remember { mutableStateOf(AppSettings.debugOverlay(context)) }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showVideoDialog by remember { mutableStateOf(false) }
    var showNightDialog by remember { mutableStateOf(false) }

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
