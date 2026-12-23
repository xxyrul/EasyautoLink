package dev.caraalink.aa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.caraalink.settings.AppSettings
import dev.caraalink.update.UpdateManager
import dev.caraalink.wireless.CarBluetoothManager

/**
 * Phase 2 — Runs after phone reboot (`BOOT_COMPLETED`) or app update (`MY_PACKAGE_REPLACED`):
 * 1. Re-arms periodic background update checks and CompanionDevice Bluetooth observation.
 * 2. Checks whether Android Auto's Head Unit Server (`127.0.0.1:5277`) is down and either
 *    starts it automatically (Shizuku / Accessibility on unlock) or posts a 1-tap reminder
 *    before the user even gets in the car.
 */
class BootRecoveryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val appContext = context.applicationContext
        Log.i(TAG, "Received $action; restoring schedules and checking AA server")

        runCatching { UpdateManager.syncBackgroundSchedule(appContext) }
        if (AppSettings.btAutoStartEnabled(appContext)) {
            AppSettings.btCarAddress(appContext)?.let { addr ->
                runCatching { CarBluetoothManager.startObserving(appContext, addr) }
            }
        }

        if (!AppSettings.bootServerCheckEnabled(appContext) || !AppSettings.setupComplete(appContext)) {
            return
        }

        val pending = goAsync()
        Thread({
            try {
                // Brief settle delay so Android Auto / Shizuku services finish boot init.
                runCatching { Thread.sleep(3_500L) }
                HeadUnitAutoStarter.ensureServerRunning(appContext, HeadUnitAutoStarter.Trigger.BOOT)
            } finally {
                pending.finish()
            }
        }, "BootRecoveryCheck").start()
    }

    companion object {
        private const val TAG = "BootRecoveryReceiver"
    }
}
