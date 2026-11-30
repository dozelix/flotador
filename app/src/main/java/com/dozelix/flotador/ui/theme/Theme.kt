package com.dozelix.flotador.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StatusColors(
    val ok: Color,
    val okContainer: Color,
    val seco: Color,
    val secoContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val idle: Color,
    val idleContainer: Color,
    val waterSurfaceHighlight: Color
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(
        ok = StatusOkLight,
        okContainer = StatusOkContainerLight,
        seco = StatusSecoLight,
        secoContainer = StatusSecoContainerLight,
        warning = StatusWarningLight,
        warningContainer = StatusWarningContainerLight,
        idle = StatusIdleLight,
        idleContainer = StatusIdleContainerLight,
        waterSurfaceHighlight = Color(0xFF7DD3FC)
    )
}

private val LightColorScheme = lightColorScheme(
    primary = OceanBlueLight,
    onPrimary = OnOceanBlueLight,
    primaryContainer = OceanContainerLight,
    onPrimaryContainer = OnOceanContainerLight,
    secondary = SlateTealLight,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    error = StatusSecoLight,
    errorContainer = StatusSecoContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = OceanBlueDark,
    onPrimary = OnOceanBlueDark,
    primaryContainer = OceanContainerDark,
    onPrimaryContainer = OnOceanContainerDark,
    secondary = SlateTealDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    error = StatusSecoDark,
    errorContainer = StatusSecoContainerDark
)

private val LightStatusColors = StatusColors(
    ok = StatusOkLight,
    okContainer = StatusOkContainerLight,
    seco = StatusSecoLight,
    secoContainer = StatusSecoContainerLight,
    warning = StatusWarningLight,
    warningContainer = StatusWarningContainerLight,
    idle = StatusIdleLight,
    idleContainer = StatusIdleContainerLight,
    waterSurfaceHighlight = Color(0xFF7DD3FC)
)

private val DarkStatusColors = StatusColors(
    ok = StatusOkDark,
    okContainer = StatusOkContainerDark,
    seco = StatusSecoDark,
    secoContainer = StatusSecoContainerDark,
    warning = StatusWarningDark,
    warningContainer = StatusWarningContainerDark,
    idle = StatusIdleDark,
    idleContainer = StatusIdleContainerDark,
    waterSurfaceHighlight = Color(0xFF0284C7)
)

@Composable
fun FlotadorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val statusColors = if (darkTheme) DarkStatusColors else LightStatusColors

    CompositionLocalProvider(LocalStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FlotadorTypography,
            content = content
        )
    }
}
