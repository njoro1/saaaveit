package io.saaaveit.app.engine.native

import java.util.Locale

/** Best-effort display language name when the host serves only a code. */
object LanguageNames {
    fun display(code: String): String {
        if (code.isBlank()) return ""
        val parts = code.split("-", "_")
        val locale = if (parts.size > 1) Locale(parts[0], parts[1]) else Locale(parts[0])
        val base = locale.getDisplayLanguage(Locale.ENGLISH)
        if (parts.size > 1) {
            val region = Locale("", parts[1]).getDisplayCountry(Locale.ENGLISH)
            if (base.isNotEmpty() && region.isNotEmpty()) return "$base ($region)"
        }
        return base.ifEmpty { code }
    }
}
