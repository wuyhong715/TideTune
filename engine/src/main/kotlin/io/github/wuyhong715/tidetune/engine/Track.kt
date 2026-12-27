package io.github.wuyhong715.tidetune.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale

sealed interface SearchSource

enum class Source : SearchSource { COMMONS, OPENVERSE, ARCHIVE, JUKEBOX, GAME, DEVICE }
enum class Rights { PD, CC0, LOCAL }

internal val archiveIdentifier = Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}")
private val jukeboxStem = Regex("dlc_victor_[a-z0-9_]+")
private val jukeboxId = Regex("jukebox:[0-9]+")
private val gameHash = Regex("game:[0-9a-f]{64}")
internal val gameRepository = Regex("opengameart-music(-[0-9]+)?")
internal val gameCommit = Regex("[a-f0-9]{40}")
private val gameSlug = Regex("[a-z0-9_-]+")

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
    val sampleRateHz: Int = 0,
) {
    val local get() = source == Source.DEVICE

    init {
        require(id.isNotBlank() && title.isNotBlank())
        require(durationMs >= 0 && bytes >= 0 && art in 0..7 && sampleRateHz >= 0)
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
            Source.ARCHIVE -> {
                require(rights == Rights.CC0 && ext in remoteExtensions)
                val parts = uri.audioPath("archive.org", "/download/", ext)
                require(parts.size >= 3 && archiveIdentifier.matches(parts[1]))
                require(page == "https://archive.org/details/${parts[1]}")
            }
            Source.JUKEBOX -> {
                require(rights == Rights.PD && ext == "mp3" && jukeboxId.matches(id))
                val stem = uri.substringAfterLast('/').removeSuffix(".mp3")
                require(jukeboxStem.matches(stem))
                require(uri == "https://tile.loc.gov/storage-services/service/mbrsrs/mbrsjukebox/$stem/$stem.mp3")
                require(page == "https://www.loc.gov/item/jukebox-${id.substringAfter(':')}/")
            }
            Source.GAME -> {
                require(rights == Rights.CC0 && ext in remoteExtensions && gameHash.matches(id))
                val parts = uri.audioPath("raw.githubusercontent.com", "/zuujis-cc0/", ext)
                require(parts.size >= 5 && gameRepository.matches(parts[1]) && gameCommit.matches(parts[2]))
                require(gameSlug.matches(parts[3]) && page == "https://opengameart.org/content/${parts[3]}")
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
        put("sampleRateHz", sampleRateHz)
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
                sampleRateHz = optInt("sampleRateHz", 0),
            )
        }
    }
}

private fun String.matchesHost(domain: String, prefix: String): Boolean {
    val url = toHttpUrlOrNull() ?: return false
    return url.isHttps && url.host == domain && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.startsWith(prefix)
}

private fun String.audioPath(domain: String, prefix: String, ext: String): List<String> {
    require(matchesHost(domain, prefix))
    val url = requireNotNull(toHttpUrlOrNull())
    require(url.query == null && url.fragment == null)
    require(url.pathSegments.all { it.isNotBlank() && '/' !in it && '\\' !in it && !it.any(Char::isISOControl) })
    require(url.pathSegments.last().endsWith(".$ext", ignoreCase = true))
    return url.pathSegments
}
