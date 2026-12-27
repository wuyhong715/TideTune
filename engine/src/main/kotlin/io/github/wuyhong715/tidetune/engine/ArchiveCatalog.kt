package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.io.IOException
import kotlin.math.roundToLong

private const val ALBUMS = 4
private const val METADATA_LIMIT = 4L * 1024 * 1024
private const val CC0 = "creativecommons.org/publicdomain/zero/1.0/"
private val cc0Urls = setOf("https://$CC0", "http://$CC0")
private val restricted = listOf("access-restricted-item", "restricted", "private", "is_dark", "dark", "nodownload")

private interface ArchiveApi {
    @Streaming
    @GET("https://archive.org/advancedsearch.php?output=json&rows=4")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int,
        @Query("fl[]") fields: List<String>,
        @Query("sort[]") order: List<String>,
    ): ResponseBody

    @Streaming
    @GET("https://archive.org/metadata/{id}")
    suspend fun metadata(@Path("id") id: String): ResponseBody
}

private fun ResponseBody.json(): JSONObject = use {
    if (contentLength() > METADATA_LIMIT || source().request(METADATA_LIMIT + 1)) {
        throw CatalogException("档案元数据过大，请换个关键词")
    }
    JSONObject(string())
}

internal class ArchiveCatalog(retrofit: Retrofit) {
    private val api = retrofit.create(ArchiveApi::class.java)

    suspend fun search(term: String, page: Int): SearchPage {
        val words = term.replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex(" +"), " ").trim()
        if (words.isEmpty()) throw CatalogException("请输入曲名、作者或关键词")
        val query = """mediatype:audio AND NOT collection:librivoxaudio AND """ +
            """(licenseurl:"http://$CC0" OR licenseurl:"https://$CC0") AND """ +
            """(title:"$words" OR creator:"$words" OR subject:"$words")"""
        val response = api.search(
            query, page, listOf("identifier", "licenseurl"), listOf("downloads desc", "identifier asc"),
        ).json().optJSONObject("response") ?: throw CatalogException("互联网档案馆暂时无法提供结果")
        val docs = response.optJSONArray("docs") ?: throw CatalogException("档案列表不可用")
        val ids = docs.objects()
            .filter { it.text("licenseurl") in cc0Urls }
            .map { it.text("identifier") }.filter(archiveIdentifier::matches)
            .distinct().take(ALBUMS).toList()
        // A failed or oversized album must not hide the rest of the page.
        val albums = ids.chunked(2).flatMap { pair ->
            coroutineScope {
                pair.map { id ->
                    async {
                        try {
                            archiveTracks(id, api.metadata(id).json())
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: IOException) {
                            null
                        } catch (_: retrofit2.HttpException) {
                            null
                        } catch (_: org.json.JSONException) {
                            null
                        }
                    }
                }.awaitAll()
            }
        }
        if (albums.isNotEmpty() && albums.all { it == null }) {
            throw CatalogException("暂时无法读取专辑，请稍后重试")
        }
        val tracks = albums.filterNotNull().flatten().distinctBy { it.id }
            .sortedBy { it.durationMs < 30_000 }
        val next = page.takeIf { page.toLong() * ALBUMS < response.optLong("numFound") }
        return SearchPage(tracks, next)
    }
}

private fun JSONObject.isRestricted() = restricted.any { key ->
    has(key) && text(key).lowercase() !in setOf("false", "0", "no", "")
}

private fun JSONObject.displayText(key: String): String {
    val text = when (val value = opt(key)) {
        is JSONArray -> (0 until minOf(4, value.length())).mapNotNull { value.opt(it) as? String }.joinToString(", ")
        is String -> value
        else -> ""
    }.take(500)
    return if ('<' in text || '&' in text) Jsoup.parseBodyFragment(text).text() else text.trim()
}

private fun durationMs(value: String): Long {
    val parts = value.split(':')
    if (parts.size !in 1..3) return 0
    var seconds = 0.0
    for (part in parts) {
        val n = part.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return 0
        seconds = seconds * 60 + n
    }
    return if (seconds in 0.0..604_800.0) (seconds * 1000).roundToLong() else 0
}

internal fun archiveTracks(id: String, data: JSONObject): List<Track> {
    val metadata = data.optJSONObject("metadata") ?: return emptyList()
    if (!archiveIdentifier.matches(id) || metadata.text("identifier") != id ||
        metadata.text("mediatype") != "audio" || metadata.text("licenseurl") !in cc0Urls ||
        data.isRestricted() || metadata.isRestricted()
    ) return emptyList()
    val artist = metadata.displayText("creator")
    val album = metadata.displayText("title")
    val base = "https://archive.org/download/$id/".toHttpUrl()
    return data.optJSONArray("files").objects().mapNotNull { file ->
        if (file.text("source") != "original" || file.isRestricted()) return@mapNotNull null
        if (file.has("licenseurl") && file.text("licenseurl") !in cc0Urls) return@mapNotNull null
        val name = file.text("name")
        val ext = name.substringAfterLast('.', "").lowercase()
        val bytes = file.optLong("size")
        if (ext !in Track.remoteExtensions || bytes !in 1..MAX_INPUT_BYTES ||
            name.length > 640 || '\\' in name || name.any(Char::isISOControl)
        ) return@mapNotNull null
        val parts = name.split('/')
        if (parts.any { it.isBlank() || it == "." || it == ".." }) return@mapNotNull null
        val url = base.newBuilder()
        parts.forEach { url.addPathSegment(it) }
        val title = file.displayText("title").ifBlank { parts.last().substringBeforeLast('.') }.ifBlank { album }
        if (title.isBlank()) return@mapNotNull null
        Track(
            id = "archive:$id/$name",
            title = title.take(200),
            artist = file.displayText("artist").ifBlank { artist }.take(100),
            uri = url.build().toString(),
            ext = ext,
            source = Source.ARCHIVE,
            rights = Rights.CC0,
            page = "https://archive.org/details/$id",
            durationMs = durationMs(file.text("length")),
            bytes = bytes,
            keywords = album.take(150),
        )
    }.distinctBy { it.id }.take(150).toList()
}

/** Archive redirects downloads to numbered storage servers. The item and file must not change. */
internal object ArchiveRedirects : Interceptor {
    private val node = Regex("(?:ia|dn)[0-9]{5,8}\\.(?:us|ca)\\.archive\\.org")
    private val bucket = Regex("[0-9]{1,3}")

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val original = request.url
        var response = chain.proceed(request)
        if (!original.isHttps || original.host != "archive.org" || original.port != 443 ||
            !original.encodedPath.startsWith("/download/") || original.pathSegments.size < 3 ||
            request.method !in setOf("GET", "HEAD")
        ) return response
        repeat(3) {
            if (!response.isRedirect) return response
            val location = response.header("Location") ?: return response
            val next = response.request.url.resolve(location) ?: return response
            if (!allowed(next, original)) return response
            response.close()
            response = chain.proceed(request.newBuilder().url(next)
                .removeHeader("Authorization").removeHeader("Cookie").removeHeader("Host").build())
        }
        return response
    }

    private fun allowed(next: HttpUrl, original: HttpUrl): Boolean {
        if (!next.isHttps || next.port != 443 || next.username.isNotEmpty() || next.password.isNotEmpty() ||
            next.query != null || next.fragment != null || !node.matches(next.host)
        ) return false
        val path = next.pathSegments
        return path.size >= 4 && bucket.matches(path[0]) && path[1] == "items" &&
            path.drop(2) == original.pathSegments.drop(1)
    }
}
