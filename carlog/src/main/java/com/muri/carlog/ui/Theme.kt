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

// "Bela" in light mode: white and light grey, graphite accents.
private val White = lightColorScheme(
    primary = Color(0xFF2F3437),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E5E8),
    onPrimaryContainer = Color(0xFF15191C),
    secondary = Color(0xFF5B6166),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EAED),
    onSecondaryContainer = Color(0xFF181C20),
    tertiary = Color(0xFF3D5A80),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9E4F2),
    onTertiaryContainer = Color(0xFF0E1D2E),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color.White,
    onBackground = Color(0xFF1A1C1E),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE1E3E6),
    onSurfaceVariant = Color(0xFF4A4F54),
    outline = Color(0xFF7A7F84),
    outlineVariant = Color(0xFFC9CCD0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F5F6),
    surfaceContainer = Color(0xFFEDEEF0),
    surfaceContainerHigh = Color(0xFFE6E8EA),
    surfaceContainerHighest = Color(0xFFDFE1E4),
)

// "Bela" in dark mode: near-black neutral greys with white accents, the dark twin of the white theme.
private val WhiteDark = darkColorScheme(
    primary = Color(0xFFE6E8EA),
    onPrimary = Color(0xFF1A1C1E),
    primaryContainer = Color(0xFF3A3E42),
    onPrimaryContainer = Color(0xFFF1F2F4),
    secondary = Color(0xFFC3C7CB),
    onSecondary = Color(0xFF2B2F33),
    secondaryContainer = Color(0xFF34383C),
    onSecondaryContainer = Color(0xFFE1E3E6),
    tertiary = Color(0xFFA9C7E8),
    onTertiary = Color(0xFF0F2A44),
    tertiaryContainer = Color(0xFF26405C),
    onTertiaryContainer = Color(0xFFD3E4F7),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121314),
    onBackground = Color(0xFFE4E6E8),
    surface = Color(0xFF121314),
    onSurface = Color(0xFFE4E6E8),
    surfaceVariant = Color(0xFF3A3E42),
    onSurfaceVariant = Color(0xFFC3C7CB),
    outline = Color(0xFF8D9196),
    outlineVariant = Color(0xFF3F4347),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF1A1C1E),
    surfaceContainer = Color(0xFF1F2123),
    surfaceContainerHigh = Color(0xFF292B2E),
    surfaceContainerHighest = Color(0xFF333639),
)

// "Siva" in light mode: soft light grey (darker than "Bela"), slate accents.
private val GreyLight = lightColorScheme(
    primary = Color(0xFF3F4A54),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5DAE0),
    onPrimaryContainer = Color(0xFF141C24),
    secondary = Color(0xFF5A626A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDADEE3),
    onSecondaryContainer = Color(0xFF171C21),
    tertiary = Color(0xFF3D5A80),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3DFEE),
    onTertiaryContainer = Color(0xFF0E1D2E),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFE4E7EA),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFE4E7EA),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFD3D7DB),
    onSurfaceVariant = Color(0xFF454A4F),
    outline = Color(0xFF757A7F),
    outlineVariant = Color(0xFFBEC2C7),
    surfaceContainerLowest = Color(0xFFF6F7F8),
    surfaceContainerLow = Color(0xFFEEF0F2),
    surfaceContainer = Color(0xFFE9ECEE),
    surfaceContainerHigh = Color(0xFFF1F3F5),
    surfaceContainerHighest = Color(0xFFD9DDE1),
)

// "Siva" in dark mode: a calm mid-dark grey without the green tint.
private val Grey = darkColorScheme(
    primary = Color(0xFFC9CED3),
    onPrimary = Color(0xFF22272B),
    primaryContainer = Color(0xFF474D53),
    onPrimaryContainer = Color(0xFFE3E7EB),
    secondary = Color(0xFFB9BEC3),
    onSecondary = Color(0xFF24292D),
    secondaryContainer = Color(0xFF3F4449),
    onSecondaryContainer = Color(0xFFDDE1E5),
    tertiary = Color(0xFFA9C7E8),
    onTertiary = Color(0xFF0F2A44),
    tertiaryContainer = Color(0xFF2E4A66),
    onTertiaryContainer = Color(0xFFD3E4F7),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF2B2E32),
    onBackground = Color(0xFFE4E6E8),
    surface = Color(0xFF2B2E32),
    onSurface = Color(0xFFE4E6E8),
    surfaceVariant = Color(0xFF43474C),
    onSurfaceVariant = Color(0xFFC3C7CB),
    outline = Color(0xFF8D9196),
    outlineVariant = Color(0xFF4A4E53),
    surfaceContainerLowest = Color(0xFF212427),
    surfaceContainerLow = Color(0xFF33373B),
    surfaceContainer = Color(0xFF383C40),
    surfaceContainerHigh = Color(0xFF42464A),
    surfaceContainerHighest = Color(0xFF4C5054),
)

/** Colour themes the owner can choose in Settings. */
enum class AppColors(val key: String) {
    /** Every theme is light or dark like the phone. The green of the app icon. */
    GREEN("green"),
    WHITE("white"),
    GREY("grey");

    companion object {
        fun of(key: String?): AppColors = entries.firstOrNull { it.key == key } ?: GREEN
    }
}

/** How opaque cards, pills and tiles are: slightly see-through over the background. */
const val CARD_ALPHA = 0.86f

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
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), colors: AppColors = AppColors.GREEN, content: @Composable () -> Unit) {
    val scheme = when (colors) {
        AppColors.GREEN -> if (dark) Dark else Light
        AppColors.WHITE -> if (dark) WhiteDark else White
        AppColors.GREY -> if (dark) Grey else GreyLight
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, typography = AppType, content = content)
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
