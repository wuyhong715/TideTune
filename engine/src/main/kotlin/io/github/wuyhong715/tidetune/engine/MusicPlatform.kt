package io.github.wuyhong715.tidetune.engine

import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URLEncoder

/** Search-only catalogs never produce a Track, a media URI or a work request. */
enum class MusicPlatform(
    val key: String,
    val label: String,
    val host: String,
    internal val path: String,
    internal val postType: String? = null,
    internal val referrer: String? = null,
) : SearchSource {
    NETEASE(
        "netease", "网易云音乐", "interface3.music.163.com", "/eapi/cloudsearch/pc",
        "application/x-www-form-urlencoded", "https://music.163.com/",
    ),
    QQ("qq", "QQ 音乐", "u.y.qq.com", "/cgi-bin/musics.fcg", "application/json", "https://y.qq.com/"),
    KUGOU("kugou", "酷狗音乐", "songsearch.kugou.com", "/song_search_v2"),
    KUWO("kuwo", "酷我音乐", "www.kuwo.cn", "/search/searchMusicBykeyWord"),
    JOOX("joox", "JOOX", "cache.api.joox.com", "/openjoox/v3/search");

    /** Build canonical pages from validated IDs. Never open a URL supplied by a search result. */
    internal fun page(id: String): String? {
        val valid = when (this) {
            NETEASE, KUWO -> id.matches(Regex("[1-9][0-9]{0,19}"))
            QQ -> id.matches(Regex("[a-zA-Z0-9]{1,64}"))
            KUGOU -> id.matches(Regex("[0-9a-fA-F]{32}"))
            JOOX -> id.matches(Regex("[-a-zA-Z0-9_+]{1,100}={0,2}"))
        }
        if (!valid) return null
        return when (this) {
            NETEASE -> "https://music.163.com/song?id=$id"
            QQ -> "https://y.qq.com/n/ryqq/songDetail/$id"
            KUGOU -> "https://www.kugou.com/song/#hash=$id"
            KUWO -> "https://www.kuwo.cn/play_detail/$id"
            JOOX -> "https://www.joox.com/hk/single/$id"
        }
    }

    fun searchPage(keyword: String): String {
        val term = URLEncoder.encode(keyword.take(120), "UTF-8").replace("+", "%20")
        return when (this) {
            NETEASE -> "https://music.163.com/#/search/m/?s=$term&type=1"
            QQ -> "https://y.qq.com/n/ryqq/search?w=$term"
            KUGOU -> "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$term"
            KUWO -> "https://www.kuwo.cn/search/list?key=$term"
            JOOX -> "https://www.joox.com/hk/search/".toHttpUrl().newBuilder()
                .addPathSegment(keyword.take(120)).build().toString()
        }
    }
}

@ConsistentCopyVisibility
data class PlatformSong internal constructor(
    val platform: MusicPlatform,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
) {
    val page = requireNotNull(platform.page(id))
}

/** A user-entered request Cookie, never Set-Cookie directives or additional headers. */
class PlatformCookie private constructor(internal val header: String) {
    fun bytes() = header.toByteArray(Charsets.US_ASCII)
    override fun toString() = "[redacted]"

    companion object {
        const val MAX_LENGTH = 8192
        private val token = Regex("""[!#$%&'*+.^_`|~0-9a-zA-Z-]+""")
        private val attributes = setOf("path", "domain", "max-age", "expires", "secure", "httponly", "samesite", "partitioned")

        fun parse(input: String): PlatformCookie? {
            if (input.length !in 1..MAX_LENGTH || input.any { it !in ' '..'~' }) return null
            val line = input.trim().let { if (it.startsWith("Cookie:", true)) it.drop(7).trim() else it }
            val names = mutableSetOf<String>()
            val fields = line.removeSuffix(";").split(';').map { raw ->
                val field = raw.trim()
                val name = field.substringBefore('=')
                if ('=' !in field || !token.matches(name) || name.lowercase() in attributes || !names.add(name)) return null
                val value = field.substringAfter('=')
                val content = value.removeSurrounding("\"")
                if (content.any { it == ' ' || it == '"' || it == ',' || it == '\\' }) return null
                field
            }
            val result = fields.joinToString("; ")
            return if (result.length <= MAX_LENGTH) PlatformCookie(result) else null
        }
    }
}
