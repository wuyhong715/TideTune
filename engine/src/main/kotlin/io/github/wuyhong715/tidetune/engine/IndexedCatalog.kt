package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.InputStream
import java.text.Normalizer

private const val PAGE_SIZE = 20
private val accents = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

private fun normalized(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace(accents, "").replace(separators, " ").trim()

/** Keep only searchable text and raw rows. Build URLs and Tracks for the requested page on demand. */
internal class IndexedCatalog(private val open: (String) -> InputStream) {
    private data class Row(val data: String, val terms: String)

    private val jukebox by lazy { read("jukebox.tsv", 2) }
    private val games by lazy { read("game.tsv", 3) }

    private fun read(file: String, firstField: Int): List<Row> = open(file).bufferedReader().useLines { lines ->
        lines.filter(String::isNotBlank).map { data ->
            var terms = data
            repeat(firstField) { terms = terms.substringAfter('\t') }
            Row(data, normalized(terms))
        }.toList()
    }

    suspend fun search(source: Source, term: String, cursor: Int): SearchPage {
        val terms = normalized(term).split(' ').filter(String::isNotEmpty)
        if (terms.isEmpty()) return SearchPage(emptyList(), null)
        val rows = when (source) {
            Source.JUKEBOX -> jukebox
            Source.GAME -> games
            else -> error("无此离线目录")
        }
        val result = mutableListOf<Track>()
        for (i in cursor until rows.size) {
            if (i % 128 == 0) currentCoroutineContext().ensureActive()
            val row = rows[i]
            if (!terms.all { it in row.terms }) continue
            val track = indexedTrack(source, row.data)
            if (result.size == PAGE_SIZE) return SearchPage(result, i)
            result += track
        }
        return SearchPage(result, null)
    }
}

internal fun indexedTrack(source: Source, data: String): Track {
    val fields = data.split('\t')
    return when (source) {
        Source.JUKEBOX -> {
            require(fields.size == 6 && fields[2].toInt() in 1900..1922)
            val id = fields[0]
            val stem = fields[1]
            Track(
                id = "jukebox:$id",
                title = fields[3] + " (" + fields[2] + ")",
                artist = fields[4],
                keywords = fields[5],
                uri = "https://tile.loc.gov/storage-services/service/mbrsrs/mbrsjukebox/$stem/$stem.mp3",
                ext = "mp3",
                page = "https://www.loc.gov/item/jukebox-$id/",
                source = source,
                rights = Rights.PD,
            )
        }
        Source.GAME -> {
            require(fields.size == 7 && fields[4].toLong() in 1..MAX_INPUT_BYTES)
            val path = fields[3].split('/')
            require(path.none { it.isBlank() || it == "." || it == ".." })
            val url = "https://raw.githubusercontent.com/zuujis-cc0/".toHttpUrl().newBuilder()
                .addPathSegment(fields[1]).addPathSegment(fields[2])
            path.forEach { url.addPathSegment(it) }
            Track(
                id = "game:" + fields[0],
                title = fields[5],
                artist = fields[6],
                uri = url.build().toString(),
                ext = path.last().substringAfterLast('.').lowercase(),
                page = "https://opengameart.org/content/" + path.first(),
                source = source,
                rights = Rights.CC0,
                bytes = fields[4].toLong(),
            )
        }
        else -> error("无此离线目录")
    }
}
