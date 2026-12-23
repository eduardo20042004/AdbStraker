package com.revivelink.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class AppThemePreset(
    val id: String,
    val displayName: String,
    val isDark: Boolean,
    val swatchPrimary: Color,
    val swatchAccent: Color
) {
    SOFT_LIGHT("soft_light", "Soft Claro", false, Color(0xFFE0E5EC), Color(0xFFFF5A5F)),
    OBSIDIAN_DARK("obsidian_dark", "Obsidian Escuro", true, Color(0xFF1A1E26), Color(0xFFFF6B6B)),
    OCEAN_MIDNIGHT("ocean_midnight", "Oceano Noturno", true, Color(0xFF121B2B), Color(0xFF38BDF8)),
    MINT_SOFT("mint_soft", "Menta Suave", false, Color(0xFFDCE7E2), Color(0xFF0F766E));

    companion object {
        fun fromId(id: String?): AppThemePreset {
            return entries.firstOrNull { it.id == id } ?: SOFT_LIGHT
        }
    }
}

data class NeuPalette(
    val isDark: Boolean,
    val background: Color,
    val backgroundDeep: Color,
    val surface: Color,
    val surfaceBright: Color,
    val surfaceSunken: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val borderSoft: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentCoral: Color,
    val accentCoralLight: Color,
    val accentCoralSoft: Color,
    val accentCoralBorder: Color,
    val success: Color,
    val successBright: Color,
    val successSoft: Color,
    val cyanLive: Color,
    val cyanSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val error: Color,
    val errorSoft: Color
)

val SoftLightPalette = NeuPalette(
    isDark = false,
    background = Color(0xFFE0E5EC),
    backgroundDeep = Color(0xFFD6DCE5),
    surface = Color(0xFFE6EBF1),
    surfaceBright = Color(0xFFEDF1F7),
    surfaceSunken = Color(0xFFDCE2EA),
    lightShadow = Color(0xFFFFFFFF),
    darkShadow = Color(0xFFB3BECC),
    borderSoft = Color(0xB3FFFFFF),
    divider = Color(0xFFC8D0DC),
    textPrimary = Color(0xFF1F2937),
    textSecondary = Color(0xFF4B5563),
    textMuted = Color(0xFF6B7688),
    accentCoral = Color(0xFFFF5A5F),
    accentCoralLight = Color(0xFFFF8375),
    accentCoralSoft = Color(0xFFFBE6E4),
    accentCoralBorder = Color(0x80FF5A5F),
    success = Color(0xFF00B85C),
    successBright = Color(0xFF00E676),
    successSoft = Color(0xFFD7F0E3),
    cyanLive = Color(0xFF00A6CA),
    cyanSoft = Color(0xFFD9F2F8),
    amber = Color(0xFFD97706),
    amberSoft = Color(0xFFFAEBD4),
    error = Color(0xFFDC2626),
    errorSoft = Color(0xFFFCE2E2)
)

val ObsidianDarkPalette = NeuPalette(
    isDark = true,
    background = Color(0xFF1A1E26),
    backgroundDeep = Color(0xFF13161D),
    surface = Color(0xFF212630),
    surfaceBright = Color(0xFF2A313E),
    surfaceSunken = Color(0xFF151920),
    lightShadow = Color(0xFF2F3746),
    darkShadow = Color(0xFF0B0D12),
    borderSoft = Color(0x1FFFFFFF),
    divider = Color(0xFF313949),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF8B98AB),
    accentCoral = Color(0xFFFF6B6B),
    accentCoralLight = Color(0xFFFF8E82),
    accentCoralSoft = Color(0x33FF6B6B),
    accentCoralBorder = Color(0x99FF6B6B),
    success = Color(0xFF10E88A),
    successBright = Color(0xFF34F5A4),
    successSoft = Color(0x2610E88A),
    cyanLive = Color(0xFF00D1FF),
    cyanSoft = Color(0x2600D1FF),
    amber = Color(0xFFFBBF24),
    amberSoft = Color(0x29FBBF24),
    error = Color(0xFFF87171),
    errorSoft = Color(0x2EF87171)
)

