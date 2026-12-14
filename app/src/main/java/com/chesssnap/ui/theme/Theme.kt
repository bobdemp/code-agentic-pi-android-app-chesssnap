package com.chesssnap.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/**
 * The app has one look, and it is Chesspector's dark interface with the blue of its board in place of
 * Chesspector's green (ADR-0014).
 *
 * The warm charcoal surfaces and the cream text are Chesspector's, as is the soft red it uses for a
 * warning. The blue is the reference board's own: a medium blue for the things that are pressed,
 * carrying dark text so a filled button stays readable, and the bright cyan it paints its file and
 * rank labels with for the things that point. There is no light scheme, because the Board the owner
 * chose is a dark object and every screen is built around it.
 */
private val ChessSnapColours = darkColorScheme(
    primary = Color(0xFF2E9CC4),
    onPrimary = Color(0xFF04212A),
    primaryContainer = Color(0xFF12475A),
    onPrimaryContainer = Color(0xFFBDECFA),
    inversePrimary = Color(0xFF63D6F5),
    secondary = Color(0xFF9FB8C1),
    onSecondary = Color(0xFF10262D),
    secondaryContainer = Color(0xFF2C454E),
    onSecondaryContainer = Color(0xFFD6EAF0),
    tertiary = Color(0xFF63D6F5),
    onTertiary = Color(0xFF04212A),
    tertiaryContainer = Color(0xFF14576B),
    onTertiaryContainer = Color(0xFFC7F0FD),
    background = Color(0xFF262522),
    onBackground = Color(0xFFF4F1EC),
    // The top bar sits one shade above the page, the way Chesspector's does.
    surface = Color(0xFF1A1916),
    onSurface = Color(0xFFF4F1EC),
    surfaceVariant = Color(0xFF302E2B),
    onSurfaceVariant = Color(0xFFCBC5BC),
    surfaceTint = Color(0xFF2E9CC4),
    inverseSurface = Color(0xFFF4F1EC),
    inverseOnSurface = Color(0xFF262522),
    error = Color(0xFFC37B76),
    onError = Color(0xFF2B1210),
    errorContainer = Color(0xFF5A2420),
    onErrorContainer = Color(0xFFFFDAD5),
    outline = Color(0xFF5A5550),
    outlineVariant = Color(0xFF3D3A36),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A3733),
    surfaceDim = Color(0xFF1A1916),
    surfaceContainer = Color(0xFF262522),
    surfaceContainerHigh = Color(0xFF302E2B),
    surfaceContainerHighest = Color(0xFF3A3733),
    surfaceContainerLow = Color(0xFF1E1D1A),
    surfaceContainerLowest = Color(0xFF121110),
)

/** Chesspector's app bars are bold; the rest of the type scale is Material's own. */
private val ChessSnapTypography = Typography().let { typography ->
    typography.copy(titleLarge = typography.titleLarge.copy(fontWeight = FontWeight.Bold))
}

@Composable
fun ChessSnapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ChessSnapColours,
        typography = ChessSnapTypography,
        content = content,
    )
}
