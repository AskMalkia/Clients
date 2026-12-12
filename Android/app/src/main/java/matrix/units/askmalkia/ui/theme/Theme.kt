package matrix.units.askmalkia.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color


private val DarkColorScheme = darkColorScheme(
    primary = PrimaryColor,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF004F53),
    onPrimaryContainer = PrimaryColor,

    secondary = SecondaryColor,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF0A3A42),
    onSecondaryContainer = SecondaryColor,

    tertiary = AccentColor,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF132C6E),
    onTertiaryContainer = Color(0xFFD6E2FF),

    background = Color.Black,
    onBackground = Color(0xFFEAF6F7),

    surface = Color.Black,
    onSurface = Color(0xFFEAF6F7),
    surfaceVariant = DisabledSlateColor,
    onSurfaceVariant = Color(0xFF9FB3BE),

    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = SurfaceContainerDark,
    surfaceContainerHighest = DisabledSlateColor,

    outline = Color(0xFF3A5263),
    outlineVariant = DisabledSlateColor,
)

@Composable
fun AskMalkiaTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val activeScheme = if (darkTheme || !dynamicColor) DarkColorScheme else DarkColorScheme

    MaterialTheme(
        colorScheme = activeScheme,
        typography = Typography,
        content = content
    )
}