package dev.caraalink.shizuku

import android.content.Context
import android.util.Log
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.diagnostics.DiagnosticLogger

/**
 * Optional Shizuku / Root direct Android Auto Head Unit Server starter.
 *
 * - On rooted devices (direct `su` or Shizuku started via Root): starts Android Auto's head-unit
 *   server service silently in the background (works even while locked) and verifies port `5277`.
 * - On both Root and Shell Shizuku: provides a 1-tap Unrestricted battery exemption helper for
 *   EasyautoLink and Android Auto (`dumpsys deviceidle whitelist`), without touching Accessibility
 *   so Google Play Protect and banking apps (e.g. Maybank MAE) remain completely unaffected.
 */
object ShizukuHeadUnitStarter {

    private const val TAG = "ShizukuHeadUnitStarter"

    private val KNOWN_COMPONENTS = listOf(
        "com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService",
        "com.google.android.projection.gearhead/com.google.android.apps.auto.components.headunit.DeveloperHeadUnitNetworkService",
    )

    private val SERVICE_PATTERN = Regex(
        """com\.google\.android\.projection\.gearhead/[A-Za-z0-9_$.]*(?:HeadUnit|Dhu)[A-Za-z0-9_$.]*Service""",
        RegexOption.IGNORE_CASE,
    )

    /** Pure parser for `dumpsys package com.google.android.projection.gearhead` output. */
    fun discoverCandidateComponents(dumpsysOutput: String): List<String> {
        val found = LinkedHashSet<String>()
        SERVICE_PATTERN.findAll(dumpsysOutput).forEach { found.add(it.value) }
        KNOWN_COMPONENTS.forEach { found.add(it) }
        return found.toList()
    }

    /**
     * Attempts to start Android Auto's head unit server directly via Shizuku or `su`.
     * Returns true only when `127.0.0.1:5277` is confirmed listening.
     */
    fun tryStartHeadUnitServer(context: Context): Boolean {
        if (AndroidAutoServer.isRunning()) return true
        val log = DiagnosticLogger(context, "shizuku")

        val runCmd: (List<String>) -> ShellResult? = when {
            ShizukuClient.isRunningAsRoot() -> { args -> ShizukuClient.exec(*args.toTypedArray()) }
            ShizukuClient.isRootGranted() -> { args -> ShizukuClient.execRoot(args.joinToString(" ")) }
            ShizukuClient.isReady() -> { args -> ShizukuClient.exec(*args.toTypedArray()) }
            else -> return false
        }

        val dump = runCmd(listOf("dumpsys", "package", AndroidAutoServer.ANDROID_AUTO_PACKAGE))
        val components = discoverCandidateComponents(dump?.stdout.orEmpty())
        log.log("trying direct head unit server start (${components.size} candidates)")

        for (component in components) {
            val fg = runCmd(listOf("am", "start-foreground-service", "-n", component))
            if (!commandFailed(fg) && waitForPort5277()) {
                log.log("head unit server started via start-foreground-service ($component)")
                return true
            }
            val bg = runCmd(listOf("am", "startservice", "-n", component))
            if (!commandFailed(bg) && waitForPort5277()) {
                log.log("head unit server started via startservice ($component)")
                return true
            }
            Log.d(TAG, "candidate $component did not open 5277 (fg=${fg?.exitCode}, bg=${bg?.exitCode})")
        }
        log.log("direct start did not open port 5277; falling back")
        return false
    }

    private fun commandFailed(res: ShellResult?): Boolean {
        if (res == null || !res.isSuccess) return true
        return res.stderr.contains("Error:", ignoreCase = true) ||
            res.stdout.contains("Error:", ignoreCase = true)
    }

    /**
     * One-tap Root / Shizuku battery helper: whitelists EasyautoLink and Android Auto from Android
     * Doze / battery optimization so drives never drop when the screen locks.
     */
    fun grantBatteryWhitelist(context: Context): Boolean {
        val log = DiagnosticLogger(context, "shizuku")
        val runCmd: (List<String>) -> ShellResult? = when {
            ShizukuClient.isReady() -> { args -> ShizukuClient.exec(*args.toTypedArray()) }
            ShizukuClient.isRootGranted() || ShizukuClient.isRootBinaryAvailable() -> { args ->
                ShizukuClient.execRoot(args.joinToString(" "))
            }
            else -> return false
        }

        val wlSelf = runCmd(listOf("dumpsys", "deviceidle", "whitelist", "+${context.packageName}"))
        val wlAa = runCmd(listOf("dumpsys", "deviceidle", "whitelist", "+${AndroidAutoServer.ANDROID_AUTO_PACKAGE}"))

        val ok = wlSelf?.isSuccess == true && wlAa?.isSuccess == true
        log.log("grantBatteryWhitelist: ok=$ok wlSelf=${wlSelf?.exitCode} wlAa=${wlAa?.exitCode}")
        return ok
    }

    private fun waitForPort5277(): Boolean {
        repeat(6) {
            if (AndroidAutoServer.isRunning()) return true
            runCatching { Thread.sleep(250L) }
        }
        return AndroidAutoServer.isRunning()
    }
}
