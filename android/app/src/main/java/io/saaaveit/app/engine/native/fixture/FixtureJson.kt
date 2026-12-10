package io.saaaveit.app.engine.native.fixture
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleTrack
import io.saaaveit.app.engine.native.FailureInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.Locale

/**
 * Reads the read-only `fixtures/` directory into frozen DTOs.
 *
 * The DTOs are intentionally annotation-free (frozen Wave-0 contract), so the
 * JSON is parsed with `Json.parseToJsonElement` and mapped explicitly. This
 * keeps every fixture discrepancy — `null`/`0` sentinels, a code-only default
 * track — visible at one boundary instead of silently changing the contract.
 */
object FixtureJson {
    private const val OVERRIDE_PROPERTY = "saaaveit.fixtures.root"

    fun root(): File {
        System.getProperty(OVERRIDE_PROPERTY)?.let { configured ->
            val dir = File(configured)
            if (File(dir, "inspection_standard.json").isFile) return dir
        }
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "fixtures")
            if (File(candidate, "inspection_standard.json").isFile) return candidate
            dir = dir.parentFile
        }
        throw IllegalStateException(
            "fixtures/ not found; set -D$OVERRIDE_PROPERTY to the repository fixtures directory",
        )
    }

    fun inspection(
        name: String,
        root: File = root(),
    ): InspectionResult {
        val obj = Json.parseToJsonElement(File(root, name).readText(Charsets.UTF_8)).jsonObject
        val language = obj.text("language")
        val formats = obj.array("formats").map { formatOf(it.jsonObject) }
        val tracks = obj.array("subtitleTracks").map { trackOf(it.jsonObject, language) }
        val defaultCode = obj.text("defaultSubtitleTrack")
        val defaultTrack =
            if (defaultCode.isEmpty()) {
                null
            } else {
                tracks.firstOrNull {
                    it.code.equals(defaultCode, true) && it.kind == SubtitleKind.MANUAL
                } ?: tracks.firstOrNull { it.code.equals(defaultCode, true) }
            }
        return InspectionResult(
            title = obj.text("title"),
            videoId = obj.text("videoId"),
            thumbnail = obj.text("thumbnail"),
            duration = obj.integer("duration"),
            uploader = obj.text("uploader"),
            language = language,
            codecs = obj.array("codecs").map { it.primitive?.content.orEmpty() },
            resolutions = obj.array("resolutions").mapNotNull { it.primitive?.intOrNull },
            formats = formats,
            subtitleTracks = tracks,
            defaultSubtitleTrack = defaultTrack,
        )
    }

    fun failures(root: File = root()): List<FailureInfo> {
        val dir = File(root, "failures")
        return (dir.listFiles { file -> file.name.endsWith(".json") } ?: emptyArray())
            .sortedBy { it.name }
            .map { file ->
                val obj = Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
                val code =
                    runCatching {
                        FailureCode.valueOf(obj.text("code"))
                    }.getOrDefault(FailureCode.other)
                FailureInfo(
                    code = code,
                    title = obj.text("title"),
                    detail = obj.text("detail"),
                    remediation = obj.text("remediation"),
                    sourceLine = obj.text("sourceLine"),
                )
            }
    }

    private fun formatOf(obj: JsonObject): FormatOption {
        val key = obj.text("key")
        val height = obj.primitive("height")?.intOrNull ?: 0
        val fps = obj.primitive("fps")?.intOrNull?.takeIf { it > 0 }
        val size = obj.primitive("sizeBytes")?.longOrNull?.takeIf { it > 0 }
        val codec = obj.text("codec").ifEmpty { if (key == "best") "best" else "" }
        return FormatOption(
            key = key,
            codec = codec,
            height = height,
            ext = obj.text("ext"),
            fps = fps,
            sizeBytes = size,
            mergeRequired = obj.primitive("mergeRequired")?.content?.toBoolean() ?: false,
            label = obj.text("label"),
        )
    }

    private fun trackOf(
        obj: JsonObject,
        videoLanguage: String,
    ): SubtitleTrack {
        val code = obj.text("code")
        val name = obj.text("name")
        val kind =
            if (obj.text("kind") == SubtitleKind.AUTO.wireValue) {
                SubtitleKind.AUTO
            } else {
                SubtitleKind.MANUAL
            }
        return SubtitleTrack(
            code = code,
            name = name,
            kind = kind,
            label = obj.text("label").ifEmpty { "$name · ${kind.wireValue}" },
            isOriginal = isOriginal(code, videoLanguage),
        )
    }

    private fun isOriginal(
        code: String,
        language: String,
    ): Boolean {
        val trackBase = code.substringBefore("-").lowercase(Locale.ROOT)
        val videoBase = language.substringBefore("-").lowercase(Locale.ROOT)
        return videoBase.isNotEmpty() && trackBase == videoBase
    }

    private val JsonElement.primitive: JsonPrimitive?
        get() = this as? JsonPrimitive

    private fun JsonObject.primitive(name: String): JsonPrimitive? = this[name] as? JsonPrimitive

    private fun JsonObject.text(name: String): String = primitive(name)?.content.orEmpty()

    private fun JsonObject.integer(name: String): Int = primitive(name)?.intOrNull ?: 0

    private fun JsonObject.array(name: String): List<JsonElement> = this[name] as? JsonArray ?: emptyList()
}
