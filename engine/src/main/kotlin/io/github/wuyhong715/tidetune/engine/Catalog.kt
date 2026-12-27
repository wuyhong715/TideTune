package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.QueryMap
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

const val APPLICATION_AGENT = "TideTune/0.3 (https://github.com/wuyhong715/TideTune)"

fun musicHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", APPLICATION_AGENT).build())
    }
    .addInterceptor(ArchiveRedirects)
    .addInterceptor(GameMirrorFallback)
    .build()

private interface CatalogApi {
    @GET("https://commons.wikimedia.org/w/api.php")
    suspend fun commons(@QueryMap query: Map<String, String>): ResponseBody

    @GET("https://api.openverse.org/v1/audio/")
    suspend fun openverse(@QueryMap query: Map<String, String>): ResponseBody
}

data class SearchPage(val tracks: List<Track>, val next: Int?)

class CatalogException(message: String) : IOException(message)

class Catalog(
    http: OkHttpClient,
    openIndex: (String) -> InputStream = { throw CatalogException("未安装离线目录") },
) {
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://commons.wikimedia.org/")
        .client(http)
        .build()
    private val api = retrofit.create(CatalogApi::class.java)
    private val archive = ArchiveCatalog(retrofit)
    private val indexes = IndexedCatalog(openIndex)

    suspend fun search(source: Source, query: String, cursor: Int = 0): SearchPage = withContext(Dispatchers.IO) {
        val term = searchTerm(query)
        require(term.isNotBlank() && cursor >= 0)
        try {
            when (source) {
                Source.COMMONS -> commons(term, cursor)
                Source.OPENVERSE -> openverse(term, cursor + 1)
                Source.ARCHIVE -> archive.search(term, cursor + 1)
                Source.JUKEBOX, Source.GAME -> indexes.search(source, term, cursor)
                Source.DEVICE -> error("本地文件由系统媒体库查询")
            }
        } catch (error: HttpException) {
            when (error.code()) {
                429 -> throw CatalogException("请求较频繁，稍后再试")
                400 -> throw CatalogException("请尝试更短的曲名或关键词")
                else -> throw CatalogException("曲库暂时无法访问（${error.code()}）")
            }
        }
    }

    private suspend fun commons(term: String, offset: Int): SearchPage {
        val params = mapOf(
            "action" to "query",
            "generator" to "search",
            "gsrnamespace" to "6",
            "gsrlimit" to "20",
            "gsroffset" to offset.toString(),
            "gsrprop" to "",
            "prop" to "imageinfo",
            "iiprop" to "url|extmetadata|mime|size|mediatype",
            "iiextmetadatafilter" to "LicenseShortName|Artist|Copyrighted|ObjectName|License",
            "uselang" to "en",
            "format" to "json",
            "formatversion" to "2",
        )
        // CirrusSearch can shed expensive queries under load. Back off before each
        // simpler query, and enforce the exact same license checks on every response.
        val simple = "$term filetype:audio"
        val publicDomain = "$simple haswbstatement:P6216=Q19652"
        val titleTerm = term.replace('"', ' ').trim()
        val byTitle = "intitle:\"$titleTerm\" filetype:audio haswbstatement:P6216=Q19652"
        val queries = listOf("$publicDomain|P275=Q6938433", byTitle, simple)
        for ((i, search) in queries.withIndex()) {
            if (i > 0) delay(650L * i)
            val result = JSONObject(api.commons(params + ("gsrsearch" to search)).use { it.string() })
            val failure = result.optJSONObject("error")?.optString("code")
            if (i < queries.lastIndex && (failure == "cirrussearch-too-busy-error" || result.has("warnings"))) {
                continue
            }
            val page = parseCommons(result)
            if (i == 1 && page.tracks.isEmpty()) continue
            return page
        }
        throw CatalogException("维基共享资源繁忙，请稍后重试")
    }

    private suspend fun openverse(term: String, page: Int): SearchPage {
        val data = api.openverse(
            mapOf(
                "q" to term,
                "license" to "cc0",
                "source" to "freesound",
                "length" to "medium,long",
                "page_size" to "20",
                "page" to page.toString(),
            ),
        ).use { JSONObject(it.string()) }
        return parseOpenverse(data, page)
    }
}

