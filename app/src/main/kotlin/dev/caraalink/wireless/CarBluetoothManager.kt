package dev.caraalink.wireless

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import java.util.regex.Pattern

/**
 * Manages pairing/observing the car's Bluetooth device for background wireless auto-start.
 * Uses CompanionDeviceManager on Android 12+ and bonded-device list + ACL receiver on Android 10–11.
 */
object CarBluetoothManager {

    private const val TAG = "CarBluetoothManager"

    data class PairedBtDevice(val name: String, val address: String)

    fun hasBluetoothConnectPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun listPairedDevices(context: Context): List<PairedBtDevice> {
        if (!hasBluetoothConnectPermission(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty()
                .map { PairedBtDevice(name = it.name ?: it.address, address = it.address) }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** True if CompanionDeviceManager already holds an association matching [address]. */
    fun isAssociated(context: Context, address: String?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || address.isNullOrBlank()) return false
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cdm.myAssociations.any { AutoStartPolicy.addressesMatch(it.deviceMacAddress?.toString(), address) }
            } else {
                @Suppress("DEPRECATION")
                cdm.associations.any { AutoStartPolicy.addressesMatch(it, address) }
            }
        }.getOrDefault(false)
    }

    internal fun isUserCancellation(error: String?): Boolean {
        if (error.isNullOrBlank()) return true
        val lower = error.lowercase()
        return "cancel" in lower || "reject" in lower
    }

    /** Launches the system CompanionDeviceManager Bluetooth chooser on Android 12+. */
    fun requestAssociation(
        context: Context,
        onIntentSender: (IntentSender) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            onError("CompanionDeviceManager requires Android 12+")
            return
        }
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        if (cdm == null) {
            onError("CompanionDeviceManager unavailable")
            return
        }
        val request = AssociationRequest.Builder()
            .addDeviceFilter(
                BluetoothDeviceFilter.Builder()
                    .setNamePattern(Pattern.compile(".+"))
                    .build(),
            )
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                onIntentSender(intentSender)
            }

            @Deprecated("Deprecated in Java")
            override fun onDeviceFound(chooserLauncher: IntentSender) {
                onIntentSender(chooserLauncher)
            }

            override fun onFailure(error: CharSequence?) {
                onError(error?.toString() ?: "Association failed")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            cdm.associate(request, context.mainExecutor, callback)
        } else {
            cdm.associate(request, callback, Handler(Looper.getMainLooper()))
        }
    }

    /** Extracts the selected device name and MAC address from a CDM chooser ActivityResult Intent. */
    @SuppressLint("MissingPermission")
    fun parseAssociationResult(context: Context, data: Intent?): PairedBtDevice? {
        if (data == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val info = data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
            val addr = info?.deviceMacAddress?.toString()
            if (!addr.isNullOrBlank()) {
                val label = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: addr
                return PairedBtDevice(label, addr)
            }
        }
        @Suppress("DEPRECATION")
        val legacyDevice = data.getParcelableExtra<BluetoothDevice>(CompanionDeviceManager.EXTRA_DEVICE)
        if (legacyDevice != null) {
            val name = if (hasBluetoothConnectPermission(context)) legacyDevice.name ?: legacyDevice.address else legacyDevice.address
            return PairedBtDevice(name, legacyDevice.address)
        }
        return null
    }

    fun startObserving(context: Context, address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        runCatching {
            cdm.startObservingDevicePresence(address)
            Log.i(TAG, "Started observing companion device presence: $address")
        }.onFailure {
            Log.w(TAG, "startObservingDevicePresence failed for $address", it)
        }
    }

    fun stopObserving(context: Context, address: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || address.isNullOrBlank()) return
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        runCatching {
            cdm.stopObservingDevicePresence(address)
            Log.i(TAG, "Stopped observing companion device presence: $address")
        }.onFailure {
            Log.w(TAG, "stopObservingDevicePresence failed for $address", it)
        }
    }

    fun isBatteryUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(listIntent) }.onFailure {
            runCatching { context.startActivity(fallback) }
        }
    }
}
