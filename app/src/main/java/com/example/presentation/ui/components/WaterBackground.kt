package com.example.presentation.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun rememberReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    val appReduceMotion = LocalReduceMotion.current
    val systemReduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0f
        }.getOrDefault(false)
    }
    return appReduceMotion || systemReduceMotion
}

/**
 * Animated subtle 3-layer sine-wave water background.
 * Automatically renders static waves when the system reduce-motion scale is 0.
 */
@Composable
fun WaterBackground(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val reduceMotion = rememberReduceMotionEnabled()

    val phase1: Float
    val phase2: Float
    val phase3: Float

    if (reduceMotion) {
        phase1 = 0.4f
        phase2 = 1.9f
        phase3 = 3.5f
    } else {
        val transition = rememberInfiniteTransition(label = "water_waves")
        phase1 = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave1"
        ).value
        phase2 = transition.animateFloat(
            initialValue = (2f * PI).toFloat(),
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 11000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave2"
        ).value
        phase3 = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave3"
        ).value
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        neu.base,
                        neu.surfaceElevated.copy(alpha = 0.55f),
                        neu.base
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawWaveLayer(
                width = w,
                height = h,
                baseY = h * 0.78f,
                amplitude = h * 0.032f * intensity,
                frequency = 1.35f,
                phase = phase1,
                color = neu.waterPrimary.copy(alpha = (if (neu.isDark) 0.11f else 0.08f) * intensity),
                accentColor = neu.waterAccent.copy(alpha = 0.03f * intensity)
            )
            drawWaveLayer(
                width = w,
                height = h,
                baseY = h * 0.84f,
                amplitude = h * 0.028f * intensity,
                frequency = 1.85f,
                phase = phase2,
                color = neu.waterAccent.copy(alpha = (if (neu.isDark) 0.09f else 0.09f) * intensity),
                accentColor = neu.waterPrimary.copy(alpha = 0.04f * intensity)
            )
            drawWaveLayer(
                width = w,
                height = h,
                baseY = h * 0.90f,
                amplitude = h * 0.022f * intensity,
                frequency = 2.3f,
                phase = phase3,
                color = neu.waterPrimary.copy(alpha = (if (neu.isDark) 0.13f else 0.10f) * intensity),
                accentColor = neu.waterAccent.copy(alpha = 0.05f * intensity)
            )
        }
        content()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWaveLayer(
    width: Float,
    height: Float,
    baseY: Float,
    amplitude: Float,
    frequency: Float,
    phase: Float,
    color: Color,
    accentColor: Color
) {
    val path = Path().apply {
        moveTo(0f, height)
        lineTo(0f, baseY)
        val step = (width / 48f).coerceAtLeast(8f)
        var x = 0f
        while (x <= width + step) {
            val normalizedX = (x / width) * (2f * PI.toFloat()) * frequency
            val y = baseY + sin(normalizedX + phase) * amplitude
            lineTo(x, y)
            x += step
        }
        lineTo(width, height)
        close()
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(color, accentColor),
            startY = baseY - amplitude,
            endY = height
        )
    )
}
