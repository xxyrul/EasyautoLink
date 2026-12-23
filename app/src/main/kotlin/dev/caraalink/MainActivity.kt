package dev.caraalink

import android.content.Intent
import android.graphics.Color
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.caraalink.aa.AaSessionProbe
import dev.caraalink.aa.AaTlsReceiver
import dev.caraalink.aa.AaVersionProbe
import dev.caraalink.service.LiveUpdateNotification
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.AboutScreen
import dev.caraalink.ui.HelpScreen
import dev.caraalink.ui.HomeScreen
import dev.caraalink.ui.NearbyCarsScreen
import dev.caraalink.ui.SettingsScreen
import dev.caraalink.ui.SetupScreen
import dev.caraalink.ui.SoftwareUpdateScreen
import dev.caraalink.ui.WhatsNewSheet
import dev.caraalink.ui.rememberBtPicker
import dev.caraalink.ui.theme.EasyautoLinkTheme
import dev.caraalink.ui.theme.ExpressiveMotion
import dev.caraalink.ui.theme.LocalIsDarkTheme
import dev.caraalink.update.UpdateChecker
import dev.caraalink.update.UpdateManager
import dev.caraalink.wireless.CarBluetoothManager

enum class Screen { SETUP, HOME, SETTINGS, HELP, ABOUT, NEARBY, UPDATES }

/** The phone app: one Compose activity; also where Android sends the car's USB attach. */
class MainActivity : ComponentActivity() {

    companion object {
        private const val TAG = "MainActivity"
        const val EXTRA_OPEN_SCREEN = "open_screen"
    }

    private var pendingScreen by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.i(TAG, "onCreate: launch intent action=${intent?.action} extras=${intent?.extras}")
        dev.caraalink.diagnostics.CrashMarker.consumeLastCrash(this)?.let { summary ->
            Toast.makeText(this, "Restarted after a crash: $summary", Toast.LENGTH_LONG).show()
        }
        UpdateChecker.checkIfDue(this)
        maybeAutoStartOnAttach(intent, recreated = savedInstanceState != null)
        maybeStartAaTls(intent)

        // Fresh install seeds lastSeenVersionCode without showing a changelog sheet.
        val lastSeen = AppSettings.lastSeenVersionCode(this)
        val initialWhatsNew: Pair<String, String>? = when {
            lastSeen == 0 -> {
                AppSettings.setLastSeenVersionCode(this, BuildConfig.VERSION_CODE)
                null
            }
            lastSeen < BuildConfig.VERSION_CODE -> {
                val notes = AppSettings.pendingWhatsNewNotes(this)
                val version = AppSettings.pendingWhatsNewVersion(this) ?: BuildConfig.VERSION_NAME
                if (!notes.isNullOrBlank()) version to notes else {
                    AppSettings.setLastSeenVersionCode(this, BuildConfig.VERSION_CODE)
                    null
                }
            }
            else -> null
        }

        val requestedUpdates = intent?.getStringExtra(EXTRA_OPEN_SCREEN) == "updates"
        val firstScreen = when {
            requestedUpdates -> Screen.UPDATES
            AppSettings.setupComplete(this) -> Screen.HOME
            else -> Screen.SETUP
        }

