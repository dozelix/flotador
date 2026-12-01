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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.dozelix.flotador.NivelEstado
import com.dozelix.flotador.ui.theme.LocalStatusColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun TankGauge(
    estado: NivelEstado,
    flotadorArriba: Boolean? = null,
    flotadorAbajo: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface

    val targetFillRatio = when (estado) {
        NivelEstado.LLENO -> 0.86f
        NivelEstado.MEDIO -> 0.52f
        NivelEstado.SECO -> 0.10f
        NivelEstado.FALLA -> 0.36f
        NivelEstado.ESPERANDO -> 0.42f
        NivelEstado.SIN_SENAL -> 0.36f
    }

    val targetWaterColor = when (estado) {
        NivelEstado.LLENO -> statusColors.ok
        NivelEstado.MEDIO -> statusColors.ok.copy(alpha = 0.88f)
        NivelEstado.SECO -> statusColors.seco
        NivelEstado.FALLA -> statusColors.warning
        NivelEstado.ESPERANDO -> statusColors.idle.copy(alpha = 0.45f)
        NivelEstado.SIN_SENAL -> statusColors.warning.copy(alpha = 0.45f)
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

    val topFloatLift by animateFloatAsState(
        targetValue = when (flotadorArriba) {
            true -> -1f
            false -> 1f
            null -> 0f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "topFloatLift"
    )

    val bottomFloatLift by animateFloatAsState(
        targetValue = when (flotadorAbajo) {
            true -> -1f
            false -> 1f
            null -> 0f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bottomFloatLift"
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
        val strokeWidth = size.minDimension * 0.030f
        val tankTop = size.height * 0.06f
        val tankBottom = size.height * 0.94f
        val tankHeight = tankBottom - tankTop
        val tankWidth = minOf(size.width * 0.64f, tankHeight * 0.95f)
        val tankLeft = (size.width - tankWidth) / 2f
        val tankRight = tankLeft + tankWidth
        val cornerRadius = minOf(tankWidth, tankHeight) * 0.12f

        val tankRectPath = Path().apply {
            addRoundRect(
                RoundRect(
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
            NivelEstado.LLENO, NivelEstado.MEDIO -> size.height * 0.020f
            NivelEstado.ESPERANDO -> size.height * 0.012f
            else -> size.height * 0.006f
        }

        val topSensorY = tankTop + tankHeight * 0.22f
        val bottomSensorY = tankTop + tankHeight * 0.76f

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

            // Subtle dashed threshold lines for upper and lower floats
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            drawLine(
                color = onSurface.copy(alpha = 0.20f),
                start = Offset(tankLeft + tankWidth * 0.10f, topSensorY),
                end = Offset(tankRight - tankWidth * 0.08f, topSensorY),
                strokeWidth = strokeWidth * 0.35f,
                pathEffect = dashEffect
            )
            drawLine(
                color = onSurface.copy(alpha = 0.20f),
                start = Offset(tankLeft + tankWidth * 0.10f, bottomSensorY),
                end = Offset(tankRight - tankWidth * 0.08f, bottomSensorY),
                strokeWidth = strokeWidth * 0.35f,
                pathEffect = dashEffect
            )

            // Shared vertical sensor rod anchored from top inside tank
            val rodX = tankLeft + tankWidth * 0.34f
            drawLine(
                color = onSurface.copy(alpha = 0.48f),
                start = Offset(rodX, tankTop),
                end = Offset(rodX, bottomSensorY + tankHeight * 0.06f),
                strokeWidth = strokeWidth * 0.6f,
                cap = StrokeCap.Round
            )

            val floatWidth = tankWidth * 0.22f
            val floatHeight = tankHeight * 0.11f
            val floatTravel = floatHeight * 0.28f

            // Upper float capsule (arriba)
            val topIndicatorColor = when (flotadorArriba) {
                true -> statusColors.ok
                false -> statusColors.idle
                null -> statusColors.idle.copy(alpha = 0.55f)
            }
            drawFloatCapsule(
                rodX = rodX,
                anchorY = topSensorY,
                capsuleY = topSensorY + (topFloatLift * floatTravel),
                floatWidth = floatWidth,
                floatHeight = floatHeight,
                strokeWidth = strokeWidth,
                onSurface = onSurface,
                indicatorColor = topIndicatorColor
            )

            // Lower float capsule (abajo)
            val bottomIndicatorColor = when (flotadorAbajo) {
                true -> statusColors.ok
                false -> statusColors.seco
                null -> statusColors.idle.copy(alpha = 0.55f)
            }
            drawFloatCapsule(
                rodX = rodX,
                anchorY = bottomSensorY,
                capsuleY = bottomSensorY + (bottomFloatLift * floatTravel),
                floatWidth = floatWidth,
                floatHeight = floatHeight,
                strokeWidth = strokeWidth,
                onSurface = onSurface,
                indicatorColor = bottomIndicatorColor
            )
        }

        // Exterior level tick marks aligned with upper & lower floats
        val tickXStart = tankRight + size.width * 0.025f
        val longTick = size.width * 0.055f
        val shortTick = size.width * 0.032f

        drawLine(
            color = outlineColor,
            start = Offset(tickXStart, topSensorY),
            end = Offset(tickXStart + longTick, topSensorY),
            strokeWidth = strokeWidth * 0.55f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = outlineColor.copy(alpha = 0.7f),
            start = Offset(tickXStart, (topSensorY + bottomSensorY) / 2f),
            end = Offset(tickXStart + shortTick, (topSensorY + bottomSensorY) / 2f),
            strokeWidth = strokeWidth * 0.45f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = outlineColor,
            start = Offset(tickXStart, bottomSensorY),
            end = Offset(tickXStart + longTick, bottomSensorY),
            strokeWidth = strokeWidth * 0.55f,
            cap = StrokeCap.Round
        )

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

private fun DrawScope.drawFloatCapsule(
    rodX: Float,
    anchorY: Float,
    capsuleY: Float,
    floatWidth: Float,
    floatHeight: Float,
    strokeWidth: Float,
    onSurface: Color,
    indicatorColor: Color
) {
    val capsuleCenterX = rodX + floatWidth * 0.72f

    // Pivoting arm from guide rod to float body
    drawLine(
        color = onSurface.copy(alpha = 0.65f),
        start = Offset(rodX, anchorY),
        end = Offset(capsuleCenterX - floatWidth * 0.35f, capsuleY),
        strokeWidth = strokeWidth * 0.5f,
        cap = StrokeCap.Round
    )

    // Mounting collar on rod
    drawCircle(
        color = onSurface.copy(alpha = 0.75f),
        radius = strokeWidth * 0.7f,
        center = Offset(rodX, anchorY)
    )

    // Float body
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(capsuleCenterX - floatWidth / 2f, capsuleY - floatHeight / 2f),
        size = Size(floatWidth, floatHeight),
        cornerRadius = CornerRadius(floatHeight * 0.45f, floatHeight * 0.45f)
    )
    drawRoundRect(
        color = onSurface.copy(alpha = 0.78f),
        topLeft = Offset(capsuleCenterX - floatWidth / 2f, capsuleY - floatHeight / 2f),
        size = Size(floatWidth, floatHeight),
        cornerRadius = CornerRadius(floatHeight * 0.45f, floatHeight * 0.45f),
        style = Stroke(width = strokeWidth * 0.5f)
    )

    // Active reed state dot inside float capsule
    drawCircle(
        color = indicatorColor,
        radius = floatHeight * 0.24f,
        center = Offset(capsuleCenterX, capsuleY)
    )
}
