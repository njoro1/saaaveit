package io.saaaveit.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.saaaveit.app.R

/*
 * Type ramp from the frozen [Tokens.Type]: 12/13/14/15/17/21/26 sp, plus one sp
 * at every step under Comfortable. Nothing below 12 sp. Hanken Grotesk carries
 * prose and labels; IBM Plex Mono carries sizes, paths, percents and timestamps
 * so digits align across rows (desktop §9's "aligned numerics" rule).
 */

/** Font resources copied verbatim from `ui/fonts/` into `res/font/` (OFL 1.1). */
val HankenGrotesk =
    FontFamily(
        Font(R.font.hanken_grotesk_regular, FontWeight.Normal),
        Font(R.font.hanken_grotesk_medium, FontWeight.Medium),
        Font(R.font.hanken_grotesk_semibold, FontWeight.SemiBold),
        Font(R.font.hanken_grotesk_bold, FontWeight.Bold),
    )

val IbmPlexMono =
    FontFamily(
        Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
        Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
    )

/** The seven resolved sp sizes (and their raw ints, for line-height maths). */
data class SaaaveitTypeScale(val comfortable: Boolean = false) {
    private val boost: Int = if (comfortable) Tokens.Type.fontBoostComfortable else 0
    val tinySp = Tokens.Type.tiny + boost
    val smallSp = Tokens.Type.small + boost
    val bodySp = Tokens.Type.body + boost
    val labelSp = Tokens.Type.label + boost
    val titleSp = Tokens.Type.title + boost
    val h2Sp = Tokens.Type.h2 + boost
    val h1Sp = Tokens.Type.h1 + boost

    val tiny = tinySp.sp
    val small = smallSp.sp
    val body = bodySp.sp
    val label = labelSp.sp
    val title = titleSp.sp
    val h2 = h2Sp.sp
    val h1 = h1Sp.sp
}

/** Named styles, including the four numeric/technical styles. */
data class SaaaveitTextStyles(
    val tiny: TextStyle,
    val small: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val title: TextStyle,
    val h2: TextStyle,
    val h1: TextStyle,
    /** Byte sizes and fps counts. */
    val size: TextStyle,
    /** Save paths and file names. */
    val path: TextStyle,
    /** Percent readouts in the progress bar. */
    val percent: TextStyle,
    /** Timestamps in the library table. */
    val timestamp: TextStyle,
) {
    /** Monospace style at an arbitrary ramp size (e.g. a custom table cell). */
    fun mono(base: TextStyle): TextStyle = base.copy(fontFamily = IbmPlexMono)
}

data class SaaaveitTypography(
    val material3: Typography,
    val styles: SaaaveitTextStyles,
)

fun saaaveitTypography(scale: SaaaveitTypeScale): SaaaveitTypography {
    fun style(
        sizeSp: Int,
        weight: FontWeight = FontWeight.Normal,
    ) = TextStyle(
        fontFamily = HankenGrotesk,
        fontSize = sizeSp.sp,
        fontWeight = weight,
        lineHeight = (sizeSp * 1.3f).sp,
    )

    val tiny = style(scale.tinySp)
    val small = style(scale.smallSp)
    val body = style(scale.bodySp)
    val label = style(scale.labelSp, FontWeight.Medium)
    val title = style(scale.titleSp, FontWeight.SemiBold)
    val h2 = style(scale.h2Sp, FontWeight.SemiBold)
    val h1 =
        style(scale.h1Sp, FontWeight.Bold).copy(
            letterSpacing = (Tokens.Type.h1TrackingEm * Tokens.Type.h1).sp,
        )

    fun mono(base: TextStyle) =
        base.copy(
            fontFamily = IbmPlexMono,
            fontFeatureSettings = "tnum",
        )

    val styles =
        SaaaveitTextStyles(
            tiny = tiny,
            small = small,
            body = body,
            label = label,
            title = title,
            h2 = h2,
            h1 = h1,
            size = mono(small),
            path = mono(small),
            percent = mono(small),
            timestamp = mono(tiny),
        )
    val material =
        Typography().copy(
            displayLarge = h1,
            displayMedium = h1.copy(fontSize = scale.h2, fontWeight = FontWeight.SemiBold),
            displaySmall = h2,
            headlineLarge = h2,
            headlineMedium = title,
            headlineSmall = title,
            titleLarge = title,
            titleMedium = label,
            titleSmall = label.copy(fontSize = scale.body),
            bodyLarge = label.copy(fontSize = scale.label, fontWeight = FontWeight.Normal),
            bodyMedium = body,
            bodySmall = small,
            labelLarge = label,
            labelMedium = body,
            labelSmall = tiny,
        )
    return SaaaveitTypography(material3 = material, styles = styles)
}