        setContent {
            var themeMode by remember { mutableStateOf(AppSettings.themeMode(this)) }
            var dynamicColor by remember { mutableStateOf(AppSettings.dynamicColor(this)) }
            val reloadTheme = {
                themeMode = AppSettings.themeMode(this)
                dynamicColor = AppSettings.dynamicColor(this)
            }

            EasyautoLinkTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                val isDark = LocalIsDarkTheme.current
                DisposableEffect(isDark) {
                    val style = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }

                var screen by rememberSaveable { mutableStateOf(firstScreen) }
                var fromSettings by rememberSaveable { mutableStateOf(false) }
                var nearbyFrom by rememberSaveable { mutableStateOf(Screen.HOME) }
                var whatsNew by remember { mutableStateOf(initialWhatsNew) }
                val hasUpdate by UpdateManager.hasAvailableUpdate.collectAsState()

                LaunchedEffect(pendingScreen) {
                    pendingScreen?.let { target ->
                        if (target == Screen.UPDATES) fromSettings = screen == Screen.SETTINGS
                        screen = target
                        pendingScreen = null
                    }
                }

                val back = {
                    screen = when {
                        screen == Screen.NEARBY -> nearbyFrom
                        fromSettings && (screen == Screen.HELP || screen == Screen.ABOUT || screen == Screen.UPDATES) -> Screen.SETTINGS
                        else -> Screen.HOME
                    }
                    if (screen == Screen.HOME) fromSettings = false
                }
                val openNearby = { from: Screen -> nearbyFrom = from; screen = Screen.NEARBY }
                BackHandler(enabled = screen != Screen.HOME && screen != Screen.SETUP) { back() }

                var btAutoStart by remember { mutableStateOf(AppSettings.btAutoStartEnabled(this@MainActivity)) }
                var btCarName by remember { mutableStateOf(AppSettings.btCarName(this@MainActivity)) }
                var batteryRestricted by remember {
                    mutableStateOf(!CarBluetoothManager.isBatteryUnrestricted(this@MainActivity))
                }
                var liveUpdatesSub by remember {
                    mutableStateOf(LiveUpdateNotification.settingsSubtitle(this@MainActivity))
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            batteryRestricted = !CarBluetoothManager.isBatteryUnrestricted(this@MainActivity)
                            liveUpdatesSub = LiveUpdateNotification.settingsSubtitle(this@MainActivity)
                            btAutoStart = AppSettings.btAutoStartEnabled(this@MainActivity)
                            btCarName = AppSettings.btCarName(this@MainActivity)
                            dev.caraalink.shizuku.ShizukuClient.refreshStatus(this@MainActivity)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val btPicker = rememberBtPicker { name, _ ->
                    btCarName = name
                    btAutoStart = true
                }
                val toggleBt: (Boolean) -> Unit = { enabled ->
                    AppSettings.setBtAutoStartEnabled(this@MainActivity, enabled)
                    btAutoStart = enabled
                    val addr = AppSettings.btCarAddress(this@MainActivity)
                    if (enabled && addr != null) {
                        CarBluetoothManager.startObserving(this@MainActivity, addr)
                    } else if (!enabled && addr != null) {
                        CarBluetoothManager.stopObserving(this@MainActivity, addr)
                    }
                }
                val openBattery: () -> Unit = {
                    CarBluetoothManager.openBatteryOptimizationSettings(this@MainActivity)
                }

                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val slideIn = slideInHorizontally(ExpressiveMotion.defaultSpatial()) { w -> if (forward) w / 4 else -w / 4 }
                        val slideOut = slideOutHorizontally(ExpressiveMotion.defaultSpatial()) { w -> if (forward) -w / 6 else w / 6 }
                        (slideIn + fadeIn(ExpressiveMotion.defaultEffects())) togetherWith
                            (slideOut + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "screenTransition",
                ) { active ->
                    when (active) {
                        Screen.SETUP -> SetupScreen(
                            onDone = { screen = Screen.HOME },
                            onOpenNearby = { openNearby(Screen.SETUP) },
                            btCarName = btCarName,
                            onPickBtCar = btPicker.launch,
                            batteryRestricted = batteryRestricted,
                            onOpenBatterySettings = openBattery,
                        )
                        Screen.HOME -> HomeScreen(
                            onOpenSettings = { screen = Screen.SETTINGS },
                            onOpenNearby = { openNearby(Screen.HOME) },
                            hasUpdate = hasUpdate,
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            onBack = back,
                            onHelp = { fromSettings = true; screen = Screen.HELP },
                            onAbout = { fromSettings = true; screen = Screen.ABOUT },
                            onOpenNearby = { openNearby(Screen.SETTINGS) },
                            onOpenUpdates = { fromSettings = true; screen = Screen.UPDATES },
                            onThemeChanged = reloadTheme,
                            updateBadgeCount = if (hasUpdate) 1 else 0,
                            liveUpdatesSubtitle = liveUpdatesSub,
                            onOpenLiveUpdates = { LiveUpdateNotification.openPromotionSettings(this@MainActivity) },
                            btAutoStartEnabled = btAutoStart,
                            btCarName = btCarName,
                            onToggleBtAutoStart = toggleBt,
                            onPickBtCar = btPicker.launch,
                            batteryRestricted = batteryRestricted,
                            onOpenBatterySettings = openBattery,
                        )
                        Screen.HELP -> HelpScreen(onBack = back, onRunSetup = { fromSettings = false; screen = Screen.SETUP })
                        Screen.ABOUT -> AboutScreen(onBack = back)
                        Screen.NEARBY -> NearbyCarsScreen(onBack = back, onConnecting = { screen = Screen.HOME })
                        Screen.UPDATES -> SoftwareUpdateScreen(onBack = back)
                    }
                }
                btPicker.dialog()

                whatsNew?.let { (ver, notes) ->
                    WhatsNewSheet(
                        version = ver,
                        notes = notes,
                        onDismiss = {
                            AppSettings.setLastSeenVersionCode(this@MainActivity, BuildConfig.VERSION_CODE)
                            AppSettings.clearPendingWhatsNew(this@MainActivity)
                            whatsNew = null
                        },
                    )
                }
            }
        }
    }

    /**
     * Debug-build-only headless entry point for the AA TLS receiver, so it can
     * be driven over adb rather than by tapping Developer Tools:
     *
     *   adb shell am start -n io.github.xxyrul.easyautolink/dev.caraalink.MainActivity --es aa_tls start \
     *       [--es aa_mode dial|listen] [--es aa_role server|client|auto] \
     *       [--ei aa_port 5277] [--es aa_host 127.0.0.1]
     *
     *   adb shell am start -n io.github.xxyrul.easyautolink/dev.caraalink.MainActivity --es aa_tls stop
     *
     * Refuses to do anything outside a debuggable build, so a release APK
     * can't be poked into opening a listener from the shell.
     */
    private fun maybeStartAaTls(intent: Intent?) {
        val probe = intent?.getStringExtra("aa_probe")
        if (probe != null) {
            if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                when (probe) {
                    "stop" -> { AaVersionProbe.active?.stop(); AaSessionProbe.active?.stop() }
                    "session" -> if (AaSessionProbe.active == null) {
                        val cfg = AaSessionProbe.Config(
                            versionMajor = intent.getIntExtra("aa_vmajor", -1).takeIf { it >= 0 },
                            versionMinor = intent.getIntExtra("aa_vminor", -1).takeIf { it >= 0 },
                        )
                        AaSessionProbe(this, cfg).start()
                    }
                    else -> if (AaVersionProbe.active == null) AaVersionProbe(this).start()
                }
            }
            return
        }

        val op = intent?.getStringExtra("aa_tls") ?: return
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable) {
            Log.w(TAG, "aa_tls='$op' ignored: not a debuggable build")
            return
        }

        if (op == "stop") {
            Log.i(TAG, "aa_tls: stopping receiver")
            AaTlsReceiver.active?.stop()
            Toast.makeText(this, "AA TLS receiver stopped", Toast.LENGTH_SHORT).show()
            return
        }

        if (AaTlsReceiver.active != null) {
            Log.w(TAG, "aa_tls: receiver already running, ignoring '$op'")
            Toast.makeText(this, "AA TLS receiver already running", Toast.LENGTH_SHORT).show()
            return
        }

        val mode = when (intent.getStringExtra("aa_mode")?.lowercase()) {
            "listen" -> AaTlsReceiver.Mode.LISTEN
            else -> AaTlsReceiver.Mode.DIAL
        }
        val role = when (intent.getStringExtra("aa_role")?.lowercase()) {
            "server" -> AaTlsReceiver.TlsRole.SERVER
            "client" -> AaTlsReceiver.TlsRole.CLIENT
            else -> AaTlsReceiver.TlsRole.AUTO
        }
        val config = AaTlsReceiver.Config(
            mode = mode,
            host = intent.getStringExtra("aa_host") ?: "127.0.0.1",
            port = intent.getIntExtra("aa_port", 5277),
            tlsRole = role,
        )
        Log.i(TAG, "aa_tls: starting receiver $config")
        AaTlsReceiver(this, config).start()
        Toast.makeText(this, "AA TLS receiver: ${mode.name}/${role.name}", Toast.LENGTH_SHORT).show()
    }

    private fun maybeAutoStartOnAttach(intent: Intent?, recreated: Boolean = false) {
        if (intent?.action != UsbManager.ACTION_USB_ACCESSORY_ATTACHED) return
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (dev.caraalink.ui.isRepeatedAttach(recreated || fromRecents, dev.caraalink.connection.ConnectionStateHolder.snapshot)) return
        @Suppress("DEPRECATION")
        val accessory = intent.getParcelableExtra<UsbAccessory>(UsbManager.EXTRA_ACCESSORY) ?: return
        Log.i(TAG, "maybeAutoStartOnAttach: launched via attach intent, starting car session")
        val serviceIntent = Intent(this, UsbLinkForegroundService::class.java)
            .setAction(UsbLinkForegroundService.ACTION_START_SESSION)
            .putExtra(UsbManager.EXTRA_ACCESSORY, accessory)
        runCatching { startForegroundService(serviceIntent) }
    }

    override fun onStart() {
        super.onStart()
        val canScan = checkSelfPermission(dev.caraalink.ui.NEARBY_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (canScan && dev.caraalink.ui.shouldAutoConnect(dev.caraalink.connection.ConnectionStateHolder.snapshot, AppSettings.wirelessCar(this) != null)) {
            dev.caraalink.ui.startWireless(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Log.i(TAG, "onNewIntent: action=${intent.action}")
        if (intent.getStringExtra(EXTRA_OPEN_SCREEN) == "updates") {
            pendingScreen = Screen.UPDATES
        }
        maybeAutoStartOnAttach(intent)
        maybeStartAaTls(intent)
    }
}
