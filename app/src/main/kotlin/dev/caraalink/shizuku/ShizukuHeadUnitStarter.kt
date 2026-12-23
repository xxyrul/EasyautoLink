package dev.caraalink.shizuku

import android.content.Context
import android.util.Log
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.aa.HeadUnitAutoStartService
import dev.caraalink.diagnostics.DiagnosticLogger

/**
 * Phase 4 — Optional Shizuku / Root direct Android Auto Head Unit Server starter.
 *
 * - On root / root-Shizuku devices: starts Gearhead's head-unit server service directly in the
 *   background (works even while the screen is locked) and verifies `127.0.0.1:5277` is listening.
 * - On non-root Shizuku (shell UID 2000): also offers a 1-tap helper to grant EasyautoLink's
 *   Accessibility service (bypassing Android 13+ Restricted Settings) and whitelist both
 *   EasyautoLink and Android Auto from battery optimization.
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
     * Pure helper that appends [serviceComponent] to Android's colon-delimited
     * `enabled_accessibility_services` secure setting without clobbering existing services.
     */
    fun mergeEnabledAccessibilityServices(existingRaw: String?, serviceComponent: String): String {
        val entries = existingRaw
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?.split(':')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toMutableList()
            ?: mutableListOf()
        if (entries.none { it.equals(serviceComponent, ignoreCase = true) }) {
            entries.add(serviceComponent)
        }
        return entries.joinToString(":")
    }

    /**
     * Attempts to start Android Auto's head unit server directly via Shizuku or `su`.
     * Returns true only when `127.0.0.1:5277` is confirmed listening.
     */
    fun tryStartHeadUnitServer(context: Context): Boolean {
        if (AndroidAutoServer.isRunning()) return true
        val log = DiagnosticLogger(context, "shizuku")

        val runCmd: (List<String>) -> ShellResult? = when {
            ShizukuClient.isReady() -> { args -> ShizukuClient.exec(*args.toTypedArray()) }
            ShizukuClient.isRootBinaryAvailable() -> { args ->
                ShizukuClient.execRoot(args.joinToString(" "))
            }
            else -> return false
        }

        val dump = runCmd(listOf("dumpsys", "package", AndroidAutoServer.ANDROID_AUTO_PACKAGE))
        val components = discoverCandidateComponents(dump?.stdout.orEmpty())
        log.log("trying direct head unit server start (${components.size} candidates)")

        for (component in components) {
            val fg = runCmd(listOf("am", "start-foreground-service", "-n", component))
            if (waitForPort5277()) {
                log.log("head unit server started via start-foreground-service ($component)")
                return true
            }
            val bg = runCmd(listOf("am", "startservice", "-n", component))
            if (waitForPort5277()) {
                log.log("head unit server started via startservice ($component)")
                return true
            }
            Log.d(TAG, "candidate $component did not open 5277 (fg=${fg?.exitCode}, bg=${bg?.exitCode})")
        }
        log.log("direct start did not open port 5277; falling back")
        return false
    }

    /**
     * One-tap Shizuku helper setup:
     * 1. Whitelists EasyautoLink and Android Auto from Android Doze / battery optimization.
     * 2. Enables EasyautoLink's scoped Accessibility auto-starter (bypassing Android 13+ Restricted Settings).
     */
    fun grantHelperPermissions(context: Context): Boolean {
        val log = DiagnosticLogger(context, "shizuku")
        val runCmd: (List<String>) -> ShellResult? = when {
            ShizukuClient.isReady() -> { args -> ShizukuClient.exec(*args.toTypedArray()) }
            ShizukuClient.isRootBinaryAvailable() -> { args -> ShizukuClient.execRoot(args.joinToString(" ")) }
            else -> return false
        }

        val wlSelf = runCmd(listOf("dumpsys", "deviceidle", "whitelist", "+${context.packageName}"))
        val wlAa = runCmd(listOf("dumpsys", "deviceidle", "whitelist", "+${AndroidAutoServer.ANDROID_AUTO_PACKAGE}"))

        val currentA11y = runCmd(listOf("settings", "get", "secure", "enabled_accessibility_services"))
        val component = HeadUnitAutoStartService.componentName(context).flattenToString()
        val merged = mergeEnabledAccessibilityServices(currentA11y?.stdout, component)
        val putServices = runCmd(listOf("settings", "put", "secure", "enabled_accessibility_services", merged))
        val putEnabled = runCmd(listOf("settings", "put", "secure", "accessibility_enabled", "1"))

        val ok = putServices?.isSuccess == true && putEnabled?.isSuccess == true
        log.log(
            "grantHelperPermissions: ok=$ok wlSelf=${wlSelf?.exitCode} wlAa=${wlAa?.exitCode} " +
                "a11y=${putServices?.exitCode}/${putEnabled?.exitCode}",
        )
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
