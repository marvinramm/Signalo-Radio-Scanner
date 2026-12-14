package app.signalo.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.signalo.settings.AppSettings
import app.signalo.settings.Palette
import app.signalo.settings.ThemeMode

/** Whether the app is currently dark, following the theme setting. */
@Composable
fun isAppDark(s: AppSettings): Boolean = when (s.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private fun lightScheme(p: Palette): ColorScheme {
    val pr = Color(p.primary)
    val se = Color(p.secondary)
    val te = Color(p.tertiary)
    val base = Color(0xFFFCFBFF)
    fun tint(f: Float) = lerp(base, pr, f)
    return lightColorScheme(
        primary = pr,
        onPrimary = Color.White,
        primaryContainer = lerp(pr, Color.White, 0.84f),
        onPrimaryContainer = lerp(pr, Color.Black, 0.6f),
        secondary = se,
        onSecondary = Color.White,
        secondaryContainer = lerp(se, Color.White, 0.84f),
        onSecondaryContainer = lerp(se, Color.Black, 0.6f),
        tertiary = te,
        onTertiary = Color.White,
        tertiaryContainer = lerp(te, Color.White, 0.84f),
        onTertiaryContainer = lerp(te, Color.Black, 0.6f),
        background = base,
        surface = base,
        surfaceVariant = tint(0.1f),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = tint(0.03f),
        surfaceContainer = tint(0.05f),
        surfaceContainerHigh = tint(0.075f),
        surfaceContainerHighest = tint(0.1f),
        outlineVariant = lerp(Color(0xFFCAC4D0), pr, 0.12f),
    )
}

private fun darkScheme(p: Palette): ColorScheme {
    val pr = Color(p.primary)
    val se = Color(p.secondary)
    val te = Color(p.tertiary)
    val base = Color(0xFF121216)
    fun tint(f: Float) = lerp(base, pr, f)
    return darkColorScheme(
        primary = lerp(pr, Color.White, 0.55f),
        onPrimary = lerp(pr, Color.Black, 0.6f),
        primaryContainer = lerp(pr, Color.Black, 0.35f),
        onPrimaryContainer = lerp(pr, Color.White, 0.85f),
        secondary = lerp(se, Color.White, 0.5f),
        onSecondary = lerp(se, Color.Black, 0.6f),
        secondaryContainer = lerp(se, Color.Black, 0.45f),
        onSecondaryContainer = lerp(se, Color.White, 0.85f),
        tertiary = lerp(te, Color.White, 0.5f),
        onTertiary = lerp(te, Color.Black, 0.6f),
        tertiaryContainer = lerp(te, Color.Black, 0.45f),
        onTertiaryContainer = lerp(te, Color.White, 0.85f),
        background = base,
        surface = base,
        surfaceVariant = tint(0.14f),
        surfaceContainerLowest = lerp(base, Color.Black, 0.4f),
        surfaceContainerLow = tint(0.05f),
        surfaceContainer = tint(0.08f),
        surfaceContainerHigh = tint(0.11f),
        surfaceContainerHighest = tint(0.14f),
        outlineVariant = lerp(Color(0xFF49454F), pr, 0.15f),
    )
}

/** AMOLED: real black backgrounds, cards just slightly lifted. */
private fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(Color(0xFF0B0B0D), primary, 0.05f),
    surfaceContainer = lerp(Color(0xFF101013), primary, 0.07f),
    surfaceContainerHigh = lerp(Color(0xFF141417), primary, 0.09f),
    surfaceContainerHighest = lerp(Color(0xFF18181C), primary, 0.11f),
)

@Composable
fun SignaloTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    val context = LocalContext.current
    var scheme = when {
        settings.dynamicColor && dynamicColorAvailable -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkScheme(settings.palette)
        else -> lightScheme(settings.palette)
    }
    if (dark && settings.pureBlack) scheme = scheme.pureBlack()

    val r = settings.cornerRadius
    val shapes = remember(r) {
        Shapes(
            extraSmall = RoundedCornerShape((r / 4).dp),
            small = RoundedCornerShape((r / 2).dp),
            medium = RoundedCornerShape(r.dp),
            large = RoundedCornerShape((r + 4).dp),
            extraLarge = RoundedCornerShape((r + 8).dp),
        )
    }
    val density = LocalDensity.current
    val scaled = remember(density, settings.textSize) {
        Density(density.density, density.fontScale * settings.textSize.scale)
    }
    CompositionLocalProvider(LocalDensity provides scaled) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
    }
}

/** Brand accent (the yellow dot of the logo). */
val Accent = Color(0xFFFDE68A)
