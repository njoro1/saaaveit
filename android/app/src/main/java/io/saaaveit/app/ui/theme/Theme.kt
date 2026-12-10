package io.saaaveit.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme

/*
 * Material 3 implementation of the frozen [Tokens] contract (plan Â§8.5).
 *
 * Tokens.kt is frozen and is never edited here. This file resolves the packed
 * ARGB constants into Compose values, maps them onto a [ColorScheme], and
 * publishes the full token set through [LocalSaaaveitTokens] so components
 * never invent a colour, radius, duration or size of their own.
 *
 * Two hard rules are encoded here, not merely documented:
 *  - `primaryContainer` / `onPrimaryContainer` use `accentSoft` and
 *    `accentOnTint`. Raw `accent` is a FILL; it is never text on a tint.
 *  - [SaaaveitMotion] reports zero durations when reduced motion is on, so
 *    every component that reads it stops animating without a second query.
 */

/** One resolved spacing step, in dp. `xs` never grows under Comfortable. */
data class SaaaveitSpacing(
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val xxl: Dp,
)

/** Resolved control/row heights. */
data class SaaaveitDimensions(
    val controlHeight: Dp,
    val controlHeightSmall: Dp,
    val rowHeight: Dp,
    val inputHeight: Dp,
    val selectHeight: Dp,
    val primaryActionHeight: Dp,
    val topBarHeight: Dp,
    val statusBarHeight: Dp,
    val minTouchTarget: Dp,
)

data class SaaaveitRadii(
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val card: Dp,
    val dialog: Dp,
    val pill: Dp,
)

/** Non-M3 surface and semantic colours that the frozen contract defines. */
data class SaaaveitColors(
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val surfaceRaised: Color,
    val inset: Color,
    val headerBackground: Color,
    val borderSoft: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textDim: Color,
    val textMuted: Color,
    val statusOnFill: Color,
    val fieldSecretBackground: Color,
    val scrim: Color,
    val shadowColor: Color,
    val shadowOpacityCard: Float,
    val shadowOpacityOverlay: Float,
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val successTint: Color,
    val warningTint: Color,
    val errorTint: Color,
    val infoTint: Color,
)

/** A tone's three colours, already converted from the frozen `Long`s. */
data class ToneColors(val color: Color, val tint: Color, val border: Color)

/**
 * `toneColor` / `toneTint` / `toneBorder` from Theme.qml. `ACC` resolves to the
 * active accent: `accent` as a fill, `accentSoft` as tint, `accentLine` border.
 */
data class SaaaveitTones(
    val ok: ToneColors,
    val warn: ToneColors,
    val err: ToneColors,
    val info: ToneColors,
    val acc: ToneColors,
    val muted: ToneColors,
) {
    fun resolve(tone: Tokens.SemanticTone): ToneColors =
        when (tone) {
            Tokens.SemanticTone.OK -> ok
            Tokens.SemanticTone.WARN -> warn
            Tokens.SemanticTone.ERR -> err
            Tokens.SemanticTone.INFO -> info
            Tokens.SemanticTone.ACC -> acc
            Tokens.SemanticTone.MUTED -> muted
        }
}

/** Durations in milliseconds; all zero when reduced motion is enabled. */
data class SaaaveitMotion(
    val press: Int,
    val fade: Int,
    val reveal: Int,
    val bar: Int,
    val sweep: Int,
)

