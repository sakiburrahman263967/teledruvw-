package com.example.presentation.ui.components

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.presentation.ui.theme.LocalNeumorphicColors

fun Modifier.neumorphicRaised(
    cornerRadius: Dp = 20.dp,
    shadowOffset: Dp = 5.dp,
    blurRadius: Dp = 10.dp,
    backgroundColor: Color? = null
): Modifier = composed {
    val neu = LocalNeumorphicColors.current
    val fill = backgroundColor ?: neu.base
    val shape = RoundedCornerShape(cornerRadius)

    this
        .drawBehind {
            val radiusPx = cornerRadius.toPx()
            val offsetPx = shadowOffset.toPx()
            val blurPx = blurRadius.toPx().coerceAtLeast(1f)

            drawIntoCanvas { canvas ->
                val lightPaint = Paint().apply {
                    asFrameworkPaint().apply {
                        isAntiAlias = true
                        color = neu.lightShadow.copy(alpha = if (neu.isDark) 0.55f else 0.85f).toArgb()
                        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                    }
                }
                val darkPaint = Paint().apply {
                    asFrameworkPaint().apply {
                        isAntiAlias = true
                        color = neu.darkShadow.copy(alpha = if (neu.isDark) 0.85f else 0.72f).toArgb()
                        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                    }
                }

                canvas.drawRoundRect(
                    left = -offsetPx,
                    top = -offsetPx,
                    right = size.width - offsetPx,
                    bottom = size.height - offsetPx,
                    radiusX = radiusPx,
                    radiusY = radiusPx,
                    paint = lightPaint
                )
                canvas.drawRoundRect(
                    left = offsetPx,
                    top = offsetPx,
                    right = size.width + offsetPx,
                    bottom = size.height + offsetPx,
                    radiusX = radiusPx,
                    radiusY = radiusPx,
                    paint = darkPaint
                )
            }
        }
        .clip(shape)
        .background(fill, shape)
        .border(
            width = 0.8.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    neu.lightShadow.copy(alpha = if (neu.isDark) 0.28f else 0.7f),
                    neu.darkShadow.copy(alpha = 0.16f)
                )
            ),
            shape = shape
        )
}

fun Modifier.neumorphicPressed(
    cornerRadius: Dp = 18.dp,
    backgroundColor: Color? = null
): Modifier = composed {
    val neu = LocalNeumorphicColors.current
    val fill = backgroundColor ?: neu.surfaceRecessed
    val shape = RoundedCornerShape(cornerRadius)

    this
        .clip(shape)
        .background(
            brush = Brush.linearGradient(
                colors = listOf(
                    neu.darkShadow.copy(alpha = if (neu.isDark) 0.48f else 0.28f),
                    fill,
                    neu.lightShadow.copy(alpha = if (neu.isDark) 0.18f else 0.55f)
                )
            ),
            shape = shape
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    neu.darkShadow.copy(alpha = 0.35f),
                    neu.lightShadow.copy(alpha = 0.5f)
                )
            ),
            shape = shape
        )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NeumorphicCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    pressed: Boolean = false,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressedState by interactionSource.collectIsPressedAsState()
    val effectivePressed = pressed || isPressedState
    val animatedOffset by animateDpAsState(
        targetValue = if (effectivePressed) 1.dp else 5.dp,
        animationSpec = tween(220),
        label = "card_elevation"
    )

    val baseMod = modifier
        .then(
            if (effectivePressed) {
                Modifier.neumorphicPressed(cornerRadius = cornerRadius)
            } else {
                Modifier.neumorphicRaised(
                    cornerRadius = cornerRadius,
                    shadowOffset = animatedOffset,
                    blurRadius = animatedOffset * 2f
                )
            }
        )
        .then(
            if (selected) {
                Modifier.border(2.dp, neu.waterPrimary, RoundedCornerShape(cornerRadius))
            } else {
                Modifier
            }
        )
        .then(
            if (onClick != null) {
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onLongClick = onLongClick,
                        onClick = onClick
                    )
                } else {
                    Modifier.rippleWater(onClick = onClick)
                }
            } else {
                Modifier
            }
        )
        .padding(contentPadding)

    Box(modifier = baseMod, content = content)
}

@Composable
fun NeumorphicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = true,
    cornerRadius: Dp = 18.dp,
    content: @Composable RowScope.() -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val bg = when {
        !enabled -> neu.surfaceRecessed
        accent -> neu.waterPrimary
        else -> neu.base
    }
    val contentColor = if (accent && enabled) Color.White else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 50.dp)
            .neumorphicRaised(
                cornerRadius = cornerRadius,
                shadowOffset = if (enabled) 4.dp else 1.dp,
                blurRadius = if (enabled) 9.dp else 3.dp,
                backgroundColor = bg
            )
            .rippleWater(
                enabled = enabled,
                rippleColor = if (accent) Color.White else neu.waterAccent,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentColor
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
fun NeumorphicIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    active: Boolean = false
) {
    val neu = LocalNeumorphicColors.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .then(
                if (active) {
                    Modifier.neumorphicPressed(cornerRadius = 24.dp, backgroundColor = neu.waterPrimary.copy(alpha = 0.16f))
                } else {
                    Modifier.neumorphicRaised(cornerRadius = 24.dp, shadowOffset = 3.dp, blurRadius = 7.dp)
                }
            )
            .clip(CircleShape)
            .rippleWater(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) neu.waterPrimary else tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun NeumorphicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val neu = LocalNeumorphicColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .neumorphicPressed(cornerRadius = 16.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = neu.waterPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                enabled = enabled,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(neu.waterPrimary),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier.fillMaxWidth()
            )
        }
        trailingContent?.invoke()
    }
}

@Composable
fun NeumorphicChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 40.dp)
            .then(
                if (selected) {
                    Modifier.neumorphicPressed(
                        cornerRadius = 14.dp,
                        backgroundColor = neu.waterPrimary.copy(alpha = 0.18f)
                    ).border(1.2.dp, neu.waterPrimary, RoundedCornerShape(14.dp))
                } else {
                    Modifier.neumorphicRaised(cornerRadius = 14.dp, shadowOffset = 2.dp, blurRadius = 5.dp)
                }
            )
            .rippleWater(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) neu.waterPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
