package dev.caraalink.wireless

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings

/**
 * Fallback Bluetooth ACL receiver for Android 10–11 (and API 31+ when the device isn't CDM-associated).
 */
class CarBluetoothReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED && action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return

        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return

        val address = runCatching { device.address }.getOrNull() ?: return
        // On Android 12+, let CarBluetoothCompanionService handle CDM-associated devices without duplicating events.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && CarBluetoothManager.isAssociated(context, address)) {
            return
        }

        val enabled = AppSettings.btAutoStartEnabled(context)
        val target = AppSettings.btCarAddress(context)
        val hasCar = AppSettings.wirelessCar(context) != null
        val snapshot = ConnectionStateHolder.snapshot

        when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (!AutoStartPolicy.shouldAutoStartWireless(enabled, address, target, hasCar, snapshot)) return
                Log.i(TAG, "BT ACL connected ($address) -- requesting wireless auto-start")
                val svc = Intent(context, UsbLinkForegroundService::class.java)
                    .setAction(UsbLinkForegroundService.ACTION_BT_CONNECTED)
                    .putExtra(UsbLinkForegroundService.EXTRA_BT_ADDRESS, address)
                runCatching { context.startForegroundService(svc) }.onFailure {
                    Log.w(TAG, "Unable to start foreground service from BT receiver", it)
                }
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (!AutoStartPolicy.shouldScheduleDisconnectStop(
                        enabled,
                        address,
                        target,
                        snapshot,
                        keepActiveWhileStreaming = AppSettings.btKeepActiveWhileStreaming(context),
                    )
                ) return
                Log.i(TAG, "BT ACL disconnected ($address) -- scheduling grace stop")
                val svc = Intent(context, UsbLinkForegroundService::class.java)
                    .setAction(UsbLinkForegroundService.ACTION_BT_DISCONNECTED)
                    .putExtra(UsbLinkForegroundService.EXTRA_BT_ADDRESS, address)
                runCatching { context.startService(svc) }
            }
        }
    }

    companion object {
        private const val TAG = "CarBluetoothReceiver"
    }
}
