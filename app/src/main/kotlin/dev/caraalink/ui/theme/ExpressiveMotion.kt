package dev.caraalink.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/**
 * Material 3 Expressive spring physics tokens.
 * Spatial specs allow subtle overshoot/bounce; effects specs are critically damped so color/alpha never bounce.
 */
object ExpressiveMotion {
    fun <T> fastSpatial() = spring<T>(dampingRatio = 0.6f, stiffness = 800f)
    fun <T> defaultSpatial() = spring<T>(dampingRatio = 0.78f, stiffness = 380f)
    fun <T> slowSpatial() = spring<T>(dampingRatio = 0.8f, stiffness = 200f)

    fun <T> fastEffects() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 3800f)
    fun <T> defaultEffects() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1600f)
}
