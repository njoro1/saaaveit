package io.saaaveit.app.ui.theme

import io.saaaveit.app.domain.model.AccentName

/**
 * Single source of design tokens, ported from `ui/qml/Theme.qml` per plan §8.5.
 *
 * Colours are packed `0xAARRGGBB` `Long`s so `Theme.kt` can pass them straight
 * to `androidx.compose.ui.graphics.Color(...)` without a string parse. Where
 * Theme.qml derives a value at runtime (`Qt.lighter`, `Qt.darker`, translucent
 * fills), the equivalent resolved value is written out here so the contract is
 * a plain constant and snapshots are deterministic.
 *
 * CONTRAST (W4 gate, plan §9): the ported `test_theme_contrast.py` re-derives
 * WCAG ratios from these values and enforces the floors **including tints**:
 * body text >= 4.5:1 on every surface and every semantic/accent tint; large
 * text and UI shapes >= 3:1; hairline borders >= 1.2:1 against `surface`
 * (WCAG 1.4.11). Status is never colour alone (WCAG 1.4.1) — see
 * [StatusMarkState]. Raw `accent` must never be used as plain text on
 * `accentSoft` (worst case 3.57:1); use `accentOnTint` there.
 *
 * Coordinator resolution (2026-11-27): Theme.qml defines six swatches — cobalt,
 * iris, azure, mint, amber, rose — with cobalt as the brand default. All six are
 * picker choices here; [Accents.brandDark]/[Accents.brandLight] are aliases of
 * the cobalt entry for branding use. The earlier "five accents" wording in the
 * plan is superseded by this contract.
 */
object Tokens {
    /** 4 dp base. `xs` is fixed; other steps grow under Comfortable. */
    object Spacing {
        const val xs = 4
        const val sm = 8
        const val md = 12
        const val lg = 16
        const val xl = 24
        const val xxl = 32

        object Comfortable {
            const val xs = 4
            const val sm = 10
            const val md = 14
            const val lg = 20
            const val xl = 28
            const val xxl = 38
        }
    }

    object Radii {
        const val xs = 6
        const val sm = 8
        const val md = 10
        const val lg = 12
        const val xl = 16
        const val card = 14
        const val dialog = 16
        const val pill = 999
    }

    /** sp ramp; Comfortable adds +1 to every step. Nothing below 12. */
    object Type {
        const val tiny = 12
        const val small = 13
        const val body = 14
        const val label = 15
        const val title = 17
        const val h2 = 21
        const val h1 = 26
        const val fontBoostComfortable = 1

        /** `h1 { letter-spacing: -.01em }` expressed as a fraction of the size. */
        const val h1TrackingEm = -0.01f
    }

    object Dim {
        const val controlHeight = 34
        const val controlHeightSmall = 28
        const val rowHeight = 34
        const val inputHeight = 44
        const val selectHeight = 38
        const val primaryActionHeight = 40
        const val topBarHeight = 48
        const val statusBarHeight = 30

        object Comfortable {
            const val controlHeight = 38
            const val controlHeightSmall = 32
            const val rowHeight = 40
            const val inputHeight = 48
            const val selectHeight = 42
            const val primaryActionHeight = 44
        }
    }

    /** Durations in ms. Every one is forced to 0 when reduced motion is on. */
    object Motion {
        const val press = 90
        const val fade = 140
        const val reveal = 160
        const val bar = 200
        const val sweep = 1100
    }

    object Accessibility {
        const val minTouchTargetDp = 48
        const val tooltipDelayMs = 400
    }

    /** Night surfaces from Theme.qml. */
    object Dark {
        const val background = 0xFF121418L
        const val surface = 0xFF191C22L
        const val surfaceAlt = 0xFF20242BL
        const val surfaceRaised = 0xFF282D36L
        const val inset = 0xFF0E1013L
        const val headerBackground = 0xFF191C22L
        const val borderSoft = 0xFF272C35L
        const val border = 0xFF272C35L
        const val borderStrong = 0xFF343A45L
        const val text = 0xFFE8EAEEL
        const val textDim = 0xFFB9C0CAL
        const val textMuted = 0xFFAAB1BDL
        const val accentInk = 0xFF0D0E1AL
        const val statusOnFill = 0xFF06150EL
        const val fieldSecretBackground = 0xFF0E1013L
        const val scrim = 0x80000000L
        const val shadowColor = 0xFF000000L
        const val shadowOpacityCard = 0.45f
        const val shadowOpacityOverlay = 0.55f

