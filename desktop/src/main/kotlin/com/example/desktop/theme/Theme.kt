package com.example.desktop.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Same palette as the Android app (`ui/theme/Color.kt`), so both versions look like one product. */
data class MorphColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val border: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val success: Color,
    val successSoft: Color,
    val isDark: Boolean
)

val MorphLightColors = MorphColors(
    bg = Color(0xFFF3F5FB),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEDF0F6),
    border = Color(0xFFE2E6EE),
    text = Color(0xFF10131A),
    textMuted = Color(0xFF5E6573),
    accent = Color(0xFF3050E3),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE5EAFC),
    danger = Color(0xFFC0362C),
    dangerSoft = Color(0xFFFBE4E1),
    success = Color(0xFF16875A),
    successSoft = Color(0xFFDDF2E7),
    isDark = false
)

val MorphDarkColors = MorphColors(
    bg = Color(0xFF0D1017),
    surface = Color(0xFF161A23),
    surface2 = Color(0xFF20252F),
    border = Color(0xFF2B313D),
    text = Color(0xFFE9ECF3),
    textMuted = Color(0xFF9AA3B5),
    accent = Color(0xFF7F95FF),
    onAccent = Color(0xFF0A1033),
    accentSoft = Color(0xFF222A4A),
    danger = Color(0xFFFF7A6E),
    dangerSoft = Color(0xFF3A1C1A),
    success = Color(0xFF4CC38A),
    successSoft = Color(0xFF173528),
    isDark = true
)

// Static category colours, identical to the Android tints.
val TintPdf = Color(0xFF3B5BE8)
val TintMerge = Color(0xFF5B6CF0)
val TintImage = Color(0xFF16A08A)
val TintZip = Color(0xFFE07A2E)
val TintCompress = Color(0xFF7356E8)

val RadiusSm = 12.dp
val RadiusMd = 16.dp
val RadiusCard = 20.dp
val RadiusPill = 24.dp

val LocalMorphColors = staticCompositionLocalOf { MorphLightColors }
val LocalReduceMotion = staticCompositionLocalOf { false }

val OmniBg: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.bg
val OmniSurface: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.surface
val OmniSurface2: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.surface2
val OmniBorder: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.border
val OmniText: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.text
val OmniTextMuted: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.textMuted
val OmniAccent: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.accent
val OmniOnAccent: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.onAccent
val OmniAccentSoft: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.accentSoft
val OmniDanger: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.danger
val OmniDangerSoft: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.dangerSoft
val OmniSuccess: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.success
val OmniSuccessSoft: Color @Composable @ReadOnlyComposable get() = LocalMorphColors.current.successSoft

enum class ThemeMode(val label: String) { SYSTEM("Sistema"), LIGHT("Chiaro"), DARK("Scuro") }

@Composable
fun MorphTheme(mode: ThemeMode, reduceMotion: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) MorphDarkColors else MorphLightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            background = colors.bg,
            surface = colors.surface,
            surfaceVariant = colors.surface2,
            onBackground = colors.text,
            onSurface = colors.text,
            onSurfaceVariant = colors.textMuted,
            outline = colors.border,
            error = colors.danger
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            background = colors.bg,
            surface = colors.surface,
            surfaceVariant = colors.surface2,
            onBackground = colors.text,
            onSurface = colors.text,
            onSurfaceVariant = colors.textMuted,
            outline = colors.border,
            error = colors.danger
        )
    }
    CompositionLocalProvider(LocalMorphColors provides colors, LocalReduceMotion provides reduceMotion) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}

/** Spring that collapses to an instant change when "Riduci animazioni" is on. */
@Composable
fun <T> motionSpec(dampingRatio: Float = 0.85f, stiffness: Float = Spring.StiffnessMediumLow): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

@Composable
fun <T> tweenSpec(durationMillis: Int = 220): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else tween(durationMillis)
