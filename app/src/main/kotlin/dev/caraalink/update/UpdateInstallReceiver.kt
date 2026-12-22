package dev.caraalink.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log

/** Receives PackageInstaller session commit callbacks and forwards them to UpdateManager. */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }.onFailure {
                        Log.w(TAG, "Failed to start PackageInstaller confirmation intent", it)
                        UpdateManager.onInstallFailed("Unable to launch installer: ${it.message}")
                    }
                } else {
                    UpdateManager.onInstallFailed("Installer confirmation missing")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Log.i(TAG, "Update installed successfully")
                UpdateManager.onInstallSucceeded()
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Installation failed (code $status)"
                Log.w(TAG, "Update install failed: $msg")
                UpdateManager.onInstallFailed(msg)
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstallReceiver"
    }
}