        const val success = 0xFF4CC38AL
        const val warning = 0xFFE5B04AL
        const val error = 0xFFFF858AL
        const val info = 0xFF5AB0F0L
        const val successTint = 0x214CC38AL
        const val warningTint = 0x21E5B04AL
        const val errorTint = 0x21FF858AL
        const val infoTint = 0x215AB0F0L
    }

    /** Day surfaces from Theme.qml. */
    object Light {
        const val background = 0xFFF3F4F7L
        const val surface = 0xFFFFFFFFL
        const val surfaceAlt = 0xFFF0F1F5L
        const val surfaceRaised = 0xFFE5E7EEL
        const val inset = 0xFFE9EBF1L
        const val headerBackground = 0xFFFFFFFFL
        const val borderSoft = 0xFFE3E6ECL
        const val border = 0xFFE1E4EAL
        const val borderStrong = 0xFFC9CED8L
        const val text = 0xFF1A1D24L
        const val textDim = 0xFF4C5261L
        const val textMuted = 0xFF565D6DL
        const val accentInk = 0xFFFFFFFFL
        const val statusOnFill = 0xFFFFFFFFL
        const val fieldSecretBackground = 0xFFE9EBF1L
        const val scrim = 0x80000000L
        const val shadowColor = 0xFF0F172AL
        const val shadowOpacityCard = 0.10f
        const val shadowOpacityOverlay = 0.18f

        const val success = 0xFF12683FL
        const val warning = 0xFF7B5400L
        const val error = 0xFFA33232L
        const val info = 0xFF165F97L
        const val successTint = 0x1C12683FL
        const val warningTint = 0x1C7B5400L
        const val errorTint = 0x1AA33232L
        const val infoTint = 0x1A165F97L
    }

    /**
     * The complete accent set for one theme. `accentOnTint` is the ONLY legal
     * accent-coloured text on `accentSoft`; `accentInk` is the label painted on
     * a solid `accent` fill and flips to near-black in dark theme.
     */
    data class AccentTokens(
        val accent: Long,
        val accentHover: Long,
        val accentInk: Long,
        val accentSoft: Long,
        val accentLine: Long,
        val accentOnTint: Long,
    )

    object Accents {
        val dark: Map<AccentName, AccentTokens> =
            mapOf(
                AccentName.COBALT to
                    AccentTokens(
                        accent = 0xFF5A95F5L, accentHover = 0xFF7AACF7L, accentInk = Dark.accentInk,
                        accentSoft = 0x245A95F5L, accentLine = 0x8C5A95F5L, accentOnTint = 0xFF7AC9FFL,
                    ),
                AccentName.IRIS to
                    AccentTokens(
                        accent = 0xFF8B8FFFL, accentHover = 0xFFA4A7FFL, accentInk = Dark.accentInk,
                        accentSoft = 0x248B8FFFL, accentLine = 0x8C8B8FFFL, accentOnTint = 0xFFBCC1FFL,
                    ),
                AccentName.AZURE to
                    AccentTokens(
                        accent = 0xFF5AB0F0L, accentHover = 0xFF7DC3F4L, accentInk = Dark.accentInk,
                        accentSoft = 0x245AB0F0L, accentLine = 0x8C5AB0F0L, accentOnTint = 0xFF7AEEFFL,
                    ),
                AccentName.MINT to
                    AccentTokens(
                        accent = 0xFF4CC38AL, accentHover = 0xFF71CEA2L, accentInk = Dark.accentInk,
                        accentSoft = 0x244CC38AL, accentLine = 0x8C4CC38AL, accentOnTint = 0xFF67FFBAL,
                    ),
                AccentName.AMBER to
                    AccentTokens(
                        accent = 0xFFE5B04AL, accentHover = 0xFFEAC06FL, accentInk = Dark.accentInk,
                        accentSoft = 0x24E5B04AL, accentLine = 0x8CE5B04AL, accentOnTint = 0xFFFFEE64L,
                    ),
                AccentName.ROSE to
                    AccentTokens(
                        accent = 0xFFF28AA8L, accentHover = 0xFFF4A5BCL, accentInk = Dark.accentInk,
                        accentSoft = 0x24F28AA8L, accentLine = 0x8CF28AA8L, accentOnTint = 0xFFFFBAE3L,
                    ),
            )

