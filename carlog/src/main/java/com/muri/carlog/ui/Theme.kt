package com.muri.carlog.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muri.carlog.core.Status

// Brand palette: the green of the app icon and the website, with warm and cool accents.
private val Light = lightColorScheme(
    primary = Color(0xFF1F7A3A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F0C4),
    onPrimaryContainer = Color(0xFF00210B),
    secondary = Color(0xFF4F6354),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E8D5),
    onSecondaryContainer = Color(0xFF0C1F13),
    tertiary = Color(0xFF2B6385),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCAE6FF),
    onTertiaryContainer = Color(0xFF001E30),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6FAF5),
    onBackground = Color(0xFF181D19),
    surface = Color(0xFFF6FAF5),
    onSurface = Color(0xFF181D19),
    surfaceVariant = Color(0xFFDDE5DB),
    onSurfaceVariant = Color(0xFF414941),
    outline = Color(0xFF717970),
    outlineVariant = Color(0xFFC1C9BF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5EF),
    surfaceContainer = Color(0xFFEAEFE9),
    surfaceContainerHigh = Color(0xFFE4EAE3),
    surfaceContainerHighest = Color(0xFFDFE4DE),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8DD9A0),
    onPrimary = Color(0xFF003918),
    primaryContainer = Color(0xFF005226),
    onPrimaryContainer = Color(0xFFB9F0C4),
    secondary = Color(0xFFB6CCB9),
    onSecondary = Color(0xFF213527),
    secondaryContainer = Color(0xFF374B3D),
    onSecondaryContainer = Color(0xFFD2E8D5),
    tertiary = Color(0xFF97CCF3),
    onTertiary = Color(0xFF00344F),
    tertiaryContainer = Color(0xFF094B6C),
    onTertiaryContainer = Color(0xFFCAE6FF),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1511),
    onBackground = Color(0xFFDFE4DE),
    surface = Color(0xFF0F1511),
    onSurface = Color(0xFFDFE4DE),
    surfaceVariant = Color(0xFF414941),
    onSurfaceVariant = Color(0xFFC1C9BF),
    outline = Color(0xFF8B938A),
    outlineVariant = Color(0xFF414941),
    surfaceContainerLowest = Color(0xFF0A0F0B),
    surfaceContainerLow = Color(0xFF181D19),
    surfaceContainer = Color(0xFF1C211D),
    surfaceContainerHigh = Color(0xFF262B27),
    surfaceContainerHighest = Color(0xFF313631),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val AppType = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** The app's own colours (also on phones with "dynamic colour"), so it looks the same everywhere. */
@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, typography = AppType, content = content)
}

/** Strong colour of a status: icons, dots, the side stripe of a card. */
@Composable
@ReadOnlyComposable
fun Status.color(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (this) {
        Status.OVERDUE -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
        Status.DUE_SOON -> if (dark) Color(0xFFFFB74D) else Color(0xFFD35400)
        Status.CHECK -> if (dark) Color(0xFF90CAF9) else Color(0xFF1565C0)
        Status.OK -> MaterialTheme.colorScheme.primary
        Status.UNKNOWN -> MaterialTheme.colorScheme.outline
    }
}

/** Soft background for a status pill. */
@Composable
@ReadOnlyComposable
fun Status.container(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (this) {
        Status.OVERDUE -> if (dark) Color(0xFF5C1A17) else Color(0xFFFFE1DD)
        Status.DUE_SOON -> if (dark) Color(0xFF5A3500) else Color(0xFFFFE6CC)
        Status.CHECK -> if (dark) Color(0xFF0D3A5C) else Color(0xFFDCEBFF)
        Status.OK -> MaterialTheme.colorScheme.primaryContainer
        Status.UNKNOWN -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Text style for big numbers (km, counts) in headers and stat tiles. */
val StatNumber = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp)
