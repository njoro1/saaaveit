package io.saaaveit.app.engine.compat

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset

/**
 * Java 10+ `java.net` charset overloads, backported for API 26–32.
 *
 * NewPipeExtractor calls `URLDecoder.decode(String, Charset)` and
 * `URLEncoder.encode(String, Charset)`, which Android only added in API 33.
 * Core library desugaring does not cover `java.net`, so the build rewrites
 * those calls to this object (see `buildSrc/.../JavaNetCompatClassVisitorFactory`).
 */
object JavaNetCompat {
    @JvmStatic
    fun decode(url: String, charset: Charset): String = URLDecoder.decode(url, charset.name())

    @JvmStatic
    fun encode(value: String, charset: Charset): String = URLEncoder.encode(value, charset.name())
}
