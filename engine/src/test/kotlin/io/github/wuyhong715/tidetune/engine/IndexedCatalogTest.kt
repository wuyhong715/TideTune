package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class IndexedCatalogTest {
    @get:Rule val temp = TemporaryFolder()
    private val assets = File("../app/src/main/assets/catalogs")
    private val http = fixtureHttp { error("Index searches must work offline") }
    private val catalog = Catalog(http) { File(assets, it).inputStream() }

    @Test fun everyBundledRecordHasUniqueIdentityAndAValidSource() {
        val seen = mutableSetOf<String>()
        for ((source, name) in mapOf(Source.JUKEBOX to "jukebox.tsv", Source.GAME to "game.tsv")) {
            File(assets, name).forEachLine { row ->
                val track = indexedTrack(source, row)
                assertTrue(track.id, seen.add(track.id))
                assertEquals(source, track.source)
                assertEquals(if (source == Source.JUKEBOX) Rights.PD else Rights.CC0, track.rights)
                assertFalse(track.artist.isBlank())
                assertTrue(track.uri.startsWith("https://"))
                assertEquals(track, Track.decode(track.encode()))
            }
        }
        assertTrue(seen.size > 10_000)
    }

    @Test fun aliasesAndPaginationWorkWithoutNetworkCalls() = runBlocking {
        for ((source, query) in mapOf(Source.JUKEBOX to "爵士", Source.GAME to "战斗")) {
            val first = catalog.search(source, query)
            assertEquals(20, first.tracks.size)
            val second = catalog.search(source, query, requireNotNull(first.next))
            assertEquals(40, (first.tracks + second.tracks).distinctBy { it.id }.size)
            assertTrue(catalog.search(source, " ! ").tracks.isEmpty())
            assertTrue(catalog.search(source, "钢琴").tracks.isNotEmpty())
        }
        val historic = catalog.search(Source.JUKEBOX, "1812 overture").tracks.first()
        assertTrue(historic.title.contains("1909"))
        assertEquals("https://www.loc.gov/item/jukebox-422360/", historic.page)
        assertTrue(catalog.search(Source.GAME, "像素").tracks.isNotEmpty())
    }

    @Test fun ranksTitlesAboveCreditsAndDoesNotSearchByteCounts() = runBlocking {
        val labels = listOf("Other", "Quiet Piano", "Piano Solo", "Piano")
        val index = labels.mapIndexed { i, title ->
            val digest = i.toString().repeat(64)
            "$digest\topengameart-music\t${"a".repeat(40)}\tstage/run$i.ogg\t34917\t$title\tPiano"
        }.joinToString("\n")
        val source = Catalog(http) { index.byteInputStream() }
        assertEquals(labels.reversed(), source.search(Source.GAME, "钢琴").tracks.map { it.title })
        assertTrue(source.search(Source.GAME, "34917").tracks.isEmpty())
    }

    @Test fun refusesMislabelledSourcesAndWronglyPinnedPaths() = runBlocking {
        val game = catalog.search(Source.GAME, "钢琴").tracks.first()
        val historic = catalog.search(Source.JUKEBOX, "钢琴").tracks.first()
        for (track in listOf(game, historic)) {
            assertThrows(IllegalArgumentException::class.java) { track.copy(uri = track.uri.replace("https:", "http:")) }
            assertThrows(IllegalArgumentException::class.java) { track.copy(page = "https://example.org/") }
            assertThrows(IllegalArgumentException::class.java) { track.copy(rights = Rights.LOCAL) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            game.copy(uri = game.uri.replace(Regex("/[0-9a-f]{40}/"), "/main/"))
        }
        assertThrows(IllegalArgumentException::class.java) { game.copy(id = "game:bad") }
        assertThrows(IllegalArgumentException::class.java) { historic.copy(ext = "ogg") }
        Unit
    }

    @Test fun mirrorDownloadChecksTheManifestEvenWhenSizeIsUnchanged() {
        val content = "OggS" + "x".repeat(120)
        val hash = content.encodeUtf8().sha256().hex()
        val commit = "a".repeat(40)
        val record = "$hash\topengameart-music-3\t$commit\tgame01/Part 1/#音.ogg\t124\tMusic\tName"
        val track = indexedTrack(Source.GAME, record)
        assertTrue(track.uri.contains("Part%201/%23"))
        val target = File(temp.root, "saved.ogg")
        fun download(body: String) = runBlocking {
            Downloader(fixtureHttp { it.reply(body) }).fetch(track, target) { _, _ -> }
        }
        download(content)
        assertTrue(target.exists())
        assertThrows(InvalidAudio::class.java) { download(content.dropLast(1) + "z") }
        assertFalse(target.exists())
    }

    @Test fun githubFallbackFetchesTheIdenticalPinnedFileOnlyForTransientFailures() {
        val content = "OggS" + "x".repeat(120)
        val digest = content.encodeUtf8().sha256().hex()
        val ref = "b".repeat(40)
        val track = indexedTrack(
            Source.GAME, "$digest\topengameart-music\t$ref\tstage/Track 01.ogg\t124\tStage\tTest",
        )
        val http = fixtureHttp { chain ->
            val url = chain.request().url
            if (url.host == "raw.githubusercontent.com") chain.reply("Unavailable", 503) else {
                assertEquals("api.github.com", url.host)
                assertEquals("/repos/zuujis-cc0/opengameart-music/contents/stage/Track%2001.ogg", url.encodedPath)
                assertEquals(ref, url.queryParameter("ref"))
                assertNull(chain.request().header("Authorization"))
                assertEquals("application/vnd.github.raw+json", chain.request().header("Accept"))
                chain.reply("").newBuilder().body(content.toResponseBody("application/vnd.github.raw+json".toMediaType())).build()
            }
        }
        val file = File(temp.root, "fallback.ogg")
        runBlocking { Downloader(http).fetch(track, file) { _, _ -> } }
        assertEquals(content, file.readText())
        val denied = fixtureHttp {
            assertEquals("raw.githubusercontent.com", it.request().url.host)
            it.reply("", 403)
        }
        assertThrows(ServerFailure::class.java) { runBlocking { Downloader(denied).fetch(track, file) { _, _ -> } } }
    }

    @Test fun mediaTypeExceptionIsRestrictedToThePinnedGitHubMirror() {
        val raw = "application/vnd.github.raw+json; charset=utf-8".toMediaType()
        val client = fixtureHttp { chain ->
            chain.reply("").newBuilder().body("".toResponseBody(raw)).build()
        }
        for (host in listOf("api.github.com", "example.org")) {
            val request = okhttp3.Request.Builder().url("https://$host/").head().build()
            client.newCall(request).execute().use { response ->
                assertEquals(host == "api.github.com", response.hasAudioType(Source.GAME))
                assertFalse(response.hasAudioType(Source.ARCHIVE))
            }
        }
    }
}