val OceanMidnightPalette = NeuPalette(
    isDark = true,
    background = Color(0xFF121B2B),
    backgroundDeep = Color(0xFF0D1421),
    surface = Color(0xFF182438),
    surfaceBright = Color(0xFF20304A),
    surfaceSunken = Color(0xFF0E1624),
    lightShadow = Color(0xFF253854),
    darkShadow = Color(0xFF070B12),
    borderSoft = Color(0x2293C5FD),
    divider = Color(0xFF263854),
    textPrimary = Color(0xFFEFF6FF),
    textSecondary = Color(0xFFBFDBFE),
    textMuted = Color(0xFF849EC0),
    accentCoral = Color(0xFF38BDF8),
    accentCoralLight = Color(0xFF7DD3FC),
    accentCoralSoft = Color(0x2B38BDF8),
    accentCoralBorder = Color(0x9938BDF8),
    success = Color(0xFF10B981),
    successBright = Color(0xFF34D399),
    successSoft = Color(0x2610B981),
    cyanLive = Color(0xFF22D3EE),
    cyanSoft = Color(0x2622D3EE),
    amber = Color(0xFFFBBF24),
    amberSoft = Color(0x26FBBF24),
    error = Color(0xFFFB7185),
    errorSoft = Color(0x2EFB7185)
)

val MintSoftPalette = NeuPalette(
    isDark = false,
    background = Color(0xFFDCE7E2),
    backgroundDeep = Color(0xFFCFDCD6),
    surface = Color(0xFFE4EEE9),
    surfaceBright = Color(0xFFECF4F0),
    surfaceSunken = Color(0xFFD2E0DA),
    lightShadow = Color(0xFFFFFFFF),
    darkShadow = Color(0xFFA9BEB5),
    borderSoft = Color(0xB3FFFFFF),
    divider = Color(0xFFBCD0C8),
    textPrimary = Color(0xFF162C26),
    textSecondary = Color(0xFF3A574E),
    textMuted = Color(0xFF5D786F),
    accentCoral = Color(0xFF0F766E),
    accentCoralLight = Color(0xFF14968C),
    accentCoralSoft = Color(0xFFD2EEEB),
    accentCoralBorder = Color(0x800F766E),
    success = Color(0xFF059669),
    successBright = Color(0xFF10B981),
    successSoft = Color(0xFFD1F2E4),
    cyanLive = Color(0xFF0284C7),
    cyanSoft = Color(0xFFD8ECF8),
    amber = Color(0xFFD97706),
    amberSoft = Color(0xFFF9EAD2),
    error = Color(0xFFDC2626),
    errorSoft = Color(0xFFFBE1E1)
)

fun paletteFor(preset: AppThemePreset): NeuPalette = when (preset) {
    AppThemePreset.SOFT_LIGHT -> SoftLightPalette
    AppThemePreset.OBSIDIAN_DARK -> ObsidianDarkPalette
    AppThemePreset.OCEAN_MIDNIGHT -> OceanMidnightPalette
    AppThemePreset.MINT_SOFT -> MintSoftPalette
}

val LocalNeuPalette = staticCompositionLocalOf<NeuPalette> { SoftLightPalette }

// Dynamic theme-aware color accessors so every Composable responds instantaneously to theme changes
val NeuBackground: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.background

val NeuBackgroundDeep: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.backgroundDeep

val NeuSurface: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.surface

val NeuSurfaceBright: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.surfaceBright

val NeuSurfaceSunken: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.surfaceSunken

val NeuLightShadow: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.lightShadow

val NeuDarkShadow: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.darkShadow

val NeuBorderSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.borderSoft

val NeuDivider: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.divider

val NeuTextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.textPrimary

val NeuTextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.textSecondary

val NeuTextMuted: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.textMuted

val NeuAccentCoral: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.accentCoral

val NeuAccentCoralLight: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.accentCoralLight

val NeuAccentCoralSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.accentCoralSoft

val NeuAccentCoralBorder: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.accentCoralBorder

val NeuSuccess: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.success

val NeuSuccessBright: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.successBright

val NeuSuccessSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.successSoft

val NeuCyanLive: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.cyanLive

val NeuCyanSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.cyanSoft

val NeuAmber: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.amber

val NeuAmberSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.amberSoft

val NeuError: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.error

val NeuErrorSoft: Color
    @Composable @ReadOnlyComposable get() = LocalNeuPalette.current.errorSoft