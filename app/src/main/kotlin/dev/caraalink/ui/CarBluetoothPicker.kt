package dev.caraalink.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import dev.caraalink.wireless.CarBluetoothManager

class BtPickerController(
    val launch: () -> Unit,
    val dialog: @Composable () -> Unit,
)

/**
 * Provides a Bluetooth car picker that shows already-paired devices first in a compact,
 * scrollable dialog, with an optional CompanionDeviceManager nearby scan on Android 12+.
 */
@Composable
fun rememberBtPicker(onSelected: (name: String, address: String) -> Unit): BtPickerController {
    val context = LocalContext.current
    var showPairedDialog by remember { mutableStateOf(false) }
    var pairedDevices by remember { mutableStateOf(emptyList<CarBluetoothManager.PairedBtDevice>()) }

    val openPairedDialog = {
        pairedDevices = CarBluetoothManager.listPairedDevices(context)
        showPairedDialog = true
    }

    val cdmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val device = CarBluetoothManager.parseAssociationResult(context, result.data)
            if (device != null) {
                val previous = AppSettings.btCarAddress(context)
                if (previous != null && !previous.equals(device.address, ignoreCase = true)) {
                    CarBluetoothManager.stopObserving(context, previous)
                }
                AppSettings.setBtCar(context, device.name, device.address)
                AppSettings.setBtAutoStartEnabled(context, true)
                CarBluetoothManager.startObserving(context, device.address)
                onSelected(device.name, device.address)
            }
        }
    }

    val startCdmScan = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            CarBluetoothManager.requestAssociation(
                context = context,
                onIntentSender = { sender ->
                    cdmLauncher.launch(IntentSenderRequest.Builder(sender).build())
                },
                onError = { err ->
                    if (!CarBluetoothManager.isUserCancellation(err)) {
                        Toast.makeText(context, R.string.settings_bt_scan_failed, Toast.LENGTH_SHORT).show()
                        openPairedDialog()
                    }
                },
            )
        } else {
            openPairedDialog()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        openPairedDialog()
    }

    val launch: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !CarBluetoothManager.hasBluetoothConnectPermission(context)) {
            permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            openPairedDialog()
        }
    }

    val dialog: @Composable () -> Unit = {
        if (showPairedDialog) {
            AlertDialog(
                onDismissRequest = { showPairedDialog = false },
                title = { Text(stringResource(R.string.settings_bt_pick)) },
                text = {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    R.string.settings_bt_dialog_hint_cdm
                                } else {
                                    R.string.settings_bt_dialog_hint
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (pairedDevices.isEmpty()) {
                            Text(
                                stringResource(R.string.settings_bt_none),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                pairedDevices.forEach { device ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val previous = AppSettings.btCarAddress(context)
                                                if (previous != null && !previous.equals(device.address, ignoreCase = true)) {
                                                    CarBluetoothManager.stopObserving(context, previous)
                                                }
                                                AppSettings.setBtCar(context, device.name, device.address)
                                                AppSettings.setBtAutoStartEnabled(context, true)
                                                if (CarBluetoothManager.isAssociated(context, device.address)) {
                                                    CarBluetoothManager.startObserving(context, device.address)
                                                }
                                                onSelected(device.name, device.address)
                                                showPairedDialog = false
                                            }
                                            .padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bluetooth,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(device.name, style = MaterialTheme.typography.bodyLarge)
                                            Text(
                                                device.address,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                dismissButton = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    {
                        TextButton(onClick = {
                            showPairedDialog = false
                            startCdmScan()
                        }) {
                            Text(stringResource(R.string.settings_bt_scan_nearby))
                        }
                    }
                } else {
                    null
                },
                confirmButton = {
                    TextButton(onClick = { showPairedDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }

    return BtPickerController(launch = launch, dialog = dialog)
}
