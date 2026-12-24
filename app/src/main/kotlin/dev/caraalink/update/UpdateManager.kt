package dev.caraalink.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.caraalink.BuildConfig
import dev.caraalink.MainActivity
import dev.caraalink.R
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.UpdateFrequency
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full app updater backed by GitHub Releases on `xxyrul/EasyautoLink`.
 * Supports automatic frequency checks, beta channel, resumable downloads,
 * strict SHA-256 + signing-certificate verification, and PackageInstaller session installs.
 */
object UpdateManager {

    const val OWNER = "xxyrul"
    const val REPO = "EasyautoLink"
    const val REPO_URL = "https://github.com/$OWNER/$REPO"
    const val RELEASES_URL = "$REPO_URL/releases"
    const val ISSUES_URL = "$REPO_URL/issues/new"

    private const val TAG = "UpdateManager"
    private const val CHANNEL_ID = "easyautolink_updates"
    private const val AVAILABLE_CHANNEL_ID = "easyautolink_updates_available"
    private const val AVAILABLE_NOTIFICATION_ID = 10
    private const val DOWNLOAD_NOTIFICATION_ID = 11
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val WEEK_MS = 7L * DAY_MS

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _hasAvailableUpdate = MutableStateFlow(false)
    val hasAvailableUpdate: StateFlow<Boolean> = _hasAvailableUpdate.asStateFlow()

    private val checkRunning = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val pauseRequested = AtomicBoolean(false)
    private val downloadRunning = AtomicBoolean(false)
    @Volatile private var activeDownloadConnection: HttpURLConnection? = null

    private fun logger(context: Context) = DiagnosticLogger(context, "updater")

