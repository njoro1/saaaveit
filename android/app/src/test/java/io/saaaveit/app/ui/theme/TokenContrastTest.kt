// AUTHORED, NOT RUN (ANDROID_PLAN.md §9 / ANDROID_PROGRESS.md rules).
// Pure JVM JUnit4 — no device, no network. Executes only in the single W4 gate.
// Mirrors desktop tests/test_theme_contrast.py against the FROZEN Tokens.kt.
// Relocated verbatim from ui/theme/qa/TokenContrastTest.kt.template; the
// template is intentionally left in place as the authored source of record.
package io.saaaveit.app.ui.theme

import androidx.compose.ui.graphics.Color
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.navigation.SettingsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TokenContrastTest {
    private fun rgba(argb: Long): FloatArray {
        val a = ((argb shr 24) and 0xFFL) / 255f
        val r = ((argb shr 16) and 0xFFL) / 255f
        val g = ((argb shr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        return floatArrayOf(a, r, g, b)
    }

    /** sRGB compositing, the same arithmetic as the desktop Qt test. */
    private fun blended(fg: Long, bg: Long): Color {
        val (fa, fr, fgC, fb) = rgba(fg)
        val (_, br, bgC, bb) = rgba(bg)
        return Color(
            red = fa * fr + (1f - fa) * br,
            green = fa * fgC + (1f - fa) * bgC,
            blue = fa * fb + (1f - fa) * bb,
        )
    }

    private fun luminance(c: Color): Float {
        fun channel(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * channel(c.red) + 0.7152f * channel(c.green) + 0.0722f * channel(c.blue)
    }

    private fun ratio(a: Color, b: Color): Float {
        val l1 = luminance(a)
        val l2 = luminance(b)
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }

    private fun assertAtLeast(floor: Float, actual: Float, message: String) {
        assertTrue("$message: %.2f:1 < %.2f:1".format(actual, floor), actual >= floor)
    }

    private val surfacesDark = listOf(
        Tokens.Dark.background,
        Tokens.Dark.surface,
        Tokens.Dark.surfaceAlt,
        Tokens.Dark.surfaceRaised,
        Tokens.Dark.inset,
    )
    private val surfacesLight = listOf(
        Tokens.Light.background,
        Tokens.Light.surface,
        Tokens.Light.surfaceAlt,
        Tokens.Light.surfaceRaised,
        Tokens.Light.inset,
    )
    private val textDark = listOf(Tokens.Dark.text, Tokens.Dark.textDim, Tokens.Dark.textMuted)
    private val textLight = listOf(Tokens.Light.text, Tokens.Light.textDim, Tokens.Light.textMuted)

    @Test
    fun accents_clear_aa_on_accent_ink() {
        for (accent in AccentName.entries) {
            val dark = Tokens.Accents.dark.getValue(accent)
            val light = Tokens.Accents.light.getValue(accent)
            assertAtLeast(
                4.5f,
                ratio(Color(dark.accent.toInt()), Color(dark.accentInk.toInt())),
                "$accent dark on accentInk",
            )
            assertAtLeast(
                4.5f,
                ratio(Color(light.accent.toInt()), Color(light.accentInk.toInt())),
                "$accent light on accentInk",
            )
        }
    }

    @Test
    fun cobalt_is_the_brand_default_in_both_themes() {
        assertEquals(AccentName.COBALT, SettingsUiState().accent)
        assertEquals(AppTheme.DARK, SettingsUiState().theme)
        assertEquals(Tokens.Accents.brandDark, Tokens.Accents.dark.getValue(AccentName.COBALT))
        assertEquals(Tokens.Accents.brandLight, Tokens.Accents.light.getValue(AccentName.COBALT))
    }

    @Test
    fun text_ramp_clears_aa_on_every_surface() {
        for (text in textDark) for (surface in surfacesDark) {
            assertAtLeast(
                4.5f,
                ratio(Color(text.toInt()), Color(surface.toInt())),
                "dark text on surface",
            )
        }
        for (text in textLight) for (surface in surfacesLight) {
            assertAtLeast(
                4.5f,
                ratio(Color(text.toInt()), Color(surface.toInt())),
                "light text on surface",
            )
        }
    }

    @Test
    fun status_colour_clears_aa_on_surface_raised() {
        for (c in listOf(Tokens.Dark.success, Tokens.Dark.warning, Tokens.Dark.error, Tokens.Dark.info)) {
            assertAtLeast(
                4.5f,
                ratio(Color(c.toInt()), Color(Tokens.Dark.surfaceRaised.toInt())),
                "dark status on surfaceRaised",
            )
        }
        for (c in listOf(Tokens.Light.success, Tokens.Light.warning, Tokens.Light.error, Tokens.Light.info)) {
            assertAtLeast(
                4.5f,
                ratio(Color(c.toInt()), Color(Tokens.Light.surfaceRaised.toInt())),
                "light status on surfaceRaised",
            )
        }
    }

    @Test
    fun borders_register_against_the_surface() {
        for (c in listOf(Tokens.Dark.borderSoft, Tokens.Dark.border, Tokens.Dark.borderStrong)) {
            assertAtLeast(
                1.2f,
                ratio(Color(c.toInt()), Color(Tokens.Dark.surface.toInt())),
                "dark hairline on surface",
            )
        }
        for (c in listOf(Tokens.Light.borderSoft, Tokens.Light.border, Tokens.Light.borderStrong)) {
            assertAtLeast(
                1.2f,
                ratio(Color(c.toInt()), Color(Tokens.Light.surface.toInt())),
                "light hairline on surface",
            )
        }
    }

    @Test
    fun running_text_clears_aa_on_each_accent_soft_tint() {
        for (accent in AccentName.entries) {
            val dark = Tokens.Accents.dark.getValue(accent)
            val light = Tokens.Accents.light.getValue(accent)
            for (text in listOf(Tokens.Dark.text, Tokens.Dark.textDim)) for (surface in surfacesDark) {
                assertAtLeast(
                    4.5f,
                    ratio(Color(text.toInt()), blended(dark.accentSoft, surface)),
                    "$accent dark accentSoft over surface",
                )
            }
            for (text in listOf(Tokens.Light.text, Tokens.Light.textDim)) for (surface in surfacesLight) {
                assertAtLeast(
                    4.5f,
                    ratio(Color(text.toInt()), blended(light.accentSoft, surface)),
                    "$accent light accentSoft over surface",
                )
            }
        }
    }

    @Test
    fun status_text_clears_aa_on_its_own_tint() {
        val dark = listOf(
            Triple(Tokens.Dark.success, Tokens.Dark.successTint, "success"),
            Triple(Tokens.Dark.warning, Tokens.Dark.warningTint, "warning"),
            Triple(Tokens.Dark.error, Tokens.Dark.errorTint, "error"),
            Triple(Tokens.Dark.info, Tokens.Dark.infoTint, "info"),
        )
        val light = listOf(
            Triple(Tokens.Light.success, Tokens.Light.successTint, "success"),
            Triple(Tokens.Light.warning, Tokens.Light.warningTint, "warning"),
            Triple(Tokens.Light.error, Tokens.Light.errorTint, "error"),
            Triple(Tokens.Light.info, Tokens.Light.infoTint, "info"),
        )
        for ((color, tint, name) in dark) for (surface in surfacesDark) {
            assertAtLeast(
                4.5f,
                ratio(Color(color.toInt()), blended(tint, surface)),
                "dark $name on its tint",
            )
        }
        for ((color, tint, name) in light) for (surface in surfacesLight) {
            assertAtLeast(
                4.5f,
                ratio(Color(color.toInt()), blended(tint, surface)),
                "light $name on its tint",
            )
        }
    }

    @Test
    fun raw_accent_is_a_shape_not_a_word_on_its_tint() {
        for (accent in AccentName.entries) {
            val dark = Tokens.Accents.dark.getValue(accent)
            val light = Tokens.Accents.light.getValue(accent)
            for (surface in surfacesDark) {
                assertAtLeast(
                    3f,
                    ratio(Color(dark.accent.toInt()), blended(dark.accentSoft, surface)),
                    "$accent dark shape on its tint",
                )
            }
            for (surface in surfacesLight) {
                assertAtLeast(
                    3f,
                    ratio(Color(light.accent.toInt()), blended(light.accentSoft, surface)),
                    "$accent light shape on its tint",
                )
            }
        }
    }

    @Test
    fun accent_on_tint_is_the_only_legal_accent_text_on_a_tint() {
        for (accent in AccentName.entries) {
            val dark = Tokens.Accents.dark.getValue(accent)
            val light = Tokens.Accents.light.getValue(accent)
            for (surface in surfacesDark) {
                assertAtLeast(
                    4.5f,
                    ratio(Color(dark.accentOnTint.toInt()), blended(dark.accentSoft, surface)),
                    "$accent dark accentOnTint on its tint",
                )
            }
            for (surface in surfacesLight) {
                assertAtLeast(
                    4.5f,
                    ratio(Color(light.accentOnTint.toInt()), blended(light.accentSoft, surface)),
                    "$accent light accentOnTint on its tint",
                )
            }
        }
    }
}
