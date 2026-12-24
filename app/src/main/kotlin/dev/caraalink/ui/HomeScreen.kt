package dev.caraalink.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.caraalink.R
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.connection.WirelessPhase
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.diagnostics.PerfStats
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.shizuku.RootStatus
import dev.caraalink.shizuku.ShizukuClient
import dev.caraalink.shizuku.ShizukuStatus
import dev.caraalink.shizuku.ShizukuUiAutoStarter
import dev.caraalink.ui.theme.ExpressiveMotion
import dev.caraalink.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val SERVER_POLL_MS = 2_000L

/** True while the screen is resumed: polls the head unit server every 2 s. */
@Composable
fun rememberServerRunning(): Boolean {
    var running by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                running = withContext(Dispatchers.IO) { AndroidAutoServer.isRunning() }
                delay(SERVER_POLL_MS)
            }
        }
    }
    return running
}

@Composable
private fun rememberConnection(): ConnectionSnapshot {
    var snapshot by remember { mutableStateOf(ConnectionStateHolder.snapshot) }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val listener: (ConnectionSnapshot) -> Unit = { s -> main.post { snapshot = s } }
        ConnectionStateHolder.addListener(listener)
        onDispose { ConnectionStateHolder.removeListener(listener) }
    }
    return snapshot
}

@Composable
private fun rememberVideoStats(active: Boolean): PerfStats.VideoStats {
    var stats by remember { mutableStateOf(PerfStats.currentVideoStats()) }
    LaunchedEffect(active) {
        while (active) {
            stats = PerfStats.currentVideoStats()
            delay(1_000L)
        }
    }
    return stats
}

/** Wordmark bar for Setup screen. */
@Composable
fun BrandBar(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_stat_bridge),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            color = colors.onBackground,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Starts the wireless search: the remembered car, or [address] when the driver picked one. */
fun startWireless(context: Context, address: String? = null, name: String? = null) {
    val intent = Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_WIRELESS)
    if (address != null) intent.putExtra(UsbLinkForegroundService.EXTRA_CAR_ADDRESS, address).putExtra(UsbLinkForegroundService.EXTRA_CAR_NAME, name)
    runCatching { context.startForegroundService(intent) }
}

private fun retryWireless(context: Context, connection: ConnectionSnapshot) {
    val car = carToRetry(connection, AppSettings.wirelessCar(context))
    startWireless(context, car?.address, car?.name)
}

