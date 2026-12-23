package dev.caraalink.shizuku

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import moe.shizuku.api.BinderContainer

/**
 * ContentProvider at `${applicationId}.shizuku` that receives the Shizuku server's Binder
 * whenever Shizuku is running. Protected by `INTERACT_ACROSS_USERS_FULL` so only shell/root
 * (Shizuku server) can invoke `sendBinder`.
 */
class EasyautoLinkShizukuProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (extras == null) return null
        extras.classLoader = BinderContainer::class.java.classLoader
        return when (method) {
            METHOD_SEND_BINDER -> {
                val container = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(EXTRA_BINDER, BinderContainer::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable(EXTRA_BINDER)
                }
                val binder = container?.binder
                val pkg = context?.packageName
                if (binder != null && !pkg.isNullOrBlank()) {
                    Log.i(TAG, "Received Shizuku binder for $pkg")
                    ShizukuClient.onBinderReceived(binder, pkg)
                }
                Bundle()
            }
            METHOD_GET_BINDER -> {
                val binder = ShizukuClient.currentBinder() ?: return null
                Bundle().apply { putParcelable(EXTRA_BINDER, BinderContainer(binder)) }
            }
            else -> null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val TAG = "EasyautoShizukuProv"
        const val METHOD_SEND_BINDER = "sendBinder"
        const val METHOD_GET_BINDER = "getBinder"
        const val EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER"
    }
}
