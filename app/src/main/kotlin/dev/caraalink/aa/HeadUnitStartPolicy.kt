package dev.caraalink.aa

import dev.caraalink.settings.AppSettings.HeadUnitStartMode

/** Pure JVM decision table for Head Unit Server auto-start modes and opt-in toggles. */
object HeadUnitStartPolicy {

    data class StartPlan(
        val tryRoot: Boolean,
        val allowSu: Boolean,
        val tryShizukuAutoTap: Boolean,
    )

    fun buildPlan(
        mode: HeadUnitStartMode,
        rootEnabled: Boolean,
        shizukuIsRoot: Boolean,
        shizukuAutoTapEnabled: Boolean,
    ): StartPlan = when (mode) {
        HeadUnitStartMode.MANUAL -> StartPlan(
            tryRoot = false,
            allowSu = false,
            tryShizukuAutoTap = false,
        )
        HeadUnitStartMode.SHIZUKU_AUTO_TAP -> StartPlan(
            tryRoot = false,
            allowSu = false,
            tryShizukuAutoTap = shizukuAutoTapEnabled,
        )
        HeadUnitStartMode.ROOT_DIRECT -> StartPlan(
            tryRoot = true,
            allowSu = true,
            tryShizukuAutoTap = false,
        )
        HeadUnitStartMode.AUTO -> StartPlan(
            tryRoot = rootEnabled || shizukuIsRoot,
            allowSu = rootEnabled,
            tryShizukuAutoTap = shizukuAutoTapEnabled,
        )
    }
}
