package dev.caraalink.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY_SHELL,
    READY_ROOT,
}

enum class RootStatus {
    UNAVAILABLE,
    AVAILABLE_UNGRANTED,
    GRANTED,
}

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
) {
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * Lightweight, zero-dependency Shizuku v11-v13 Binder client + direct `su` fallback.
 *
 * Speaks Shizuku's documented `moe.shizuku.server.IShizukuService` and `IRemoteProcess`
 * Binder protocols directly without requiring external Maven artifacts.
 */
object ShizukuClient {

    private const val TAG = "ShizukuClient"
    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    const val PERMISSION_REQUEST_CODE = 4201

    private const val SERVICE_DESCRIPTOR = "moe.shizuku.server.IShizukuService"
    private const val APP_DESCRIPTOR = "moe.shizuku.server.IShizukuApplication"
    private const val PROCESS_DESCRIPTOR = "moe.shizuku.server.IRemoteProcess"

    private const val SERVER_API_VERSION = 13
    private const val ATTACH_ARG_API_VERSION = "shizuku:attach-api-version"
    private const val ATTACH_ARG_PACKAGE_NAME = "shizuku:attach-package-name"
    private const val REPLY_SERVER_UID = "shizuku:attach-reply-uid"
    private const val REPLY_PERMISSION_GRANTED = "shizuku:attach-reply-permission-granted"
    private const val PERMISSION_REPLY_ALLOWED = "shizuku:request-permission-reply-allowed"

    // AIDL transaction codes (FIRST_CALL_TRANSACTION = 1 + explicit method index in IShizukuService.aidl)
    private const val TXN_GET_UID = IBinder.FIRST_CALL_TRANSACTION + 3          // 4
    private const val TXN_NEW_PROCESS = IBinder.FIRST_CALL_TRANSACTION + 7      // 8
    private const val TXN_ATTACH_V11 = 14
    private const val TXN_REQUEST_PERMISSION = IBinder.FIRST_CALL_TRANSACTION + 14 // 15
    private const val TXN_CHECK_SELF_PERMISSION = IBinder.FIRST_CALL_TRANSACTION + 15 // 16
    private const val TXN_ATTACH_V13 = IBinder.FIRST_CALL_TRANSACTION + 17      // 18

    // IShizukuApplication.aidl transaction codes
    private const val APP_TXN_BIND_APPLICATION = IBinder.FIRST_CALL_TRANSACTION + 1 // 2
    private const val APP_TXN_DISPATCH_PERM_RESULT = IBinder.FIRST_CALL_TRANSACTION + 2 // 3

    // IRemoteProcess.aidl transaction codes (1-based sequential)
    private const val PROC_TXN_GET_INPUT_STREAM = IBinder.FIRST_CALL_TRANSACTION + 1 // 2
    private const val PROC_TXN_GET_ERROR_STREAM = IBinder.FIRST_CALL_TRANSACTION + 2 // 3
    private const val PROC_TXN_WAIT_FOR = IBinder.FIRST_CALL_TRANSACTION + 3         // 4
    private const val PROC_TXN_DESTROY = IBinder.FIRST_CALL_TRANSACTION + 5          // 6
    private const val PROC_TXN_WAIT_FOR_TIMEOUT = IBinder.FIRST_CALL_TRANSACTION + 7 // 8

    @Volatile private var remoteBinder: IBinder? = null
    @Volatile private var attachedBinder: IBinder? = null
    @Volatile private var serverUid: Int = -1
    @Volatile private var permissionGranted: Boolean = false
    @Volatile private var lastPackageName: String? = null
    @Volatile var lastDiagnostic: String? = null
        private set

    private val binderLock = Any()

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _rootStatus = MutableStateFlow(
        if (isRootBinaryAvailable()) RootStatus.AVAILABLE_UNGRANTED else RootStatus.UNAVAILABLE,
    )
    val rootStatus: StateFlow<RootStatus> = _rootStatus.asStateFlow()

    private val deathRecipient = IBinder.DeathRecipient {
        Log.i(TAG, "Shizuku binder died")
        synchronized(binderLock) {
            remoteBinder = null
            attachedBinder = null
            serverUid = -1
            permissionGranted = false
            lastDiagnostic = "Shizuku binder died"
            _status.value = ShizukuStatus.NOT_RUNNING
        }
    }

    private val applicationBinder = object : Binder(APP_DESCRIPTOR) {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return when (code) {
                APP_TXN_BIND_APPLICATION -> {
                    data.enforceInterface(APP_DESCRIPTOR)
                    val bundle = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    if (bundle != null) {
                        val uid = bundle.getInt(REPLY_SERVER_UID, serverUid)
                        val granted = bundle.getBoolean(REPLY_PERMISSION_GRANTED, permissionGranted)
                        serverUid = uid
                        permissionGranted = granted
                        lastDiagnostic = "bindApplication(uid=$uid, granted=$granted)"
                        Log.i(TAG, "Shizuku bindApplication callback: uid=$uid granted=$granted")
                        publishConnectedStatus()
                    }
                    true
                }
                APP_TXN_DISPATCH_PERM_RESULT -> {
                    data.enforceInterface(APP_DESCRIPTOR)
                    val reqCode = data.readInt()
                    val bundle = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    if (bundle != null) {
                        val allowed = bundle.getBoolean(PERMISSION_REPLY_ALLOWED, false)
                        permissionGranted = allowed
                        lastDiagnostic = "permissionResult(code=$reqCode, allowed=$allowed)"
                        Log.i(TAG, "Shizuku permission result: reqCode=$reqCode allowed=$allowed")
                        if (allowed && serverUid < 0) {
                            currentBinder()?.let { b ->
                                runCatching { serverUid = queryUid(b) }
                                    .onFailure { Log.w(TAG, "queryUid after perm grant failed", it) }
                            }
                        }
                        publishConnectedStatus()
                    }
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    fun currentBinder(): IBinder? = remoteBinder?.takeIf { it.pingBinder() }

    fun isManagerInstalled(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(MANAGER_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(MANAGER_PACKAGE, 0)
        }
        true
    }.getOrDefault(false)

    fun currentServerUid(): Int = serverUid

    fun refreshStatus(context: Context): ShizukuStatus {
        lastPackageName = context.packageName
        val binder = currentBinder()
        if (binder == null) {
            val next = if (isManagerInstalled(context)) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
            _status.value = next
            return next
        }
        synchronized(binderLock) {
            queryLiveStateLocked(binder, context.packageName)
            publishConnectedStatus()
        }
        return _status.value
    }

    fun isReady(): Boolean {
        val binder = currentBinder() ?: return false
        val current = _status.value
        if (current == ShizukuStatus.READY_SHELL || current == ShizukuStatus.READY_ROOT) return true
        // User may have toggled "Allow" directly inside the Shizuku Manager app without a
        // callback to our process — re-check live permission when a binder is already alive.
        synchronized(binderLock) {
            queryLiveStateLocked(binder, lastPackageName)
            publishConnectedStatus()
        }
        val refreshed = _status.value
        return refreshed == ShizukuStatus.READY_SHELL || refreshed == ShizukuStatus.READY_ROOT
    }

    fun isRunningAsRoot(): Boolean = isReady() && serverUid == 0

    internal fun onBinderReceived(binder: IBinder, packageName: String) {
        synchronized(binderLock) {
            lastPackageName = packageName
            if (remoteBinder === binder && attachedBinder === binder && binder.pingBinder()) {
                Log.d(TAG, "Ignoring duplicate sendBinder for already-attached binder")
                queryLiveStateLocked(binder, packageName)
                publishConnectedStatus()
                return
            }
            remoteBinder?.let { runCatching { it.unlinkToDeath(deathRecipient, 0) } }
            remoteBinder = binder
            attachedBinder = null
            runCatching { binder.linkToDeath(deathRecipient, 0) }
                .onFailure { Log.w(TAG, "linkToDeath failed", it) }

            attachLocked(binder, packageName)
            queryLiveStateLocked(binder, packageName)
            publishConnectedStatus()
            Log.i(
                TAG,
                "onBinderReceived complete: status=${_status.value} uid=$serverUid granted=$permissionGranted diag=$lastDiagnostic",
            )
        }
    }

    private fun attachLocked(binder: IBinder, packageName: String): Boolean {
        val v13 = runCatching { attachV13(binder, packageName) }
        if (v13.getOrDefault(false)) {
            attachedBinder = binder
            lastDiagnostic = "attachV13 ok"
            Log.i(TAG, "attachV13 succeeded for $packageName")
            return true
        }
        v13.exceptionOrNull()?.let { Log.w(TAG, "attachV13 failed: ${it.javaClass.simpleName}: ${it.message}") }

        val v11 = runCatching { attachV11(binder, packageName) }
        if (v11.getOrDefault(false)) {
            attachedBinder = binder
            lastDiagnostic = "attachV11 ok"
            Log.i(TAG, "attachV11 succeeded for $packageName")
            return true
        }
        v11.exceptionOrNull()?.let {
            lastDiagnostic = "attach failed: ${it.javaClass.simpleName}: ${it.message}"
            Log.w(TAG, "attachV11 failed: ${it.javaClass.simpleName}: ${it.message}")
        } ?: run {
            lastDiagnostic = "attach returned false"
            Log.w(TAG, "attachApplication returned false")
        }
        return false
    }

    /**
     * Queries `checkSelfPermission()` FIRST (never `getUid()` first, because `getUid()` throws
     * SecurityException when ungranted and would abort before checking permission). If the server
     * reports we aren't attached yet, automatically re-attaches and retries once.
     */
    private fun queryLiveStateLocked(binder: IBinder, packageName: String?) {
        var permResult = runCatching { querySelfPermission(binder) }
        if (permResult.isFailure && !packageName.isNullOrBlank()) {
            val err = permResult.exceptionOrNull()
            Log.w(TAG, "checkSelfPermission failed (${err?.javaClass?.simpleName}: ${err?.message}); re-attaching")
            if (attachLocked(binder, packageName)) {
                permResult = runCatching { querySelfPermission(binder) }
            }
        }
        permResult
            .onSuccess { granted ->
                permissionGranted = granted
                if (granted) {
                    runCatching { queryUid(binder) }
                        .onSuccess { uid ->
                            serverUid = uid
                            lastDiagnostic = "ready uid=$uid"
                        }
                        .onFailure { e ->
                            lastDiagnostic = "getUid failed: ${e.javaClass.simpleName}: ${e.message}"
                            Log.w(TAG, "queryUid failed after granted=true", e)
                        }
                } else {
                    lastDiagnostic = "permission not granted in Shizuku"
                }
            }
            .onFailure { e ->
                lastDiagnostic = "checkSelfPermission failed: ${e.javaClass.simpleName}: ${e.message}"
                Log.w(TAG, "querySelfPermission failed", e)
            }
    }

    fun requestPermission(requestCode: Int = PERMISSION_REQUEST_CODE): Boolean {
        val binder = currentBinder() ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeInt(requestCode)
            binder.transact(TXN_REQUEST_PERMISSION, data, reply, 0)
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "requestPermission failed", t)
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun openShizukuApp(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(MANAGER_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            return runCatching { context.startActivity(launch) }.isSuccess
        }
        val play = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(play) }.isSuccess
    }

    /** Executes a shell command via Shizuku's `newProcess` Binder IPC. */
    fun exec(vararg cmd: String, timeoutMs: Long = 5_000L): ShellResult? {
        val binder = currentBinder() ?: return null
        if (!isReady()) {
            Log.w(TAG, "exec skipped: Shizuku not ready (status=${_status.value} diag=$lastDiagnostic)")
            return null
        }
        val procBinder = runCatching { newRemoteProcess(binder, cmd) }
            .onFailure {
                lastDiagnostic = "newProcess failed: ${it.javaClass.simpleName}: ${it.message}"
                Log.w(TAG, "newRemoteProcess failed for ${cmd.joinToString(" ")}", it)
            }
            .getOrNull() ?: return null
        return try {
            val stdoutPfd = readPfd(procBinder, PROC_TXN_GET_INPUT_STREAM)
            val stderrPfd = readPfd(procBinder, PROC_TXN_GET_ERROR_STREAM)
            var outText = ""
            var errText = ""
            val outThread = Thread { outText = drainPfd(stdoutPfd) }.apply { start() }
            val errThread = Thread { errText = drainPfd(stderrPfd) }.apply { start() }
            val finished = waitForTimeout(procBinder, timeoutMs)
            val exitCode = if (finished) waitFor(procBinder) else -1
            if (!finished) destroyProcess(procBinder)
            outThread.join(1_000L)
            errThread.join(1_000L)
            ShellResult(exitCode, outText.trim(), errText.trim())
        } catch (t: Throwable) {
            lastDiagnostic = "exec failed: ${t.javaClass.simpleName}: ${t.message}"
            Log.w(TAG, "Shizuku exec failed for ${cmd.joinToString(" ")}", t)
            runCatching { destroyProcess(procBinder) }
            null
        }
    }

    /** Checks standard paths and PATH for a `su` binary (non-invasive, never prompts). */
    fun isRootBinaryAvailable(): Boolean {
        val staticPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
        )
        if (staticPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }) return true
        val envPath = System.getenv("PATH").orEmpty()
        return envPath.split(':').any { dir ->
            dir.isNotBlank() && runCatching { File(dir, "su").exists() }.getOrDefault(false)
        }
    }

    fun isRootGranted(): Boolean = _rootStatus.value == RootStatus.GRANTED

    /**
     * Cold-start / post-reboot root check: only executes `su -c id` when the user has previously
     * authorized root access (or explicitly chosen Root mode), so non-root users never trigger `su`.
     */
    fun ensureRootVerifiedIfAuthorized(context: Context): Boolean {
        if (isRootGranted()) return true
        val mode = dev.caraalink.settings.AppSettings.headUnitStartMode(context)
        val allowed = mode == dev.caraalink.settings.AppSettings.HeadUnitStartMode.ROOT_DIRECT ||
            (dev.caraalink.settings.AppSettings.rootDirectStartEnabled(context) &&
                dev.caraalink.settings.AppSettings.rootAutoStartAuthorized(context))
        if (!allowed) return false
        return requestOrVerifyRootAccess(timeoutMs = 5_000L) == RootStatus.GRANTED
    }

    /**
     * Runs `su -c id` off the main thread. On Magisk this triggers the Superuser grant dialog;
     * on KernelSU / APatch it succeeds once EasyautoLink is granted in the root manager.
     */
    fun requestOrVerifyRootAccess(timeoutMs: Long = 10_000L): RootStatus {
        val res = execRoot("id", timeoutMs = timeoutMs)
        val granted = res != null && res.isSuccess && res.stdout.contains("uid=0")
        val next = when {
            granted -> RootStatus.GRANTED
            isRootBinaryAvailable() -> RootStatus.AVAILABLE_UNGRANTED
            else -> RootStatus.UNAVAILABLE
        }
        _rootStatus.value = next
        return next
    }

    fun execRoot(shellCommand: String, timeoutMs: Long = 5_000L): ShellResult? {
        return runCatching {
            val proc = ProcessBuilder("su", "-c", shellCommand).start()
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return ShellResult(-1, "", "timeout")
            }
            val out = proc.inputStream.bufferedReader().use { it.readText() }.trim()
            val err = proc.errorStream.bufferedReader().use { it.readText() }.trim()
            ShellResult(proc.exitValue(), out, err)
        }.getOrNull()
    }

    private fun publishConnectedStatus() {
        _status.value = when {
            currentBinder() == null -> ShizukuStatus.NOT_RUNNING
            !permissionGranted -> ShizukuStatus.PERMISSION_REQUIRED
            serverUid == 0 -> ShizukuStatus.READY_ROOT
            else -> ShizukuStatus.READY_SHELL
        }
    }

    private fun attachV13(binder: IBinder, packageName: String): Boolean {
        val args = Bundle().apply {
            putInt(ATTACH_ARG_API_VERSION, SERVER_API_VERSION)
            putString(ATTACH_ARG_PACKAGE_NAME, packageName)
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeStrongBinder(applicationBinder)
            data.writeInt(1)
            args.writeToParcel(data, 0)
            val ok = binder.transact(TXN_ATTACH_V13, data, reply, 0)
            reply.readException()
            ok
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun attachV11(binder: IBinder, packageName: String): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeStrongBinder(applicationBinder)
            data.writeString(packageName)
            val ok = binder.transact(TXN_ATTACH_V11, data, reply, 0)
            reply.readException()
            ok
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun queryUid(binder: IBinder): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            binder.transact(TXN_GET_UID, data, reply, 0)
            reply.readException()
            reply.readInt()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun querySelfPermission(binder: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            binder.transact(TXN_CHECK_SELF_PERMISSION, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun newRemoteProcess(binder: IBinder, cmd: Array<out String>): IBinder? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeStringArray(cmd)
            data.writeStringArray(null)
            data.writeString(null)
            binder.transact(TXN_NEW_PROCESS, data, reply, 0)
            reply.readException()
            reply.readStrongBinder()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun readPfd(procBinder: IBinder, txn: Int): ParcelFileDescriptor? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(PROCESS_DESCRIPTOR)
            procBinder.transact(txn, data, reply, 0)
            reply.readException()
            if (reply.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(reply) else null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun waitForTimeout(procBinder: IBinder, timeoutMs: Long): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(PROCESS_DESCRIPTOR)
            data.writeLong(timeoutMs)
            data.writeString("MILLISECONDS")
            procBinder.transact(PROC_TXN_WAIT_FOR_TIMEOUT, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun waitFor(procBinder: IBinder): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(PROCESS_DESCRIPTOR)
            procBinder.transact(PROC_TXN_WAIT_FOR, data, reply, 0)
            reply.readException()
            reply.readInt()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun destroyProcess(procBinder: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(PROCESS_DESCRIPTOR)
            procBinder.transact(PROC_TXN_DESTROY, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun drainPfd(pfd: ParcelFileDescriptor?): String {
        if (pfd == null) return ""
        return runCatching {
            pfd.use { fd ->
                FileInputStream(fd.fileDescriptor).bufferedReader().use { it.readText() }
            }
        }.getOrDefault("")
    }
}
