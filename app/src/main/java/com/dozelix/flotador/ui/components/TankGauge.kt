package com.dozelix.flotador.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.dozelix.flotador.NivelEstado
import com.dozelix.flotador.ui.theme.LocalStatusColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun TankGauge(
    estado: NivelEstado,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface

    val targetFillRatio = when (estado) {
        NivelEstado.OK -> 0.74f
        NivelEstado.SECO -> 0.12f
        NivelEstado.ESPERANDO -> 0.42f
        NivelEstado.SIN_SENAL -> 0.36f
    }

    val targetWaterColor = when (estado) {
        NivelEstado.OK -> statusColors.ok
        NivelEstado.SECO -> statusColors.seco
        NivelEstado.ESPERANDO -> statusColors.idle.copy(alpha = 0.45f)
        NivelEstado.SIN_SENAL -> statusColors.warning.copy(alpha = 0.50f)
    }

    val animatedFill by animateFloatAsState(
        targetValue = targetFillRatio,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "tankFillRatio"
    )

    val animatedWaterColor by animateColorAsState(
        targetValue = targetWaterColor,
        animationSpec = tween(durationMillis = 350),
        label = "tankWaterColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "waveTransition")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val strokeWidth = size.minDimension * 0.032f
        val tankLeft = size.width * 0.18f
        val tankRight = size.width * 0.82f
        val tankTop = size.height * 0.08f
        val tankBottom = size.height * 0.92f
        val tankWidth = tankRight - tankLeft
        val tankHeight = tankBottom - tankTop
        val cornerRadius = size.minDimension * 0.09f

        // Tank background interior
        val tankRectPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = tankLeft,
                    top = tankTop,
                    right = tankRight,
                    bottom = tankBottom,
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius)
                )
            )
        }

        drawPath(
            path = tankRectPath,
            color = surfaceVariant.copy(alpha = 0.55f)
        )

        val waterSurfaceY = tankBottom - (tankHeight * animatedFill)
        val waveAmplitude = when (estado) {
            NivelEstado.OK -> size.height * 0.022f
            NivelEstado.ESPERANDO -> size.height * 0.012f
            else -> size.height * 0.006f
        }

        // Clipped liquid inside tank
        clipPath(tankRectPath) {
            val wavePath = Path().apply {
                moveTo(tankLeft, tankBottom)
                lineTo(tankLeft, waterSurfaceY)
                val steps = 32
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = tankLeft + tankWidth * t
                    val yOffset = sin(t * 2.2f * PI.toFloat() + wavePhase) * waveAmplitude
                    lineTo(x, waterSurfaceY + yOffset)
                }
                lineTo(tankRight, tankBottom)
                close()
            }

            drawPath(
                path = wavePath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        animatedWaterColor.copy(alpha = 0.92f),
                        animatedWaterColor
                    ),
                    startY = waterSurfaceY,
                    endY = tankBottom
                )
            )

            // Surface highlight crest
            val crestPath = Path().apply {
                val steps = 32
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = tankLeft + tankWidth * t
                    val yOffset = sin(t * 2.2f * PI.toFloat() + wavePhase) * waveAmplitude
                    if (i == 0) moveTo(x, waterSurfaceY + yOffset)
                    else lineTo(x, waterSurfaceY + yOffset)
                }
            }
            drawPath(
                path = crestPath,
                color = Color.White.copy(alpha = 0.45f),
                style = Stroke(width = strokeWidth * 0.55f, cap = StrokeCap.Round)
            )

            // Magnetic float reed stem & capsule
            val floatCenterX = tankLeft + tankWidth * 0.5f
            val floatHeight = tankHeight * 0.13f
            val floatWidth = tankWidth * 0.24f
            val floatY = waterSurfaceY.coerceIn(
                tankTop + floatHeight * 0.9f,
                tankBottom - floatHeight * 0.85f
            )

            // Vertical mounting stem from tank top
            drawLine(
                color = onSurface.copy(alpha = 0.55f),
                start = Offset(floatCenterX, tankTop),
                end = Offset(floatCenterX, floatY),
                strokeWidth = strokeWidth * 0.65f,
                cap = StrokeCap.Round
            )

            // Float capsule body
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(floatCenterX - floatWidth / 2f, floatY - floatHeight / 2f),
                size = Size(floatWidth, floatHeight),
                cornerRadius = CornerRadius(floatHeight * 0.45f, floatHeight * 0.45f)
            )
            drawRoundRect(
                color = onSurface.copy(alpha = 0.75f),
                topLeft = Offset(floatCenterX - floatWidth / 2f, floatY - floatHeight / 2f),
                size = Size(floatWidth, floatHeight),
                cornerRadius = CornerRadius(floatHeight * 0.45f, floatHeight * 0.45f),
                style = Stroke(width = strokeWidth * 0.55f)
            )

            // Reed switch threshold mark
            val thresholdY = tankBottom - tankHeight * 0.24f
            drawLine(
                color = onSurface.copy(alpha = 0.28f),
                start = Offset(tankLeft + tankWidth * 0.08f, thresholdY),
                end = Offset(tankLeft + tankWidth * 0.22f, thresholdY),
                strokeWidth = strokeWidth * 0.45f,
                cap = StrokeCap.Round
            )
        }

        // Level measurement tick marks on right exterior
        val tickXStart = tankRight + size.width * 0.03f
        for (idx in 1..4) {
            val tickY = tankTop + tankHeight * (idx / 5f)
            val tickLen = if (idx == 4) size.width * 0.06f else size.width * 0.04f
            drawLine(
                color = outlineColor,
                start = Offset(tickXStart, tickY),
                end = Offset(tickXStart + tickLen, tickY),
                strokeWidth = strokeWidth * 0.5f,
                cap = StrokeCap.Round
            )
        }

        // Tank outer border
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(tankLeft, tankTop),
            size = Size(tankWidth, tankHeight),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = strokeWidth)
        )
    }
}
