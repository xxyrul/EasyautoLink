package dev.caraalink.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.caraalink.MainActivity
import dev.caraalink.R
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.aa.HeadUnitAutoStarter
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.connection.WirelessPhase
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.isCarConnected

/**
 * Phase 2 — Quick Settings Tile for 1-swipe live status and instant connect / disconnect /
 * Android Auto Head Unit Server startup from the notification shade.
 */
class EasyautoLinkTileService : TileService() {

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var serverUp = true

    private val stateListener: (ConnectionSnapshot) -> Unit = { snap ->
        main.post { applyTile(snap, serverUp) }
    }

    override fun onStartListening() {
        super.onStartListening()
        ConnectionStateHolder.addListener(stateListener)
        applyTile(ConnectionStateHolder.snapshot, serverUp)
        Thread({
            val listening = AndroidAutoServer.isRunning()
            serverUp = listening
            main.post { applyTile(ConnectionStateHolder.snapshot, listening) }
        }, "QsTileServerCheck").start()
    }

    override fun onStopListening() {
        ConnectionStateHolder.removeListener(stateListener)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val snap = ConnectionStateHolder.snapshot
        val active = snap.phase.isCarConnected() || snap.wireless in setOf(
            WirelessPhase.SEARCHING,
            WirelessPhase.CONNECTING,
            WirelessPhase.RECONNECTING,
        )
        if (active) {
            runCatching {
                startService(Intent(this, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_STOP))
            }
            return
        }

        if (!serverUp) {
            val unlockAction = Runnable {
                Thread({
                    val outcome = HeadUnitAutoStarter.ensureServerRunning(
                        applicationContext,
                        HeadUnitAutoStarter.Trigger.TILE,
                    )
                    if (outcome == HeadUnitAutoStarter.Outcome.STARTED_VIA_SHIZUKU ||
                        outcome == HeadUnitAutoStarter.Outcome.STARTED_VIA_AUTO_TAP ||
                        outcome == HeadUnitAutoStarter.Outcome.ALREADY_RUNNING
                    ) {
                        serverUp = true
                        main.post { applyTile(ConnectionStateHolder.snapshot, true) }
                    }
                }, "QsTileAutoStart").start()
            }
            if (isLocked) unlockAndRun(unlockAction) else unlockAction.run()
            return
        }

        val remembered = AppSettings.wirelessCar(this)
        if (remembered != null) {
            val intent = Intent(this, UsbLinkForegroundService::class.java)
                .setAction(UsbLinkForegroundService.ACTION_START_WIRELESS)
                .putExtra(UsbLinkForegroundService.EXTRA_CAR_ADDRESS, remembered.address)
                .putExtra(UsbLinkForegroundService.EXTRA_CAR_NAME, remembered.name)
            runCatching { startForegroundService(intent) }
        } else {
            val launch = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            launchAndCollapse(launch)
        }
    }

    private fun launchAndCollapse(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                QS_LAUNCH_REQ_CODE,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    private fun applyTile(snap: ConnectionSnapshot, serverListening: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        when {
            snap.phase == ConnectionPhase.STREAMING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = when (snap.link) {
                    CarLink.CABLE -> getString(R.string.tile_connected_usb)
                    CarLink.WIRELESS -> getString(R.string.tile_connected_wireless)
                    CarLink.NONE -> getString(R.string.tile_connected)
                }
            }
            snap.wireless in setOf(WirelessPhase.SEARCHING, WirelessPhase.CONNECTING, WirelessPhase.RECONNECTING) ||
                snap.phase == ConnectionPhase.ATTACHED ||
                snap.phase == ConnectionPhase.RECONNECTING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = getString(R.string.tile_connecting)
            }
            !serverListening -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_server_off)
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_ready)
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val QS_LAUNCH_REQ_CODE = 7701
    }
}
