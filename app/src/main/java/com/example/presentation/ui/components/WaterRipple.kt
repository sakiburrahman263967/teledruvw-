package com.example.presentation.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.presentation.ui.theme.LocalNeumorphicColors
import kotlinx.coroutines.launch

/**
 * Custom water-ripple tap feedback modifier that emits expanding concentric rings
 * from the exact touch point on tap.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.rippleWater(
    enabled: Boolean = true,
    rippleColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val neu = LocalNeumorphicColors.current
    val resolvedColor = rippleColor ?: neu.waterAccent
    val interactionSource = remember { MutableInteractionSource() }
    val reduceMotion = rememberReduceMotionEnabled()

    var tapOrigin by remember { mutableStateOf<Offset?>(null) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(interactionSource, reduceMotion) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                tapOrigin = interaction.pressPosition
                if (!reduceMotion) {
                    launch {
                        progress.snapTo(0f)
                        progress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                        )
                        tapOrigin = null
                    }
                }
            }
        }
    }

    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onLongClick = onLongClick,
            onClick = onClick
        )
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        )
    }

    this
        .then(clickModifier)
        .drawWithContent {
            drawContent()
            val origin = tapOrigin
            val p = progress.value
            if (origin != null && p > 0f && p < 1f && !reduceMotion) {
                val maxRadius = size.maxDimension * 0.75f
                val alpha1 = (1f - p) * 0.42f
                drawCircle(
                    color = resolvedColor.copy(alpha = alpha1),
                    radius = maxRadius * p,
                    center = origin,
                    style = Stroke(width = (3.dp.toPx() * (1f - p * 0.6f)).coerceAtLeast(1f))
                )
                if (p > 0.18f) {
                    val p2 = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)
                    drawCircle(
                        color = neu.waterPrimary.copy(alpha = (1f - p2) * 0.28f),
                        radius = maxRadius * 0.72f * p2,
                        center = origin,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
        }
}

@Composable
fun rememberPressState(interactionSource: MutableInteractionSource): Boolean {
    val pressed by interactionSource.collectIsPressedAsState()
    return pressed
}
