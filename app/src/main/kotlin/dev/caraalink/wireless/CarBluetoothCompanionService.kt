package dev.caraalink.wireless

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings

/**
 * Android 12+ CompanionDeviceService notified by the OS when the car's Bluetooth appears or disappears.
 * Companion apps are exempted from background foreground-service start restrictions.
 */
@RequiresApi(Build.VERSION_CODES.S)
class CarBluetoothCompanionService : CompanionDeviceService() {

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        val address = associationInfo.deviceMacAddress?.toString() ?: return
        dispatch(UsbLinkForegroundService.ACTION_BT_CONNECTED, address)
    }

    @Deprecated("Deprecated in Java")
    override fun onDeviceAppeared(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            dispatch(UsbLinkForegroundService.ACTION_BT_CONNECTED, address)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        val address = associationInfo.deviceMacAddress?.toString() ?: return
        dispatch(UsbLinkForegroundService.ACTION_BT_DISCONNECTED, address)
    }

    @Deprecated("Deprecated in Java")
    override fun onDeviceDisappeared(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            dispatch(UsbLinkForegroundService.ACTION_BT_DISCONNECTED, address)
        }
    }

    private fun dispatch(action: String, address: String) {
        val enabled = AppSettings.btAutoStartEnabled(this)
        val target = AppSettings.btCarAddress(this)
        val hasCar = AppSettings.wirelessCar(this) != null
        val snapshot = ConnectionStateHolder.snapshot

        when (action) {
            UsbLinkForegroundService.ACTION_BT_CONNECTED -> {
                if (!AutoStartPolicy.shouldAutoStartWireless(enabled, address, target, hasCar, snapshot)) {
                    Log.d(TAG, "Ignoring CDM $action for $address (policy denied)")
                    return
                }
            }
            UsbLinkForegroundService.ACTION_BT_DISCONNECTED -> {
                if (!AutoStartPolicy.shouldScheduleDisconnectStop(
                        enabled,
                        address,
                        target,
                        snapshot,
                        keepActiveWhileStreaming = AppSettings.btKeepActiveWhileStreaming(this),
                    )
                ) {
                    return
                }
            }
        }

        Log.i(TAG, "CDM event $action for $address")
        val intent = Intent(this, UsbLinkForegroundService::class.java)
            .setAction(action)
            .putExtra(UsbLinkForegroundService.EXTRA_BT_ADDRESS, address)
        runCatching {
            if (action == UsbLinkForegroundService.ACTION_BT_CONNECTED) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }.onFailure {
            Log.w(TAG, "Failed to dispatch $action to UsbLinkForegroundService", it)
        }
    }

    companion object {
        private const val TAG = "CarBtCompanionService"
    }
}