    private fun updatesDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "updates").apply { mkdirs() }

    private fun partFile(context: Context, release: ReleaseInfo): File {
        val safeTag = release.tagName.ifBlank { release.version }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(updatesDir(context), "update-$safeTag.apk.part")
    }

    private fun deletePartFiles(context: Context, keep: File? = null) {
        updatesDir(context)
            .listFiles { f -> f.isFile && f.name.endsWith(".apk.part") }
            ?.forEach { file ->
                if (keep == null || file != keep) {
                    file.delete()
                }
            }
    }

    private fun abortActiveDownload() {
        val conn = activeDownloadConnection ?: return
        Thread({ runCatching { conn.disconnect() } }, "UpdateAbort").apply { isDaemon = true }.start()
    }
    private fun verifiedApkFile(context: Context) = File(updatesDir(context), "EasyautoLink-update.apk")

    fun syncBackgroundSchedule(context: Context) {
        UpdateCheckJobService.syncSchedule(context)
    }

    fun checkIfDue(context: Context) {
        syncBackgroundSchedule(context)
        val freq = AppSettings.updateFrequency(context)
        val interval = when (freq) {
            UpdateFrequency.DAILY -> DAY_MS
            UpdateFrequency.WEEKLY -> WEEK_MS
            UpdateFrequency.OFF -> return
        }
        val elapsed = System.currentTimeMillis() - AppSettings.lastUpdateCheckAt(context)
        if (elapsed >= interval) {
            checkNow(context.applicationContext, manual = false)
        }
    }

    fun checkNow(context: Context, manual: Boolean, onComplete: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        val current = _state.value
        if (current is UpdateUiState.Downloading ||
            current is UpdateUiState.Verifying ||
            current is UpdateUiState.Installing ||
            !checkRunning.compareAndSet(false, true)
        ) {
            onComplete?.invoke()
            return
        }
        _state.value = UpdateUiState.Checking

        Thread({
            try {
                val includePrereleases = AppSettings.updateBetaChannel(appContext)
                val endpoint = if (includePrereleases) {
                    "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=10"
                } else {
                    "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
                }
                val result = runCatching {
                    val body = httpGet(endpoint) ?: return@runCatching null
                    val parsed = UpdateVerifier.selectLatestRelease(body, includePrereleases) ?: return@runCatching null
                    val release = if (parsed.expectedSha256 == null && parsed.sha256AssetUrl != null) {
                        val shaBody = runCatching { httpGet(parsed.sha256AssetUrl) }.getOrNull()
                        val resolved = shaBody?.let { UpdateVerifier.parseSha256Text(it, parsed.apkName) }
                        parsed.copy(expectedSha256 = resolved)
                    } else {
                        parsed
                    }
                    if (UpdateVerifier.isNewer(release.version, BuildConfig.VERSION_NAME)) release else null
                }

                val now = System.currentTimeMillis()
                if (result.isSuccess) {
                    AppSettings.setLastUpdateCheckAt(appContext, now)
                    val release = result.getOrNull()
                    if (release != null) {
                        _hasAvailableUpdate.value = true
                        _state.value = UpdateUiState.Available(release)
                        logger(appContext).log("update available: ${release.tagName}")
                        if (!manual && AppSettings.updateNotifyEnabled(appContext)) {
                            notifyUpdateAvailable(appContext, release)
                        }
                    } else {
                        _hasAvailableUpdate.value = false
                        _state.value = UpdateUiState.UpToDate(now)
                        logger(appContext).log("already up to date (${BuildConfig.VERSION_NAME})")
                    }
                } else {
                    val err = result.exceptionOrNull()?.message ?: "Could not reach GitHub"
                    logger(appContext).log("update check failed: $err")
                    if (manual) {
                        _state.value = UpdateUiState.Error("Update check failed: $err")
                    } else {
                        _state.value = UpdateUiState.Idle
                    }
                }
            } finally {
                checkRunning.set(false)
                onComplete?.invoke()
            }
        }, "UpdateCheck").start()
    }

    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun startDownload(context: Context, release: ReleaseInfo) {
        val appContext = context.applicationContext
        val apkUrl = release.apkUrl
        if (apkUrl.isNullOrBlank()) {
            _state.value = UpdateUiState.Error("No APK asset attached to this release.", release)
            return
        }
        if (!downloadRunning.compareAndSet(false, true)) return
        cancelRequested.set(false)
        pauseRequested.set(false)
        ensureChannel(appContext)

        Thread({
            var conn: HttpURLConnection? = null
            var downloaded = 0L
            var totalBytes = release.apkSizeBytes
            val part = partFile(appContext, release)
            try {
                deletePartFiles(appContext, keep = part)
                var existing = if (part.exists()) part.length() else 0L
                val totalKnown = release.apkSizeBytes

                conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                    if (existing > 0L) {
                        setRequestProperty("Range", "bytes=$existing-")
                    }
                }
                activeDownloadConnection = conn
                val code = conn.responseCode
                val append = code == HttpURLConnection.HTTP_PARTIAL
                if (code != HttpURLConnection.HTTP_OK && !append) {
                    if (code == 416) {
                        // Range not satisfiable; restart cleanly.
                        part.delete()
                        existing = 0L
                        error("Download range reset; please tap Download again.")
                    }
                    error("HTTP $code")
                }
                if (!append) existing = 0L

                val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: 0L
                totalBytes = when {
                    append && contentLength > 0L -> existing + contentLength
                    contentLength > 0L -> contentLength
                    else -> totalKnown
                }

                downloaded = existing
                var lastReportMs = System.currentTimeMillis()
                var lastReportBytes = downloaded
                var bytesPerSec = 0L
                _state.value = UpdateUiState.Downloading(release, downloaded, totalBytes, 0L, paused = false)

                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        while (true) {
                            if (cancelRequested.get()) {
                                part.delete()
                                cancelNotification(appContext, DOWNLOAD_NOTIFICATION_ID)
                                _state.value = UpdateUiState.Available(release)
                                return@Thread
                            }
                            if (pauseRequested.get()) {
                                _state.value = UpdateUiState.Downloading(release, downloaded, totalBytes, 0L, paused = true)
                                updateDownloadNotification(appContext, release, downloaded, totalBytes, paused = true)
                                return@Thread
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            val dt = now - lastReportMs
                            if (dt >= 250L) {
                                bytesPerSec = ((downloaded - lastReportBytes) * 1000L / dt).coerceAtLeast(0L)
                                lastReportMs = now
                                lastReportBytes = downloaded
                                _state.value = UpdateUiState.Downloading(release, downloaded, totalBytes, bytesPerSec, paused = false)
                                updateDownloadNotification(appContext, release, downloaded, totalBytes, paused = false)
                            }
                        }
                    }
                }

                val dest = verifiedApkFile(appContext)
                dest.delete()
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true)
                    part.delete()
                }
                cancelNotification(appContext, DOWNLOAD_NOTIFICATION_ID)

                // Verify both SHA-256 checksum and signing certificate before offering Install.
                _state.value = UpdateUiState.Verifying(release)
                val actualSha = UpdateVerifier.sha256Hex(dest)
                val checksumStatus = UpdateVerifier.verifyChecksum(actualSha, release.expectedSha256)
                if (checksumStatus != ChecksumStatus.MATCHED) {
                    dest.delete()
                    val msg = if (checksumStatus == ChecksumStatus.MISSING) {
                        "Missing SHA-256 checksum on GitHub release. Refusing to install."
                    } else {
                        "SHA-256 checksum mismatch. Download deleted for safety."
                    }
                    logger(appContext).log(msg)
                    _state.value = UpdateUiState.Error(msg, release)
                    return@Thread
                }

                if (!UpdateVerifier.verifyApkSignatureMatchesInstalled(appContext, dest)) {
                    dest.delete()
                    val msg = "APK signing certificate does not match installed EasyautoLink. Refusing to install."
                    logger(appContext).log(msg)
                    _state.value = UpdateUiState.Error(msg, release)
                    return@Thread
                }

                AppSettings.setPendingWhatsNew(appContext, release.version, release.notes)
                logger(appContext).log("verified update ${release.tagName} (sha256=${actualSha.take(12)}...)")
                _state.value = UpdateUiState.ReadyToInstall(release, dest)
            } catch (e: Exception) {
                if (cancelRequested.get()) {
                    part.delete()
                    cancelNotification(appContext, DOWNLOAD_NOTIFICATION_ID)
                    _state.value = UpdateUiState.Available(release)
                    return@Thread
                }
                if (pauseRequested.get()) {
                    _state.value = UpdateUiState.Downloading(release, downloaded, totalBytes, 0L, paused = true)
                    updateDownloadNotification(appContext, release, downloaded, totalBytes, paused = true)
                    return@Thread
                }
                cancelNotification(appContext, DOWNLOAD_NOTIFICATION_ID)
                logger(appContext).log("download failed: $e")
                _state.value = UpdateUiState.Error("Download failed: ${e.message ?: "unknown error"}", release)
            } finally {
                activeDownloadConnection = null
                runCatching { conn?.disconnect() }
                downloadRunning.set(false)
            }
        }, "UpdateDownload").start()
    }

    fun pauseDownload() {
        pauseRequested.set(true)
        abortActiveDownload()
    }

    fun cancelDownload(context: Context) {
        val current = _state.value
        cancelRequested.set(true)
        abortActiveDownload()
        if (!downloadRunning.get()) {
            deletePartFiles(context)
            verifiedApkFile(context).delete()
            cancelNotification(context, DOWNLOAD_NOTIFICATION_ID)
            if (current is UpdateUiState.Downloading) {
                _state.value = UpdateUiState.Available(current.release)
            }
        }
    }

    /**
     * Installs a previously verified APK via PackageInstaller session API.
     * Returns false and opens the system unknown-app-sources screen if permission isn't granted yet.
     */
    fun installVerifiedApk(context: Context, release: ReleaseInfo, apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                .setData(Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return false
        }
        if (!apkFile.exists()) {
            _state.value = UpdateUiState.Error("Verified APK file is missing. Please download again.", release)
            return true
        }
        _state.value = UpdateUiState.Installing(release)
        Thread({
            var session: PackageInstaller.Session? = null
            try {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(apkFile.length())
                }
                val sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)
                session.openWrite("easyautolink.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }
                val receiverIntent = Intent(context, UpdateInstallReceiver::class.java)
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    receiverIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pendingIntent.intentSender)
            } catch (e: Exception) {
                runCatching { session?.abandon() }
                Log.w(TAG, "PackageInstaller commit failed", e)
                _state.value = UpdateUiState.Error("Install failed: ${e.message ?: "unknown error"}", release)
            } finally {
                runCatching { session?.close() }
            }
        }, "UpdateInstall").start()
        return true
    }

    internal fun onInstallSucceeded() {
        _hasAvailableUpdate.value = false
        _state.value = UpdateUiState.UpToDate(System.currentTimeMillis())
    }

    internal fun onInstallFailed(message: String) {
        val release = when (val cur = _state.value) {
            is UpdateUiState.Installing -> cur.release
            is UpdateUiState.ReadyToInstall -> cur.release
            else -> null
        }
        _state.value = UpdateUiState.Error(message, release)
    }

    private fun httpGet(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "EasyautoLink/${BuildConfig.VERSION_NAME}")
        }
        return try {
            when (conn.responseCode) {
                in 200..299 -> conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                404 -> null
                else -> error("HTTP ${conn.responseCode}")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val downloadChannel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.update_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        val availableChannel = NotificationChannel(
            AVAILABLE_CHANNEL_ID,
            context.getString(R.string.update_available_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(availableChannel)
    }

    private fun notifyUpdateAvailable(context: Context, release: ReleaseInfo) {
        val tag = release.tagName.ifBlank { release.version }
        if (AppSettings.lastNotifiedUpdateTag(context) == tag) return

        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_SCREEN, "updates")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            AVAILABLE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val preview = release.notes
            .lineSequence()
            .map { it.trim().trimStart('#', '-', '*', '•', ' ') }
            .filter { it.isNotEmpty() }
            .take(3)
            .joinToString("\n")
            .take(240)
        val summary = "Tap to review release notes and install"
        val builder = NotificationCompat.Builder(context, AVAILABLE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(context.getString(R.string.update_available_title, release.version))
            .setContentText(preview.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: summary)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(pending)
            .setAutoCancel(true)
        if (preview.isNotBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(preview))
        }
        runCatching {
            context.getSystemService(NotificationManager::class.java).notify(AVAILABLE_NOTIFICATION_ID, builder.build())
            AppSettings.setLastNotifiedUpdateTag(context, tag)
        }
    }

    private fun updateDownloadNotification(
        context: Context,
        release: ReleaseInfo,
        downloaded: Long,
        total: Long,
        paused: Boolean,
    ) {
        val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_SCREEN, "updates")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            DOWNLOAD_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(
                if (paused) "Download paused · v${release.version}" else "Downloading EasyautoLink ${release.version}",
            )
            .setContentText(if (total > 0L) "$pct%" else "${downloaded / (1024 * 1024)} MB")
            .setProgress(100, pct, total <= 0L)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pending)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(DOWNLOAD_NOTIFICATION_ID, n) }
    }

    private fun cancelNotification(context: Context, id: Int) {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(id) }
    }
}