        val light: Map<AccentName, AccentTokens> =
            mapOf(
                AccentName.COBALT to
                    AccentTokens(
                        accent = 0xFF2F6FEBL, accentHover = 0xFF5187EEL, accentInk = Light.accentInk,
                        accentSoft = 0x1A2F6FEBL, accentLine = 0x992F6FEBL, accentOnTint = 0xFF1E4898L,
                    ),
                AccentName.IRIS to
                    AccentTokens(
                        accent = 0xFF4A4FD8L, accentHover = 0xFF6065DEL, accentInk = Light.accentInk,
                        accentSoft = 0x1A4A4FD8L, accentLine = 0x994A4FD8L, accentOnTint = 0xFF30338BL,
                    ),
                AccentName.AZURE to
                    AccentTokens(
                        accent = 0xFF1A6FB0L, accentHover = 0xFF3F86C2L, accentInk = Light.accentInk,
                        accentSoft = 0x1A1A6FB0L, accentLine = 0x991A6FB0L, accentOnTint = 0xFF114872L,
                    ),
                AccentName.MINT to
                    AccentTokens(
                        accent = 0xFF17824FL, accentHover = 0xFF3D9468L, accentInk = Light.accentInk,
                        accentSoft = 0x1A17824FL, accentLine = 0x9917824FL, accentOnTint = 0xFF0F5433L,
                    ),
                AccentName.AMBER to
                    AccentTokens(
                        accent = 0xFF946500L, accentHover = 0xFFA87826L, accentInk = Light.accentInk,
                        accentSoft = 0x1A946500L, accentLine = 0x99946500L, accentOnTint = 0xFF604100L,
                    ),
                AccentName.ROSE to
                    AccentTokens(
                        accent = 0xFFC23B6AL, accentHover = 0xFFCC5D85L, accentInk = Light.accentInk,
                        accentSoft = 0x1AC23B6AL, accentLine = 0x99C23B6AL, accentOnTint = 0xFF7D2644L,
                    ),
            )

        /** Brand aliases for the cobalt picker entry (Theme.qml's logo hue). */
        val brandDark: AccentTokens get() = dark.getValue(AccentName.COBALT)
        val brandLight: AccentTokens get() = light.getValue(AccentName.COBALT)

        fun resolve(
            name: AccentName,
            isDark: Boolean,
        ): AccentTokens = if (isDark) dark.getValue(name) else light.getValue(name)
    }

    enum class SemanticTone(val wireValue: String) {
        OK("ok"),
        WARN("warn"),
        ERR("err"),
        INFO("info"),
        ACC("acc"),
        MUTED("muted"),
    }

    /** Colour + tint + border for one semantic tone. `acc` resolves via [Accents]. */
    data class ToneTokens(val color: Long, val tint: Long, val border: Long)

    object TonesDark {
        val ok = ToneTokens(Dark.success, Dark.successTint, 0x4D4CC38AL)
        val warn = ToneTokens(Dark.warning, Dark.warningTint, 0x4DE5B04AL)
        val err = ToneTokens(Dark.error, Dark.errorTint, 0x4DFF858AL)
        val info = ToneTokens(Dark.info, Dark.infoTint, 0x4D5AB0F0L)
        val muted = ToneTokens(Dark.textMuted, Dark.surfaceRaised, Dark.border)
    }

    object TonesLight {
        val ok = ToneTokens(Light.success, Light.successTint, 0x4D12683FL)
        val warn = ToneTokens(Light.warning, Light.warningTint, 0x4D7B5400L)
        val err = ToneTokens(Light.error, Light.errorTint, 0x4DA33232L)
        val info = ToneTokens(Light.info, Light.infoTint, 0x4D165F97L)
        val muted = ToneTokens(Light.textMuted, Light.surfaceRaised, Light.border)
    }

    /**
     * The one status vocabulary: shape + word + colour, never colour alone.
     * `na` is a closed muted ring with a dash; `unchecked` is an OPEN ring —
     * they are different facts and must not collapse into one grey mark.
     */
    enum class StatusMarkState(
        val word: String,
        val glyph: String,
        val tone: SemanticTone,
        val showRing: Boolean,
        val closedRing: Boolean,
    ) {
        OK("OK", "✓", SemanticTone.OK, false, false),
        TODO("Needs attention", "▲", SemanticTone.WARN, false, false),
        ERROR("Error", "✕", SemanticTone.ERR, false, false),
        NA("Not applicable", "–", SemanticTone.MUTED, true, true),
        UNCHECKED("Not checked", "○", SemanticTone.MUTED, true, false),
    }
}