internal fun parseCommons(data: JSONObject): SearchPage {
    if (data.has("error")) throw CatalogException("维基共享资源繁忙，请稍后重试或切换曲库")
    val tracks = data.optJSONObject("query")?.optJSONArray("pages").objects()
        .sortedBy { it.optInt("index") }
        .mapNotNull { page ->
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
            val meta = info.optJSONObject("extmetadata") ?: return@mapNotNull null
            fun field(key: String) = meta.optJSONObject(key)?.text("value").orEmpty()
            val rights = when {
                field("License") == "pd" && field("LicenseShortName") == "Public domain" &&
                    field("Copyrighted").equals("False", true) -> Rights.PD
                field("License") == "cc0" && field("LicenseShortName") == "CC0" -> Rights.CC0
                else -> return@mapNotNull null
            }
            if (info.text("mediatype") != "AUDIO") return@mapNotNull null
            val mime = info.text("mime")
            if (!mime.startsWith("audio/") && mime != "application/ogg") return@mapNotNull null
            val url = info.text("url").toHttpUrlOrNull() ?: return@mapNotNull null
            val ext = url.pathSegments.last().substringAfterLast('.').lowercase()
            if (ext !in Track.remoteExtensions) return@mapNotNull null
            val id = page.optLong("pageid").takeIf { it > 0 } ?: return@mapNotNull null
            val duration = info.optDouble("duration", 0.0)
            val artist = Jsoup.parseBodyFragment(field("Artist")).text().take(100)
            val title = Jsoup.parseBodyFragment(field("ObjectName")).text().ifBlank {
                page.text("title").removePrefix("File:").substringBeforeLast('.')
            }.take(200)
            runCatching {
                Track(
                    id = "commons:$id",
                    title = title,
                    artist = artist,
                    uri = url.newBuilder().query(null).fragment(null).build().toString(),
                    ext = ext,
                    page = "https://commons.wikimedia.org/?curid=$id",
                    source = Source.COMMONS,
                    rights = rights,
                    durationMs = (duration * 1000).roundToLong(),
                    bytes = info.optLong("size"),
                )
            }.getOrNull()
        }
        .distinctBy { it.id }
        .sortedBy { it.durationMs in 1..59_999 }
        .toList()
    return SearchPage(tracks, data.optJSONObject("continue")?.optInt("gsroffset")?.takeIf { it > 0 })
}

internal fun parseOpenverse(data: JSONObject, page: Int): SearchPage {
    if (data.optJSONArray("results") == null) throw CatalogException("Openverse 暂时无法提供结果")
    val tracks = data.optJSONArray("results").objects().mapNotNull { item ->
        if (item.text("license") != "cc0" || item.text("source") != "freesound" ||
            item.text("filetype") != "mp3" || item.optBoolean("mature") || item.text("id").isBlank()
        ) return@mapNotNull null
        runCatching {
            Track(
                id = "openverse:${item.text("id")}",
                title = item.text("title").take(200),
                artist = item.text("creator").take(100),
                uri = item.text("url"),
                page = item.text("foreign_landing_url"),
                ext = "mp3",
                source = Source.OPENVERSE,
                rights = Rights.CC0,
                durationMs = item.optLong("duration"),
                // Freesound's published size describes the original, not the MP3 preview.
            )
        }.getOrNull()
    }.distinctBy { it.id }.toList()
    return SearchPage(tracks, page.takeIf { it < data.optInt("page_count") })
}

internal fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name).trim()
internal fun JSONArray?.objects() = if (this == null) emptySequence() else
    (0 until length()).asSequence().mapNotNull { optJSONObject(it) }

private val aliases = mapOf(
    "月光奏鸣曲" to "Moonlight Sonata", "致爱丽丝" to "Für Elise", "四季" to "Four Seasons",
    "哥德堡变奏曲" to "Goldberg Variations", "卡农" to "Canon", "小夜曲" to "Serenade",
    "贝多芬" to "Beethoven", "莫扎特" to "Mozart", "巴赫" to "Bach", "肖邦" to "Chopin",
    "舒伯特" to "Schubert", "德彪西" to "Debussy", "维瓦尔第" to "Vivaldi", "李斯特" to "Liszt",
    "柴可夫斯基" to "Tchaikovsky", "拉赫玛尼诺夫" to "Rachmaninoff",
    "钢琴" to "piano", "小提琴" to "violin", "大提琴" to "cello", "吉他" to "guitar",
    "古琴" to "guqin", "古筝" to "guzheng", "二胡" to "erhu", "长笛" to "flute",
    "夜曲" to "nocturne", "爵士" to "jazz", "交响乐" to "symphony", "交响曲" to "symphony",
    "古典" to "classical", "管弦乐" to "orchestra", "协奏曲" to "concerto",
    "奏鸣曲" to "sonata", "自然" to "nature", "雨声" to "rain", "海浪" to "waves",
    "氛围" to "ambient", "电子" to "electronic", "民谣" to "folk", "摇滚" to "rock",
    "歌剧" to "opera", "进行曲" to "march", "圆舞曲" to "waltz", "舞曲" to "dance",
    "人声" to "vocal", "流行" to "popular", "乐队" to "band", "器乐" to "instrumental",
    "芯片音乐" to "chiptune", "像素" to "chiptune", "战斗" to "battle", "冒险" to "adventure",
    "太空" to "space", "森林" to "forest", "奇幻" to "fantasy", "复古" to "retro",
    "循环" to "loop", "游戏" to "game", "放松" to "relax", "冥想" to "meditation",
)

internal fun searchTerm(raw: String): String = aliases.entries.fold(raw.trim().take(120)) { text, (cn, en) ->
    text.replace(cn, " $en ")
}.replace(Regex("\\s+"), " ").trim().take(190)
