package dev.caraalink.update

import android.content.Context

/** Compatibility shim delegating to [UpdateVerifier] and [UpdateManager] on xxyrul/EasyautoLink. */
object UpdateChecker {

    fun checkIfDue(context: Context) = UpdateManager.checkIfDue(context)

    fun checkNow(context: Context, manual: Boolean) = UpdateManager.checkNow(context, manual)

    internal fun isNewer(latest: String, installed: String): Boolean =
        UpdateVerifier.isNewer(latest, installed)
}
