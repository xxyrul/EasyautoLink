package dev.caraalink.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.BuildConfig
import dev.caraalink.R
import dev.caraalink.ui.theme.ExpressiveMotion
import dev.caraalink.ui.theme.LocalStatusColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class HeroMode { IDLE, SEARCHING, CONNECTED, ALERT }

/** Soft radial glow behind the upper viewing area, echoing connection state. */
@Composable
fun Modifier.statusBackdrop(glow: Color): Modifier {
    val bg = MaterialTheme.colorScheme.background
    return this.background(bg).drawBehind {
        drawRect(
            Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.55f), bg),
                center = Offset(size.width / 2f, size.height * 0.28f),
                radius = size.width * 1.15f,
            ),
        )
    }
}

/**
 * Organic scalloped status badge inspired by M3 Expressive morphing shapes:
 * smooth rounded badge when idle, gently rotating 10-lobe cookie while searching,
 * glowing 10-lobe teal cookie when connected, and 6-lobe amber badge on alert.
 */
@Composable
fun ExpressiveHeroBadge(
    mode: HeroMode,
    icon: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current

    val targetAmp = when (mode) {
        HeroMode.IDLE -> 0.025f
        HeroMode.SEARCHING -> 0.065f
        HeroMode.CONNECTED -> 0.075f
        HeroMode.ALERT -> 0.09f
    }
    val targetLobes = when (mode) {
        HeroMode.ALERT -> 6f
        else -> 10f
    }
    val targetFill = when (mode) {
        HeroMode.IDLE -> colors.surfaceContainerHigh
        HeroMode.SEARCHING -> colors.primaryContainer
        HeroMode.CONNECTED -> colors.primary
        HeroMode.ALERT -> status.amber
    }
    val targetIconTint = when (mode) {
        HeroMode.IDLE -> colors.onSurfaceVariant
        HeroMode.SEARCHING -> colors.onPrimaryContainer
        HeroMode.CONNECTED -> colors.onPrimary
        HeroMode.ALERT -> status.onAmber
    }
    val targetGlow = when (mode) {
        HeroMode.IDLE -> Color.Transparent
        HeroMode.SEARCHING -> colors.primary.copy(alpha = 0.22f)
        HeroMode.CONNECTED -> colors.primary.copy(alpha = 0.36f)
        HeroMode.ALERT -> status.amber.copy(alpha = 0.30f)
    }

    val amp by animateFloatAsState(targetAmp, ExpressiveMotion.defaultSpatial(), label = "badgeAmp")
    val lobes by animateFloatAsState(targetLobes, ExpressiveMotion.defaultSpatial(), label = "badgeLobes")
    val fill by animateColorAsState(targetFill, ExpressiveMotion.defaultEffects(), label = "badgeFill")
    val iconTint by animateColorAsState(targetIconTint, ExpressiveMotion.defaultEffects(), label = "badgeIconTint")
    val glow by animateColorAsState(targetGlow, ExpressiveMotion.defaultEffects(), label = "badgeGlow")
    val iconScale by animateFloatAsState(
        if (mode == HeroMode.CONNECTED) 1.06f else 1f,
        ExpressiveMotion.fastSpatial(),
        label = "badgeIconScale",
    )

    val infinite = rememberInfiniteTransition(label = "heroLoop")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "spin",
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "breathe",
    )

    val rotation = if (mode == HeroMode.SEARCHING) spin else 0f
    val scale = when (mode) {
        HeroMode.CONNECTED -> breathe
        HeroMode.SEARCHING -> 0.98f + (breathe - 0.96f) * 0.5f
        else -> 1f
    }

    val path = remember { Path() }
    val semanticsMod = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Box(
        modifier = modifier.size(196.dp).then(semanticsMod),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = min(size.width, size.height) * 0.37f * scale
            val cx = size.width / 2f
            val cy = size.height / 2f

            if (glow.alpha > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glow, Color.Transparent),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.54f,
                    ),
                    radius = size.minDimension * 0.54f,
                    center = Offset(cx, cy),
                )
            }

            path.reset()
            val steps = 160
            for (i in 0..steps) {
                val theta = (i.toDouble() / steps) * 2.0 * PI
                val r = radius * (1f + amp * cos(lobes * theta).toFloat())
                val x = cx + r * cos(theta).toFloat()
                val y = cy + r * sin(theta).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            rotate(degrees = rotation, pivot = Offset(cx, cy)) {
                drawPath(path = path, color = fill)
                if (mode == HeroMode.IDLE) {
                    drawPath(
                        path = path,
                        color = status.cardBorder,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }
        Icon(
            painter = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(64.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
    }
}

/**
 * Animated wavy linear progress indicator matching the Software Update and Home connecting mockups.
 * Pass [progress] in `0f..1f` for determinate progress, or `null` for indeterminate wave motion.
 */
@Composable
fun ExpressiveWavyProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 14.dp,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (progress ?: 0.35f).coerceIn(0f, 1f),
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "wavyProgress",
    )
    val transition = rememberInfiniteTransition(label = "wavePhase")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing)),
        label = "phase",
    )
    val slide by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "slide",
    )

    val path = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val cy = size.height / 2f
        val strokePx = 4.dp.toPx()
        val ampPx = 3.2.dp.toPx()
        val wavelengthPx = 28.dp.toPx()

        val startX: Float
        val endX: Float
        val activeAmp: Float
        if (progress == null) {
            startX = (slide * size.width).coerceAtLeast(0f)
            endX = ((slide + 0.38f) * size.width).coerceAtMost(size.width)
            activeAmp = ampPx
        } else {
            startX = 0f
            endX = animatedProgress * size.width
            activeAmp = if (animatedProgress <= 0.01f || animatedProgress >= 0.99f) 0f else ampPx
        }

        // Background track on the remaining side
        val gapPx = 6.dp.toPx()
        val trackStart = if (progress == null) 0f else (endX + gapPx).coerceAtMost(size.width)
        if (trackStart < size.width) {
            drawLine(
                color = trackColor,
                start = Offset(trackStart, cy),
                end = Offset(size.width, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
        if (progress == null && startX > gapPx) {
            drawLine(
                color = trackColor,
                start = Offset(0f, cy),
                end = Offset((startX - gapPx).coerceAtLeast(0f), cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        if (endX - startX > 2f) {
            path.reset()
            val stepPx = 3f
            var x = startX
            var first = true
            while (x <= endX) {
                val y = cy + activeAmp * sin(((x / wavelengthPx) * 2f * PI.toFloat()) - phase)
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += stepPx
            }
            val lastY = cy + activeAmp * sin(((endX / wavelengthPx) * 2f * PI.toFloat()) - phase)
            path.lineTo(endX, lastY)
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

/** Pill button with M3 Expressive press corner-radius & scale spring physics. */
@Composable
fun ExpressivePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 14.dp else 28.dp, ExpressiveMotion.fastSpatial(), label = "btnCorner")
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, ExpressiveMotion.fastSpatial(), label = "btnScale")
    val shape = RoundedCornerShape(corner)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.45f))
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = enabled,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.7f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ExpressiveAmberButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = LocalStatusColors.current
    ExpressivePrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        containerColor = status.amber,
        contentColor = status.onAmber,
    )
}

@Composable
fun ExpressiveQuietLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** Connected segmented pill toggle (`USB` | `Wireless`) matching the Home screen mockup. */
@Composable
fun ConnectedModeToggle(
    isUsbSelected: Boolean,
    onSelectUsb: () -> Unit,
    onSelectWireless: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, status.cardBorder), shape),
    ) {
        ToggleHalf(
            label = stringResource(R.string.link_cable_short),
            selected = isUsbSelected,
            onClick = onSelectUsb,
            modifier = Modifier.weight(1f),
        )
        ToggleHalf(
            label = stringResource(R.string.link_wireless_short),
            selected = !isUsbSelected,
            onClick = onSelectWireless,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ToggleHalf(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        if (selected) colors.primary else Color.Transparent,
        ExpressiveMotion.defaultEffects(),
        label = "toggleBg",
    )
    val fg by animateColorAsState(
        if (selected) colors.onPrimary else colors.onSurface,
        ExpressiveMotion.defaultEffects(),
        label = "toggleFg",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * One UI–inspired sub-screen shell with a large collapsing top app bar in the upper viewing area
 * and a scrollable body beneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OneUiSubScreen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.background,
        contentColor = colors.onBackground,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = title,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = colors.background,
                    scrolledContainerColor = colors.surfaceContainerLow,
                    titleContentColor = colors.onBackground,
                    navigationIconContentColor = colors.onBackground,
                    actionIconContentColor = colors.onBackground,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        val base = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        if (scrollable) {
            Column(
                modifier = base.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                content = content,
            )
        } else {
            Column(modifier = base, content = content)
        }
    }
}

/** Rounded 28dp grouped card matching the Settings & Software Update mockups. */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(28.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 7.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, status.cardBorder), shape)
            .padding(vertical = 4.dp),
    ) {
        if (title != null) {
            Text(
                text = title,
                color = colors.primary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
            )
        }
        content()
    }
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 20.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
fun TintedIconBadge(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    container: Color = LocalStatusColors.current.iconBadgeContainer,
) {
    Box(
        modifier = Modifier.size(38.dp).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SettingsItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badgeCount: Int = 0,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIconBadge(icon)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    badgeCount.toString(),
                    color = colors.onPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingsItemRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onPrimary,
                    checkedTrackColor = colors.primary,
                ),
            )
        },
    )
}

@Composable
fun EasyautoTopBar(
    hasUpdate: Boolean,
    onOpenSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_stat_bridge),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.app_name),
                color = colors.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        IconButton(onClick = onOpenSettings) {
            Box {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.settings),
                    tint = colors.onSurfaceVariant,
                )
                if (hasUpdate) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    )
                }
            }
        }
    }
}

@Composable
fun AppVersionFooter(modifier: Modifier = Modifier) {
    Text(
        text = "${stringResource(R.string.app_name)} · v${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier,
    )
}
