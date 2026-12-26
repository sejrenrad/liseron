package app.liseron.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.liseron.data.AppTheme

// Sober slate palette with neutral (untinted) surfaces.
private val Light = lightColorScheme(
    primary = Color(0xFF37474F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFD8DC),
    onPrimaryContainer = Color(0xFF102027),
    secondary = Color(0xFF546E7A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE3E7),
    onSecondaryContainer = Color(0xFF1C2A31),
    tertiary = Color(0xFF6D6A5F),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1B1C1D),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF1B1C1D),
    surfaceVariant = Color(0xFFE1E4E7),
    onSurfaceVariant = Color(0xFF44494D),
    outline = Color(0xFF74797D),
    outlineVariant = Color(0xFFC4C8CB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F4F5),
    surfaceContainer = Color(0xFFECEFF1),
    surfaceContainerHigh = Color(0xFFE6E9EB),
    surfaceContainerHighest = Color(0xFFE0E3E5),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB0BEC5),
    onPrimary = Color(0xFF1C2B33),
    primaryContainer = Color(0xFF37474F),
    onPrimaryContainer = Color(0xFFCFD8DC),
    secondary = Color(0xFF9EB1BB),
    onSecondary = Color(0xFF1C2B33),
    secondaryContainer = Color(0xFF2F3B42),
    onSecondaryContainer = Color(0xFFD6E0E6),
    tertiary = Color(0xFFCAC6B8),
    background = Color(0xFF121314),
    onBackground = Color(0xFFE3E3E3),
    surface = Color(0xFF121314),
    onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xFF3A3F42),
    onSurfaceVariant = Color(0xFFC2C7CA),
    outline = Color(0xFF8C9194),
    outlineVariant = Color(0xFF42474A),
    surfaceContainerLowest = Color(0xFF0D0E0F),
    surfaceContainerLow = Color(0xFF1A1C1D),
    surfaceContainer = Color(0xFF1E2021),
    surfaceContainerHigh = Color(0xFF282A2B),
    surfaceContainerHighest = Color(0xFF333536),
)

@Composable
fun LiseronTheme(theme: AppTheme, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) {
        AppTheme.SYSTEM -> isSystemInDarkTheme()
        AppTheme.LIGHT -> false
        AppTheme.DARK -> true
    }
    val context = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