private fun stopLink(context: Context) {
    context.startService(Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_STOP))
}

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenNearby: () -> Unit,
    hasUpdate: Boolean = false,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current

    val serverRunning = rememberServerRunning()
    val connection = rememberConnection()
    val carConnected = connection.phase.isCarConnected()
    val state = homeState(serverRunning, carConnected, connection.wireless, connection.aaNotResponding)
    val searchName = carToRetry(connection, AppSettings.wirelessCar(context))?.name
    val isAlert = state == HomeState.NEEDS_TAP || state == HomeState.NOT_RESPONDING ||
        state == HomeState.NOT_FOUND || state == HomeState.WIFI_OFF
    val isCable = if (carConnected) connection.link == CarLink.CABLE else connection.link != CarLink.WIRELESS
    val videoStats = rememberVideoStats(active = state == HomeState.CONNECTED)

    // Subtle haptic feedback when connection reaches a key state transition.
    var previousState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (state != previousState) {
            when (state) {
                HomeState.CONNECTED, HomeState.NOT_RESPONDING, HomeState.NOT_FOUND, HomeState.WIFI_OFF ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                else -> Unit
            }
            previousState = state
        }
    }

    val glowColor = when {
        isAlert -> status.amberGlow
        state == HomeState.READY -> status.idleGlow
        else -> status.tealGlow
    }

    val title = when (state) {
        HomeState.READY -> stringResource(R.string.home_ready_title)
        HomeState.NEEDS_TAP -> stringResource(R.string.home_needs_tap_title)
        HomeState.NOT_RESPONDING -> stringResource(R.string.car_not_responding_title)
        HomeState.CONNECTED -> stringResource(R.string.home_connected_title)
        HomeState.SEARCHING -> stringResource(R.string.ring_searching)
        HomeState.CONNECTING -> stringResource(R.string.home_connecting_title)
        HomeState.NOT_FOUND -> if (connection.wireless == WirelessPhase.FAILED) {
            stringResource(R.string.home_failed_title, searchName ?: "")
        } else {
            stringResource(R.string.home_not_found_title)
        }
        HomeState.WIFI_OFF -> stringResource(R.string.home_wifi_off_title)
    }

    val subtitle = when (state) {
        HomeState.READY -> stringResource(R.string.home_ready_body)
        HomeState.NEEDS_TAP -> stringResource(R.string.home_needs_tap_body)
        HomeState.NOT_RESPONDING -> stringResource(R.string.home_not_responding_body)
        HomeState.CONNECTED -> stringResource(R.string.home_connected_body)
        HomeState.SEARCHING -> searchName ?: stringResource(R.string.home_searching_body)
        HomeState.CONNECTING -> searchName ?: stringResource(R.string.home_connecting_body)
        HomeState.NOT_FOUND -> stringResource(R.string.home_not_found_body)
        HomeState.WIFI_OFF -> stringResource(R.string.home_wifi_off_body)
    }

    val heroMode = when (state) {
        HomeState.READY -> HeroMode.IDLE
        HomeState.SEARCHING, HomeState.CONNECTING -> HeroMode.SEARCHING
        HomeState.CONNECTED -> HeroMode.CONNECTED
        HomeState.NEEDS_TAP, HomeState.NOT_RESPONDING, HomeState.NOT_FOUND, HomeState.WIFI_OFF -> HeroMode.ALERT
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBackdrop(glowColor)
            .systemBarsPadding(),
    ) {
        EasyautoTopBar(hasUpdate = hasUpdate, onOpenSettings = onOpenSettings)

        // Upper viewing zone: big One UI–style status headline + morphing hero badge.
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            AnimatedContent(
                targetState = title to subtitle,
                transitionSpec = {
                    (fadeIn(ExpressiveMotion.defaultEffects())) togetherWith fadeOut(ExpressiveMotion.fastEffects())
                },
                label = "homeTitle",
            ) { (t, s) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = t,
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = s,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            val heroIcon = when (state) {
                HomeState.NEEDS_TAP -> rememberVectorPainter(Icons.Rounded.TouchApp)
                HomeState.NOT_RESPONDING, HomeState.NOT_FOUND, HomeState.WIFI_OFF -> rememberVectorPainter(Icons.Rounded.Warning)
                else -> rememberVectorPainter(Icons.Rounded.DirectionsCar)
            }
            ExpressiveHeroBadge(
                mode = heroMode,
                icon = heroIcon,
                contentDescription = title,
            )

            Spacer(Modifier.height(20.dp))

            // Wavy progress bar + 4 connection milestone chips while searching/connecting.
            AnimatedVisibility(
                visible = state == HomeState.SEARCHING || state == HomeState.CONNECTING,
                enter = fadeIn(ExpressiveMotion.defaultEffects()) + expandVertically(ExpressiveMotion.defaultSpatial()),
                exit = fadeOut(ExpressiveMotion.fastEffects()) + shrinkVertically(ExpressiveMotion.defaultSpatial()),
            ) {
                val step = when {
                    connection.wireless == WirelessPhase.CONNECTING -> 2
                    connection.wireless == WirelessPhase.SEARCHING || connection.wireless == WirelessPhase.RECONNECTING -> 1
                    else -> 1
                }
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ExpressiveWavyProgressIndicator(
                        progress = if (step >= 2) 0.55f else null,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    MilestoneRow(activeStep = step)
                }
            }

            // Connection health card while streaming (from PerfStats + session timer).
            AnimatedVisibility(
                visible = state == HomeState.CONNECTED,
                enter = fadeIn(ExpressiveMotion.defaultEffects()) + expandVertically(ExpressiveMotion.defaultSpatial()),
                exit = fadeOut(ExpressiveMotion.fastEffects()) + shrinkVertically(ExpressiveMotion.defaultSpatial()),
            ) {
                ConnectionHealthCard(
                    stats = videoStats,
                    linkLabel = stringResource(if (connection.link == CarLink.CABLE) R.string.link_cable_short else R.string.link_wifi_short),
                    connectedAtMs = connection.connectedAtMs,
                )
            }

            if (state == HomeState.NEEDS_TAP) {
                Spacer(Modifier.height(8.dp))
                MenuHint(stringResource(R.string.menu_start_server))
            }
            if (state == HomeState.NOT_RESPONDING) {
                Spacer(Modifier.height(8.dp))
                MenuHint(stringResource(R.string.menu_stop_server), stringResource(R.string.menu_start_server))
            }
            if (state == HomeState.NOT_FOUND) {
                connection.suggestion?.let { found ->
                    Spacer(Modifier.height(12.dp))
                    SuggestionTile(found.name) { startWireless(context, found.address, found.name) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Lower thumb-reach control zone.
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ConnectedModeToggle(
                isUsbSelected = isCable,
                onSelectUsb = {
                    if (connection.link == CarLink.WIRELESS) stopLink(context)
                },
                onSelectWireless = {
                    onOpenNearby()
                },
            )
            Spacer(Modifier.height(14.dp))
            HomePrimaryActions(state = state, connection = connection, onOpenNearby = onOpenNearby)
            SendLogsLink()
        }
    }
}

@Composable
private fun ConnectionHealthCard(
    stats: PerfStats.VideoStats,
    linkLabel: String,
    connectedAtMs: Long,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectedAtMs) {
        while (connectedAtMs > 0L) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val elapsedSec = if (connectedAtMs > 0L) ((nowMs - connectedAtMs) / 1000L).coerceAtLeast(0L) else 0L
    val sessionText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60L, elapsedSec % 60L)
    val mbpsText = String.format(Locale.US, "%.1f Mbps", stats.mbps)
    val fpsText = if (stats.fps > 0) "${stats.fps} fps" else "-- fps"
    val shape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, status.cardBorder), shape)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.MonitorHeart,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.home_health_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill(fpsText)
            StatPill(mbpsText)
            StatPill(linkLabel)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.home_session_label, sessionText),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatPill(label: String) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceContainerHigh)
            .border(BorderStroke(1.dp, status.cardBorder), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun MilestoneRow(activeStep: Int) {
    val labels = listOf(
        R.string.home_milestone_found,
        R.string.home_milestone_paired,
        R.string.home_milestone_starting,
        R.string.home_milestone_live,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        labels.forEachIndexed { idx, res ->
            val reached = idx < activeStep
            val colors = MaterialTheme.colorScheme
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (reached) colors.primaryContainer else colors.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = stringResource(res),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (reached) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HomePrimaryActions(
    state: HomeState,
    connection: ConnectionSnapshot,
    onOpenNearby: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var openingAa by remember { mutableStateOf(false) }
    when (state) {
        HomeState.READY ->
            ExpressivePrimaryButton(stringResource(R.string.home_connect_wireless), onOpenNearby)
        HomeState.SEARCHING, HomeState.CONNECTING -> {
            ExpressivePrimaryButton(stringResource(R.string.home_disconnect), { stopLink(context) })
            Spacer(Modifier.height(4.dp))
            ExpressiveQuietLink(stringResource(R.string.home_use_another_car), onOpenNearby)
        }
        HomeState.CONNECTED ->
            ExpressivePrimaryButton(stringResource(R.string.home_disconnect), { stopLink(context) })
        HomeState.NEEDS_TAP, HomeState.NOT_RESPONDING -> {
            val shizukuStatus by ShizukuClient.status.collectAsState()
            val rootStatus by ShizukuClient.rootStatus.collectAsState()
            val startMode = AppSettings.headUnitStartMode(context)
            val shizukuReady = shizukuStatus == ShizukuStatus.READY_SHELL ||
                shizukuStatus == ShizukuStatus.READY_ROOT
            val autoStartReady = startMode != AppSettings.HeadUnitStartMode.MANUAL && (
                (shizukuReady && (AppSettings.shizukuAutoTapEnabled(context) || shizukuStatus == ShizukuStatus.READY_ROOT)) ||
                    (AppSettings.rootDirectStartEnabled(context) && rootStatus == RootStatus.GRANTED)
                )
            val startingLabel = stringResource(R.string.car_starting)
            val autoStartLabel = stringResource(R.string.auto_start_aa)
            val openAaLabel = stringResource(R.string.open_aa)
            val startedRootMsg = stringResource(R.string.aa_started_via_root)
            val startedTapMsg = stringResource(R.string.aa_started_via_shizuku_tap)
            val permNeededMsg = stringResource(R.string.home_shizuku_perm_hint)

            ExpressiveAmberButton(
                text = when {
                    openingAa -> startingLabel
                    autoStartReady -> autoStartLabel
                    else -> openAaLabel
                },
                onClick = {
                    if (openingAa) return@ExpressiveAmberButton
                    if (startMode != AppSettings.HeadUnitStartMode.MANUAL) {
                        openingAa = true
                        scope.launch {
                            try {
                                val outcome = withContext(Dispatchers.IO) {
                                    dev.caraalink.aa.HeadUnitAutoStarter.ensureServerRunning(
                                        context,
                                        dev.caraalink.aa.HeadUnitAutoStarter.Trigger.MANUAL,
                                    )
                                }
                                when (outcome) {
                                    dev.caraalink.aa.HeadUnitAutoStarter.Outcome.STARTED_VIA_SHIZUKU ->
                                        Toast.makeText(context, startedRootMsg, Toast.LENGTH_SHORT).show()
                                    dev.caraalink.aa.HeadUnitAutoStarter.Outcome.STARTED_VIA_AUTO_TAP ->
                                        Toast.makeText(context, startedTapMsg, Toast.LENGTH_SHORT).show()
                                    dev.caraalink.aa.HeadUnitAutoStarter.Outcome.NOTIFIED_MANUAL -> {
                                        val detail = ShizukuUiAutoStarter.lastFailureDetail
                                            ?: ShizukuClient.lastDiagnostic
                                        when {
                                            ShizukuClient.status.value == ShizukuStatus.PERMISSION_REQUIRED ->
                                                Toast.makeText(context, permNeededMsg, Toast.LENGTH_LONG).show()
                                            !detail.isNullOrBlank() && autoStartReady ->
                                                Toast.makeText(context, "Auto-start fell back: $detail", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    else -> Unit
                                }
                            } finally {
                                openingAa = false
                            }
                        }
                    } else {
                        AndroidAutoServer.openSettings(context)
                    }
                },
            )
            if (connection.phase.isCarConnected() || connection.link != CarLink.NONE) {
                Spacer(Modifier.height(4.dp))
                ExpressiveQuietLink(stringResource(R.string.home_disconnect), { stopLink(context) })
            }
        }
        HomeState.NOT_FOUND -> {
            ExpressivePrimaryButton(stringResource(R.string.home_try_again), { retryWireless(context, connection) })
            Spacer(Modifier.height(4.dp))
            ExpressiveQuietLink(stringResource(R.string.home_choose_car), onOpenNearby)
        }
        HomeState.WIFI_OFF -> {
            ExpressiveAmberButton(stringResource(R.string.home_wifi_settings), {
                context.startActivity(Intent(Settings.Panel.ACTION_WIFI))
            })
            Spacer(Modifier.height(4.dp))
            ExpressiveQuietLink(stringResource(R.string.home_try_again), { retryWireless(context, connection) })
        }
    }
}

/** Zips the logs and opens the share sheet for troubleshooting. */
@Composable
fun SendLogsLink() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Spacer(Modifier.height(2.dp))
    ExpressiveQuietLink(
        text = stringResource(R.string.home_send_logs),
        onClick = {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { DiagnosticLogger(context, "app").shareAllLogsIntent() } }
                    .onSuccess { context.startActivity(Intent.createChooser(it, null)) }
                    .onFailure { Toast.makeText(context, it.toString(), Toast.LENGTH_LONG).show() }
            }
        },
    )
}

/** A device with the remembered car's name, one tap away. */
@Composable
private fun SuggestionTile(name: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, colors.primary.copy(alpha = 0.6f)), shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIconBadge(Icons.Rounded.DirectionsCar)
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.home_found_nearby, name),
            color = colors.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}
