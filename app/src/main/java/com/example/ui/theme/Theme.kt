package com.example.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class AppThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

class ThemePreferenceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun getThemeMode(): AppThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        return AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.SYSTEM
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_theme_prefs"
        private const val KEY_THEME_MODE = "app_theme_mode"
    }
}

private val DarkColorScheme = darkColorScheme(
    primary = BrandOrangeDark,
    onPrimary = OnBrandOrangeDark,
    primaryContainer = BrandOrangeContainerDark,
    onPrimaryContainer = OnBrandOrangeContainerDark,
    secondary = WarmAmberDark,
    onSecondary = OnWarmAmberDark,
    secondaryContainer = WarmAmberContainerDark,
    onSecondaryContainer = OnWarmAmberContainerDark,
    tertiary = SkyBlueDark,
    onTertiary = OnSkyBlueDark,
    tertiaryContainer = SkyBlueContainerDark,
    onTertiaryContainer = OnSkyBlueContainerDark,
    background = ObsidianBackground,
    onBackground = IvoryInk,
    surface = GraphiteSurface,
    onSurface = IvoryInk,
    surfaceVariant = ElevatedStudioSurface,
    onSurfaceVariant = SlateMutedInk,
    outline = StudioOutlineDark,
)

private val LightColorScheme = lightColorScheme(
    primary = BrandOrangeLight,
    onPrimary = OnBrandOrangeLight,
    primaryContainer = BrandOrangeContainerLight,
    onPrimaryContainer = OnBrandOrangeContainerLight,
    secondary = WarmAmberLight,
    onSecondary = OnWarmAmberLight,
    secondaryContainer = WarmAmberContainerLight,
    onSecondaryContainer = OnWarmAmberContainerLight,
    tertiary = SkyBlueLight,
    onTertiary = OnSkyBlueLight,
    tertiaryContainer = SkyBlueContainerLight,
    onTertiaryContainer = OnSkyBlueContainerLight,
    background = PaperBackground,
    onBackground = CharcoalInk,
    surface = PurePaperSurface,
    onSurface = CharcoalInk,
    surfaceVariant = WarmPaperVariant,
    onSurfaceVariant = WarmMutedInk,
    outline = PaperOutline,
)

val OndaCastShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun OndaCastTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OndaCastTypography,
        shapes = OndaCastShapes,
        content = content,
    )
}
