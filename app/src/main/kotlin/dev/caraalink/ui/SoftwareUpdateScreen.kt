package dev.caraalink.ui

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.caraalink.BuildConfig
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.UpdateFrequency
import dev.caraalink.ui.theme.LocalStatusColors
import dev.caraalink.update.ReleaseInfo
import dev.caraalink.update.UpdateManager
import dev.caraalink.update.UpdateUiState
import java.util.Locale

@Composable
fun SoftwareUpdateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current

    val state by UpdateManager.state.collectAsState()
    var frequency by remember { mutableStateOf(AppSettings.updateFrequency(context)) }
    var wifiOnly by remember { mutableStateOf(AppSettings.updateWifiOnly(context)) }
    var betaChannel by remember { mutableStateOf(AppSettings.updateBetaChannel(context)) }
    var notifyEnabled by remember { mutableStateOf(AppSettings.updateNotifyEnabled(context)) }
    var showFreqDialog by remember { mutableStateOf(false) }
    var mobileConfirmRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    val openUrl: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    val activeRelease: ReleaseInfo? = when (val s = state) {
        is UpdateUiState.Available -> s.release
        is UpdateUiState.Downloading -> s.release
        is UpdateUiState.Verifying -> s.release
        is UpdateUiState.ReadyToInstall -> s.release
        is UpdateUiState.Installing -> s.release
        is UpdateUiState.Error -> s.release
        else -> null
    }
    val startDownloadWithWifiCheck: (ReleaseInfo) -> Unit = { release ->
        if (wifiOnly && !UpdateManager.isOnWifi(context)) {
            mobileConfirmRelease = release
        } else {
            UpdateManager.startDownload(context, release)
        }
    }

    OneUiSubScreen(stringResource(R.string.update_title), onBack) {
        // Hero header matching the approved Software Update mockup
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.primaryContainer)
                    .border(BorderStroke(1.dp, status.cardBorder), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_stat_bridge),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(16.dp))

            val headline = when (val s = state) {
                is UpdateUiState.Checking -> stringResource(R.string.update_checking)
                is UpdateUiState.Available -> stringResource(R.string.update_available_title, s.release.version)
                is UpdateUiState.Downloading -> stringResource(R.string.update_available_title, s.release.version)
                is UpdateUiState.Verifying -> stringResource(R.string.update_verifying)
                is UpdateUiState.ReadyToInstall -> stringResource(R.string.update_available_title, s.release.version)
                is UpdateUiState.Installing -> stringResource(R.string.update_installing)
                is UpdateUiState.UpToDate -> stringResource(R.string.update_up_to_date)
                is UpdateUiState.Error -> "Update check error"
                UpdateUiState.Idle -> stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME)
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))

            val metaLine = if (activeRelease != null) {
                buildReleaseMeta(activeRelease)
            } else {
                val lastCheck = AppSettings.lastUpdateCheckAt(context)
                val checkedLabel = if (lastCheck > 0L) {
                    val rel = DateUtils.getRelativeTimeSpanString(lastCheck, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                    stringResource(R.string.update_last_checked, rel.toString())
                } else {
                    stringResource(R.string.update_never_checked)
                }
                "${stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME)} · $checkedLabel"
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(20.dp))

            // State-specific progress or primary CTA
            when (val s = state) {
                UpdateUiState.Idle, is UpdateUiState.UpToDate -> {
                    ExpressivePrimaryButton(
                        text = stringResource(R.string.update_check_button),
                        onClick = { UpdateManager.checkNow(context, manual = true) },
                    )
                }
                UpdateUiState.Checking, is UpdateUiState.Verifying, is UpdateUiState.Installing -> {
                    ExpressiveWavyProgressIndicator(progress = null)
                }
                is UpdateUiState.Available -> {
                    ExpressivePrimaryButton(
                        text = stringResource(R.string.update_download_install),
                        onClick = {
                            if (s.release.apkUrl != null) {
                                startDownloadWithWifiCheck(s.release)
                            } else if (s.release.htmlUrl.isNotBlank()) {
                                openUrl(s.release.htmlUrl)
                            }
                        },
                    )
                }
                is UpdateUiState.Downloading -> {
                    val fraction = if (s.totalBytes > 0L) {
                        (s.downloadedBytes.toFloat() / s.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    ExpressiveWavyProgressIndicator(progress = fraction)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = formatDownloadStats(s.downloadedBytes, s.totalBytes, s.bytesPerSec, s.paused),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        ExpressiveQuietLink(
                            text = stringResource(if (s.paused) R.string.update_resume else R.string.update_pause),
                            onClick = {
                                if (s.paused) startDownloadWithWifiCheck(s.release) else UpdateManager.pauseDownload()
                            },
                        )
                        ExpressiveQuietLink(
                            text = stringResource(R.string.cancel),
                            onClick = { UpdateManager.cancelDownload(context) },
                        )
                    }
                }
                is UpdateUiState.ReadyToInstall -> {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.update_verified),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    ExpressivePrimaryButton(
                        text = stringResource(R.string.update_install_button),
                        onClick = {
                            val launched = UpdateManager.installVerifiedApk(context, s.release, s.apkFile)
                            if (!launched) {
                                Toast.makeText(context, R.string.update_unknown_apps_hint, Toast.LENGTH_LONG).show()
                            }
                        },
                    )
                }
                is UpdateUiState.Error -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(status.amberContainer)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = status.amber)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = s.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = status.onAmberContainer,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    ExpressiveAmberButton(
                        text = stringResource(R.string.home_try_again),
                        onClick = {
                            val r = s.release
                            if (r != null) startDownloadWithWifiCheck(r) else UpdateManager.checkNow(context, manual = true)
                        },
                    )
                }
            }
        }

        // Release notes ("What's new") card
        if (activeRelease != null && activeRelease.notes.isNotBlank()) {
            GroupedCard {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.update_whats_new),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
                    }
                    Spacer(Modifier.height(10.dp))
                    ReleaseNotesContent(activeRelease.notes)
                }
            }
        }

        // GitHub links card
        GroupedCard {
            SettingsItemRow(
                icon = Icons.Rounded.Code,
                title = stringResource(R.string.update_view_github),
                onClick = { openUrl(activeRelease?.htmlUrl?.takeIf { it.isNotBlank() } ?: UpdateManager.REPO_URL) },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.LocalOffer,
                title = stringResource(R.string.update_all_releases),
                onClick = { openUrl(UpdateManager.RELEASES_URL) },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.BugReport,
                title = stringResource(R.string.update_report_problem),
                onClick = { openUrl(UpdateManager.ISSUES_URL) },
            )
        }

        // Update settings card
        GroupedCard(title = stringResource(R.string.update_settings_section)) {
            SettingsItemRow(
                icon = Icons.Rounded.Schedule,
                title = stringResource(R.string.update_auto_check),
                subtitle = frequencyLabel(frequency),
                onClick = { showFreqDialog = true },
            )
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.Wifi,
                title = stringResource(R.string.update_wifi_only),
                checked = wifiOnly,
                onCheckedChange = {
                    wifiOnly = it
                    AppSettings.setUpdateWifiOnly(context, it)
                },
            )
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.Science,
                title = stringResource(R.string.update_beta_channel),
                subtitle = stringResource(R.string.update_beta_channel_sub),
                checked = betaChannel,
                onCheckedChange = {
                    betaChannel = it
                    AppSettings.setUpdateBetaChannel(context, it)
                    UpdateManager.checkNow(context, manual = true)
                },
            )
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.NotificationsActive,
                title = stringResource(R.string.update_notify),
                checked = notifyEnabled,
                onCheckedChange = {
                    notifyEnabled = it
                    AppSettings.setUpdateNotifyEnabled(context, it)
                    UpdateManager.syncBackgroundSchedule(context)
                },
            )
        }
    }

    if (showFreqDialog) {
        AlertDialog(
            onDismissRequest = { showFreqDialog = false },
            title = { Text(stringResource(R.string.update_auto_check)) },
            text = {
                Column {
                    UpdateFrequency.entries.forEach { freq ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    frequency = freq
                                    AppSettings.setUpdateFrequency(context, freq)
                                    UpdateManager.syncBackgroundSchedule(context)
                                    showFreqDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = frequency == freq, onClick = {
                                frequency = freq
                                AppSettings.setUpdateFrequency(context, freq)
                                UpdateManager.syncBackgroundSchedule(context)
                                showFreqDialog = false
                            })
                            Spacer(Modifier.width(8.dp))
                            Text(frequencyLabel(freq), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFreqDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    mobileConfirmRelease?.let { release ->
        AlertDialog(
            onDismissRequest = { mobileConfirmRelease = null },
            title = { Text(stringResource(R.string.update_mobile_title)) },
            text = { Text(stringResource(R.string.update_mobile_body)) },
            confirmButton = {
                TextButton(onClick = {
                    mobileConfirmRelease = null
                    UpdateManager.startDownload(context, release)
                }) {
                    Text(stringResource(R.string.update_download_anyway))
                }
            },
            dismissButton = {
                TextButton(onClick = { mobileConfirmRelease = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/** One-time modal bottom sheet shown on the first launch after an update is installed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(version: String, notes: String, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainer,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Updated to v$version",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                )
            }
            Spacer(Modifier.height(14.dp))
            ReleaseNotesContent(notes)
            Spacer(Modifier.height(22.dp))
            ExpressivePrimaryButton(stringResource(R.string.update_got_it), onDismiss)
        }
    }
}

/** Lightweight markdown renderer for GitHub release notes (headings + bullets + body paragraphs). */
@Composable
private fun ReleaseNotesContent(raw: String) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("#") -> {
                    val text = line.trimStart('#').trim()
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> {
                    val text = line.drop(2).trim().replace("**", "")
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                        Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                else -> {
                    Text(
                        text = line.replace("**", ""),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

private fun buildReleaseMeta(release: ReleaseInfo): String {
    val date = release.publishedAt.take(10).takeIf { it.length == 10 }
    val sizeMb = if (release.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", release.apkSizeBytes / (1024f * 1024f))
    } else {
        null
    }
    return listOfNotNull(
        if (release.isPrerelease) "Pre-release" else null,
        date?.let { "Released $it" },
        sizeMb,
    ).joinToString(" · ").ifBlank { "EasyautoLink ${release.tagName}" }
}

private fun formatDownloadStats(downloaded: Long, total: Long, bytesPerSec: Long, paused: Boolean): String {
    val dlMb = String.format(Locale.US, "%.1f MB", downloaded / (1024f * 1024f))
    val base = if (total > 0L) {
        "$dlMb of ${String.format(Locale.US, "%.1f MB", total / (1024f * 1024f))}"
    } else {
        dlMb
    }
    if (paused) return "$base · Paused"
    if (bytesPerSec <= 0L) return base
    val speed = String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024f * 1024f))
    val eta = if (total > downloaded) {
        val secs = ((total - downloaded) / bytesPerSec).coerceAtLeast(1L)
        " · ${secs} s left"
    } else {
        ""
    }
    return "$base · $speed$eta"
}

@Composable
private fun frequencyLabel(freq: UpdateFrequency): String = stringResource(
    when (freq) {
        UpdateFrequency.DAILY -> R.string.update_freq_daily
        UpdateFrequency.WEEKLY -> R.string.update_freq_weekly
        UpdateFrequency.OFF -> R.string.update_freq_off
    },
)