/** Everything a component needs, resolved once per theme/accent/preference. */
data class SaaaveitThemeTokens(
    val isDark: Boolean,
    val accentName: AccentName,
    val comfortable: Boolean,
    val reducedMotion: Boolean,
    val spacing: SaaaveitSpacing,
    val dimensions: SaaaveitDimensions,
    val radii: SaaaveitRadii,
    val colors: SaaaveitColors,
    val accents: Tokens.AccentTokens,
    val tones: SaaaveitTones,
    val motion: SaaaveitMotion,
    val typeScale: SaaaveitTypeScale,
    val typography: SaaaveitTypography,
) {
    fun colorScheme(): ColorScheme {
        val primary = Color(accents.accent.toInt())
        val onPrimary = Color(accents.accentInk.toInt())
        // accentSoft + accentOnTint is the ONLY legal accent text-on-tint pair.
        val primaryContainer = Color(accents.accentSoft.toInt())
        val onPrimaryContainer = Color(accents.accentOnTint.toInt())
        return if (isDark) {
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = colors.textDim,
                onSecondary = colors.background,
                secondaryContainer = colors.surfaceAlt,
                onSecondaryContainer = colors.text,
                tertiary = colors.info,
                onTertiary = colors.statusOnFill,
                tertiaryContainer = colors.infoTint,
                onTertiaryContainer = colors.info,
                background = colors.background,
                onBackground = colors.text,
                surface = colors.surface,
                onSurface = colors.text,
                surfaceVariant = colors.surfaceRaised,
                onSurfaceVariant = colors.textMuted,
                surfaceTint = primary,
                error = colors.error,
                onError = colors.statusOnFill,
                errorContainer = colors.errorTint,
                onErrorContainer = colors.error,
                outline = colors.borderStrong,
                outlineVariant = colors.border,
                scrim = colors.scrim,
                inverseSurface = colors.text,
                inverseOnSurface = colors.background,
                inversePrimary = onPrimaryContainer,
            )
        } else {
            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = colors.textDim,
                onSecondary = colors.surface,
                secondaryContainer = colors.surfaceAlt,
                onSecondaryContainer = colors.text,
                tertiary = colors.info,
                onTertiary = colors.statusOnFill,
                tertiaryContainer = colors.infoTint,
                onTertiaryContainer = colors.info,
                background = colors.background,
                onBackground = colors.text,
                surface = colors.surface,
                onSurface = colors.text,
                surfaceVariant = colors.surfaceRaised,
                onSurfaceVariant = colors.textMuted,
                surfaceTint = primary,
                error = colors.error,
                onError = colors.statusOnFill,
                errorContainer = colors.errorTint,
                onErrorContainer = colors.error,
                outline = colors.borderStrong,
                outlineVariant = colors.border,
                scrim = colors.scrim,
                inverseSurface = colors.text,
                inverseOnSurface = colors.surface,
                inversePrimary = onPrimaryContainer,
            )
        }
    }

    fun shapes(): Shapes =
        Shapes(
            extraSmall = RoundedCornerShape(radii.xs),
            small = RoundedCornerShape(radii.sm),
            medium = RoundedCornerShape(radii.md),
            large = RoundedCornerShape(radii.lg),
            extraLarge = RoundedCornerShape(radii.xl),
        )
}

/** The token set all components read. Defaults keep standalone previews legal. */
val LocalSaaaveitTokens = compositionLocalOf { defaultTokens() }

/** Convenience gate for every animation; mirrors `LocalSaaaveitTokens.current.reducedMotion`. */
val LocalReducedMotion = compositionLocalOf { false }

/**
 * Install the Saaaveit design system. `theme`, `accent`, `comfortable` and
 * `reducedMotion` are the four persisted Settings values (Routes.SettingsUiState).
 */
@Composable
fun SaaaveitTheme(
    theme: AppTheme = AppTheme.DARK,
    accent: AccentName = AccentName.COBALT,
    comfortable: Boolean = false,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val tokens =
        remember(theme, accent, comfortable, reducedMotion) {
            resolveTokens(theme, accent, comfortable, reducedMotion)
        }
    val scheme = remember(tokens) { tokens.colorScheme() }
    val shapes = remember(tokens) { tokens.shapes() }
    CompositionLocalProvider(
        LocalSaaaveitTokens provides tokens,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = tokens.typography.material3,
            shapes = shapes,
            content = content,
        )
    }
}

/** Current token set, for components and tests. */
val currentTokens: SaaaveitThemeTokens
    @Composable get() = LocalSaaaveitTokens.current

private fun defaultTokens(): SaaaveitThemeTokens =
    resolveTokens(AppTheme.DARK, AccentName.COBALT, comfortable = false, reducedMotion = false)

