package io.github.wuyhong715.tidetune.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale

enum class Source { COMMONS, OPENVERSE, DEVICE }
enum class Rights { PD, CC0, LOCAL }

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val ext: String,
    val source: Source,
    val rights: Rights,
    val page: String = "",
    val durationMs: Long = 0,
    val bytes: Long = 0,
    val art: Int = id.hashCode().and(7),
    val keywords: String = "",
) {
    val local get() = source == Source.DEVICE

    init {
        require(id.isNotBlank() && title.isNotBlank())
        require(durationMs >= 0 && bytes >= 0 && art in 0..7)
        require(ext.matches(Regex("[a-z0-9]{1,8}")))
        when (source) {
            Source.DEVICE -> require(uri.startsWith("content://") && rights == Rights.LOCAL)
            Source.COMMONS -> {
                require(rights == Rights.CC0 || rights == Rights.PD)
                require(uri.matchesHost("upload.wikimedia.org", "/wikipedia/commons/"))
                require(page.matchesHost("commons.wikimedia.org", "/"))
                require(ext in remoteExtensions)
            }
            Source.OPENVERSE -> {
                require(rights == Rights.CC0 && ext == "mp3")
                require(uri.matchesHost("cdn.freesound.org", "/previews/"))
                require(page.matchesHost("freesound.org", "/people/"))
            }
        }
    }

    fun encode(): String = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("uri", uri)
        put("ext", ext)
        put("source", source.name)
        put("rights", rights.name)
        put("page", page)
        put("duration", durationMs)
        put("size", bytes)
        put("art", art)
        put("keywords", keywords)
    }.toString()

    fun matches(query: String): Boolean {
        val text = "$title $artist $keywords $ext".lowercase(Locale.ROOT)
        return query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).all { it in text }
    }

    companion object {
        val remoteExtensions = setOf("mp3", "flac", "oga", "ogg", "opus", "wav", "m4a", "aac")

        fun decode(json: String): Track = with(JSONObject(json)) {
            Track(
                id = getString("id"),
                title = getString("title"),
                artist = getString("artist"),
                uri = getString("uri"),
                ext = getString("ext"),
                source = Source.valueOf(getString("source")),
                rights = Rights.valueOf(getString("rights")),
                page = optString("page"),
                durationMs = optLong("duration"),
                bytes = optLong("size"),
                art = getInt("art"),
                keywords = optString("keywords"),
            )
        }
    }
}

private fun String.matchesHost(domain: String, prefix: String): Boolean {
    val url = toHttpUrlOrNull() ?: return false
    return url.isHttps && url.host == domain && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.startsWith(prefix)
}
