package app.gamenative.theme

import app.gamenative.api.GameNativeApi
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

/** GameNative community themes API. Every call throws [CommunityException] on failure. */
class CommunityThemeClient(
    private val transport: Transport,
    private val baseUrl: () -> String,
) {

    class Request(
        val method: String,
        val url: String,
        val contentType: String? = null,
        val body: ByteArray? = null,
        val maxResponseBytes: Long = MAX_JSON_BYTES,
    )

    class Response(val code: Int, val body: ByteArray)

    interface Transport {
        suspend fun send(request: Request): Response
    }

    suspend fun list(query: String, page: Int, sort: CommunitySort): CommunityPage {
        val params = buildList {
            if (query.isNotBlank()) add("q" to query.trim())
            add("page" to page.coerceAtLeast(1).toString())
            add("per_page" to PAGE_SIZE.toString())
            add("sort" to if (sort == CommunitySort.NEW) "new" else "popular")
        }
        val qs = params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val r = call(Request("GET", "${baseUrl()}/api/themes?$qs"))
        return parsePage(r.body.toString(Charsets.UTF_8))
    }

    suspend fun download(id: String, dest: File) {
        val r = call(Request("GET", "${baseUrl()}/api/themes/${encodeId(id)}/download", maxResponseBytes = MAX_DOWNLOAD_BYTES))
        if (r.body.size < 4 || r.body[0] != 'P'.code.toByte() || r.body[1] != 'K'.code.toByte()) {
            throw CommunityException("server", "Download is not a theme file")
        }
        dest.writeBytes(r.body)
    }

    private suspend fun call(request: Request): Response {
        val r = try {
            transport.send(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CommunityException) {
            throw e
        } catch (e: Exception) {
            throw CommunityException("network", e.message)
        }
        if (r.code !in 200..299) {
            val e = errorOf(r.code, r.body.toString(Charsets.UTF_8))
            Timber.w("Community ${request.method} ${request.url.substringBefore('?')} -> ${r.code} ${e.code}: ${e.message}")
            throw e
        }
        return r
    }

    companion object {
        const val PAGE_SIZE = 20
        const val MAX_JSON_BYTES = 4L * 1024 * 1024
        const val MAX_DOWNLOAD_BYTES = 16L * 1024 * 1024
        private val CODES = setOf(
            "unauthorized", "not_found", "too_large", "invalid_theme", "text_rejected", "rate_limited",
            "terms_required", "terms_outdated", "forbidden",
        )

        val default: CommunityThemeClient by lazy { CommunityThemeClient(HttpTransport, baseUrl = { GameNativeApi.BASE_URL }) }

        /** [listed] as the offered update when it is newer than [installed]; an unknown installed version counts as older. */
        fun updateVersion(listed: Int, installed: Int?): String? =
            if (installed == null || listed > installed) listed.toString() else null

        fun encodeId(id: String): String = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "_" }

        fun errorOf(status: Int, body: String): CommunityException {
            val o = try {
                Json.parseToJsonElement(body) as? JsonObject
            } catch (e: Exception) {
                null
            }
            val code = o?.str("error")?.takeIf { it in CODES } ?: when (status) {
                401 -> "unauthorized"
                403 -> "forbidden"
                404 -> "not_found"
                413 -> "too_large"
                422 -> "invalid_theme"
                429 -> "rate_limited"
                else -> "server"
            }
            return CommunityException(code, o?.str("message")?.takeIf { it.isNotBlank() })
        }

        fun parsePage(body: String): CommunityPage {
            val o = parseObject(body)
            val list = o["themes"] as? JsonArray ?: throw CommunityException("server", "Response has no theme list")
            val themes = list.mapNotNull { (it as? JsonObject)?.let(::parseTheme) }
            return CommunityPage(themes, (o["has_more"] as? JsonPrimitive)?.booleanOrNull ?: false)
        }

        fun parseTheme(o: JsonObject): CommunityTheme? {
            val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
            val hidden = (o["hidden"] as? JsonPrimitive)?.booleanOrNull ?: false
            return CommunityTheme(
                id = id,
                name = o.str("name") ?: "",
                description = o.str("description")?.takeIf { it.isNotBlank() },
                authorName = o.str("author_name")?.takeIf { it.isNotBlank() },
                version = o.int("version") ?: 1,
                downloads = o.int("downloads") ?: 0,
                sizeBytes = (o["size_bytes"] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() } ?: 0L,
                preview = (o["preview"] as? JsonObject)?.let(::parsePreview),
                mine = (o["mine"] as? JsonPrimitive)?.booleanOrNull ?: false,
                updatedAt = o.str("updated_at"),
                hidden = hidden,
                hiddenReason = o.str("hidden_reason")?.takeIf { hidden && it.isNotBlank() },
            )
        }

        /** Flat preview object; see [ThemeSpecJson.encode]. */
        fun previewJson(s: ThemeSpec): JsonObject = ThemeSpecJson.encode(s)

        fun parsePreview(o: JsonObject): ThemeSpec? = ThemeSpecJson.decode(o)

        private fun parseObject(body: String): JsonObject = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: throw CommunityException("server", "Unreadable response")

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.longOrNull?.toInt() ?: it.doubleOrNull?.toInt() }
    }

    /** Plain OkHttp, no account. */
    object HttpTransport : Transport {
        override suspend fun send(request: Request): Response {
            val build: (okhttp3.Request.Builder) -> okhttp3.Request.Builder = { b ->
                val body = request.body?.toRequestBody(request.contentType?.toMediaTypeOrNull())
                b.url(request.url).method(request.method, body)
            }
            val read: (okhttp3.Response) -> Response = { resp ->
                Response(resp.code, readCapped(resp.body.byteStream(), request.maxResponseBytes))
            }
            return GameNativeApi.httpClient.newCall(build(okhttp3.Request.Builder()).build()).execute().use(read)
        }

        private fun readCapped(input: InputStream, max: Long): ByteArray {
            val out = ByteArrayOutputStream()
            input.use {
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > max) throw IOException("Response is larger than ${max / (1024 * 1024)} MB")
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        }
    }
}