private fun resolveTokens(
    theme: AppTheme,
    accent: AccentName,
    comfortable: Boolean,
    reducedMotion: Boolean,
): SaaaveitThemeTokens {
    val isDark = theme == AppTheme.DARK
    // Tokens.Dark and Tokens.Light are distinct objects with no common declared
    // type, so resolve each field explicitly rather than through a shared var.
    val accentTokens = Tokens.Accents.resolve(accent, isDark)
    val spacing =
        if (comfortable) {
            SaaaveitSpacing(
                xs = Tokens.Spacing.Comfortable.xs.dp,
                sm = Tokens.Spacing.Comfortable.sm.dp,
                md = Tokens.Spacing.Comfortable.md.dp,
                lg = Tokens.Spacing.Comfortable.lg.dp,
                xl = Tokens.Spacing.Comfortable.xl.dp,
                xxl = Tokens.Spacing.Comfortable.xxl.dp,
            )
        } else {
            SaaaveitSpacing(
                xs = Tokens.Spacing.xs.dp,
                sm = Tokens.Spacing.sm.dp,
                md = Tokens.Spacing.md.dp,
                lg = Tokens.Spacing.lg.dp,
                xl = Tokens.Spacing.xl.dp,
                xxl = Tokens.Spacing.xxl.dp,
            )
        }
    val dims =
        if (comfortable) {
            SaaaveitDimensions(
                controlHeight = Tokens.Dim.Comfortable.controlHeight.dp,
                controlHeightSmall = Tokens.Dim.Comfortable.controlHeightSmall.dp,
                rowHeight = Tokens.Dim.Comfortable.rowHeight.dp,
                inputHeight = Tokens.Dim.Comfortable.inputHeight.dp,
                selectHeight = Tokens.Dim.Comfortable.selectHeight.dp,
                primaryActionHeight = Tokens.Dim.Comfortable.primaryActionHeight.dp,
                topBarHeight = Tokens.Dim.topBarHeight.dp,
                statusBarHeight = Tokens.Dim.statusBarHeight.dp,
                minTouchTarget = Tokens.Accessibility.minTouchTargetDp.dp,
            )
        } else {
            SaaaveitDimensions(
                controlHeight = Tokens.Dim.controlHeight.dp,
                controlHeightSmall = Tokens.Dim.controlHeightSmall.dp,
                rowHeight = Tokens.Dim.rowHeight.dp,
                inputHeight = Tokens.Dim.inputHeight.dp,
                selectHeight = Tokens.Dim.selectHeight.dp,
                primaryActionHeight = Tokens.Dim.primaryActionHeight.dp,
                topBarHeight = Tokens.Dim.topBarHeight.dp,
                statusBarHeight = Tokens.Dim.statusBarHeight.dp,
                minTouchTarget = Tokens.Accessibility.minTouchTargetDp.dp,
            )
        }
    val radii =
        SaaaveitRadii(
            xs = Tokens.Radii.xs.dp,
            sm = Tokens.Radii.sm.dp,
            md = Tokens.Radii.md.dp,
            lg = Tokens.Radii.lg.dp,
            xl = Tokens.Radii.xl.dp,
            card = Tokens.Radii.card.dp,
            dialog = Tokens.Radii.dialog.dp,
            pill = Tokens.Radii.pill.dp,
        )
    val colors =
        SaaaveitColors(
            background = paletteColor(isDark, Tokens.Dark.background, Tokens.Light.background),
            surface = paletteColor(isDark, Tokens.Dark.surface, Tokens.Light.surface),
            surfaceAlt = paletteColor(isDark, Tokens.Dark.surfaceAlt, Tokens.Light.surfaceAlt),
            surfaceRaised = paletteColor(isDark, Tokens.Dark.surfaceRaised, Tokens.Light.surfaceRaised),
            inset = paletteColor(isDark, Tokens.Dark.inset, Tokens.Light.inset),
            headerBackground = paletteColor(isDark, Tokens.Dark.headerBackground, Tokens.Light.headerBackground),
            borderSoft = paletteColor(isDark, Tokens.Dark.borderSoft, Tokens.Light.borderSoft),
            border = paletteColor(isDark, Tokens.Dark.border, Tokens.Light.border),
            borderStrong = paletteColor(isDark, Tokens.Dark.borderStrong, Tokens.Light.borderStrong),
            text = paletteColor(isDark, Tokens.Dark.text, Tokens.Light.text),
            textDim = paletteColor(isDark, Tokens.Dark.textDim, Tokens.Light.textDim),
            textMuted = paletteColor(isDark, Tokens.Dark.textMuted, Tokens.Light.textMuted),
            statusOnFill = paletteColor(isDark, Tokens.Dark.statusOnFill, Tokens.Light.statusOnFill),
            fieldSecretBackground =
                paletteColor(
                    isDark,
                    Tokens.Dark.fieldSecretBackground,
                    Tokens.Light.fieldSecretBackground,
                ),
            scrim = paletteColor(isDark, Tokens.Dark.scrim, Tokens.Light.scrim),
            shadowColor = paletteColor(isDark, Tokens.Dark.shadowColor, Tokens.Light.shadowColor),
            shadowOpacityCard = if (isDark) Tokens.Dark.shadowOpacityCard else Tokens.Light.shadowOpacityCard,
            shadowOpacityOverlay = if (isDark) Tokens.Dark.shadowOpacityOverlay else Tokens.Light.shadowOpacityOverlay,
            success = paletteColor(isDark, Tokens.Dark.success, Tokens.Light.success),
            warning = paletteColor(isDark, Tokens.Dark.warning, Tokens.Light.warning),
            error = paletteColor(isDark, Tokens.Dark.error, Tokens.Light.error),
            info = paletteColor(isDark, Tokens.Dark.info, Tokens.Light.info),
            successTint = paletteColor(isDark, Tokens.Dark.successTint, Tokens.Light.successTint),
            warningTint = paletteColor(isDark, Tokens.Dark.warningTint, Tokens.Light.warningTint),
            errorTint = paletteColor(isDark, Tokens.Dark.errorTint, Tokens.Light.errorTint),
            infoTint = paletteColor(isDark, Tokens.Dark.infoTint, Tokens.Light.infoTint),
        )
    val tones =
        SaaaveitTones(
            ok = paletteTone(isDark, Tokens.TonesDark.ok, Tokens.TonesLight.ok),
            warn = paletteTone(isDark, Tokens.TonesDark.warn, Tokens.TonesLight.warn),
            err = paletteTone(isDark, Tokens.TonesDark.err, Tokens.TonesLight.err),
            info = paletteTone(isDark, Tokens.TonesDark.info, Tokens.TonesLight.info),
            acc =
                ToneColors(
                    color = Color(accentTokens.accent.toInt()),
                    tint = Color(accentTokens.accentSoft.toInt()),
                    border = Color(accentTokens.accentLine.toInt()),
                ),
            muted = paletteTone(isDark, Tokens.TonesDark.muted, Tokens.TonesLight.muted),
        )
    val motion =
        if (reducedMotion) {
            SaaaveitMotion(press = 0, fade = 0, reveal = 0, bar = 0, sweep = 0)
        } else {
            SaaaveitMotion(
                press = Tokens.Motion.press,
                fade = Tokens.Motion.fade,
                reveal = Tokens.Motion.reveal,
                bar = Tokens.Motion.bar,
                sweep = Tokens.Motion.sweep,
            )
        }
    val scale = SaaaveitTypeScale(comfortable = comfortable)
    return SaaaveitThemeTokens(
        isDark = isDark,
        accentName = accent,
        comfortable = comfortable,
        reducedMotion = reducedMotion,
        spacing = spacing,
        dimensions = dims,
        radii = radii,
        colors = colors,
        accents = accentTokens,
        tones = tones,
        motion = motion,
        typeScale = scale,
        typography = saaaveitTypography(scale),
    )
}

/** Resolve one packed ARGB constant from the frozen dark/light token pair. */
private fun paletteColor(
    isDark: Boolean,
    dark: Long,
    light: Long,
): Color = Color((if (isDark) dark else light).toInt())

/** Resolve one semantic tone from the frozen dark/light token pair. */
private fun paletteTone(
    isDark: Boolean,
    dark: Tokens.ToneTokens,
    light: Tokens.ToneTokens,
): ToneColors = (if (isDark) dark else light).toColors()

private fun Tokens.ToneTokens.toColors(): ToneColors =
    ToneColors(
        color = Color(color.toInt()),
        tint = Color(tint.toInt()),
        border = Color(border.toInt()),
    )

/** True when the surrounding [SaaaveitTheme] has reduced motion enabled. */
@Composable
fun reducedMotionEnabled(): Boolean = LocalReducedMotion.current
