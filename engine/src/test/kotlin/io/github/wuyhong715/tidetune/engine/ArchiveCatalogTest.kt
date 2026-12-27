package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ArchiveCatalogTest {
    private val cc0 = "https://creativecommons.org/publicdomain/zero/1.0/"
    private fun file(name: String = "Disc 1/曲目 #1.flac") = JSONObject()
        .put("source", "original").put("size", "162934").put("name", name)
        .put("length", "4:01.50").put("title", "Night &amp; Day")

    private fun album(vararg files: JSONObject) = JSONObject().put("files", JSONArray(files.toList()))
        .put("metadata", JSONObject().put("identifier", "album").put("mediatype", "audio")
            .put("licenseurl", cc0).put("creator", JSONArray(listOf("One", "Two"))))

    @Test fun catalogUsesCc0SearchAndValidatesMetadataBeforeListingFiles() = runBlocking {
        val catalog = Catalog(fixtureHttp { chain ->
            val url = chain.request().url
            assertEquals("archive.org", url.host)
            when (url.encodedPath) {
                "/advancedsearch.php" -> {
                    assertEquals("2", url.queryParameter("page"))
                    assertEquals("4", url.queryParameter("rows"))
                    assertEquals(listOf("identifier", "licenseurl"), url.queryParameterValues("fl[]"))
                    assertTrue(url.queryParameter("q")!!.contains("licenseurl:\"$cc0\""))
                    assertTrue(url.queryParameter("q")!!.contains("title:\"piano\""))
                    chain.reply("""{"response":{"numFound":12,"docs":[
                        {"identifier":"album","licenseurl":"$cc0"},
                        {"identifier":"unavailable","licenseurl":"$cc0"},
                        {"identifier":"invalid","licenseurl":"by"},
                        {"identifier":"../bad","licenseurl":"$cc0"}]}}""")
                }
                "/metadata/album" -> chain.reply(album(file()).toString())
                "/metadata/unavailable" -> chain.reply("", 503)
                else -> error(url.toString())
            }
        })
        val page = catalog.search(Source.ARCHIVE, "钢琴", 1)
        assertEquals(2, page.next)
        val track = page.tracks.single()
        assertEquals(Rights.CC0, track.rights)
        assertEquals("Night & Day", track.title)
        assertEquals("One, Two", track.artist)
        assertEquals("https://archive.org/details/album", track.page)
        assertTrue(track.uri.startsWith("https://archive.org/download/album/Disc%201/"))
        assertTrue(track.uri.endsWith("%20%231.flac"))
        assertEquals(241_500L, track.durationMs)
        assertEquals(track, Track.decode(track.encode()))
    }

    @Test fun ignoresPrivateOversizedAmbiguousAndDerivativeFiles() {
        val record = album(
            file().put("private", "true"), file("sample.ogg").put("source", "derivative"),
            file("clip.ogg").put("licenseurl", "https://creativecommons.org/licenses/by/4.0/"),
            file("too-large.wav").put("size", MAX_INPUT_BYTES + 1), file("unknown.ogg").put("size", 0),
            file("../test.mp3"), file("data.xml"), file("a//b.mp3"), file("1.mp3").put("length", "7.3"),
        )
        val accepted = archiveTracks("album", record).single()
        assertEquals(7300L, accepted.durationMs)
        assertEquals("mp3", accepted.ext)
        assertThrows(IllegalArgumentException::class.java) { accepted.copy(uri = "https://archive.org/download/else/a.mp3") }
        assertTrue(archiveTracks("different", record).isEmpty())
        assertTrue(archiveTracks("album", record.put("is_dark", true)).isEmpty())
        record.remove("is_dark")
        val meta = record.getJSONObject("metadata")
        meta.put("access-restricted-item", "true")
        assertTrue(archiveTracks("album", record).isEmpty())
        meta.put("access-restricted-item", "false").put("licenseurl", "https://example.org/$cc0")
        assertTrue(archiveTracks("album", record).isEmpty())
    }

    @Test fun redirectsOnlyToStorageNodesForTheOriginalFileAndRetainsRanges() {
        fun checkRedirect(location: String): Int {
            val http = fixtureHttp { chain ->
                if (chain.request().url.host == "archive.org") {
                    chain.reply("", 302).newBuilder().header("Location", location).build()
                } else {
                    assertEquals("bytes=1024-", chain.request().header("Range"))
                    assertNull(chain.request().header("Cookie"))
                    chain.reply("data", 206)
                }
            }
            val request = Request.Builder().url("https://archive.org/download/album/Track%201.mp3")
                .header("Range", "bytes=1024-").header("Cookie", "test=1").build()
            return http.newCall(request).execute().use { it.code }
        }
        val safe = "https://ia800500.us.archive.org/22/items/album/Track%201.mp3"
        assertEquals(206, checkRedirect(safe))
        assertEquals(206, checkRedirect(safe.replace("ia800500.us", "dn721200.ca")))
        for (location in listOf(
            safe.replace("https:", "http:"), safe.replace(".org", ".org.invalid"),
            safe.replace("album", "other"), safe.replace("Track", "Another"),
            safe.replace("ia800500", "untrusted"), safe.replace("ia800500", "name@ia800500"),
            safe.replace("org/", "org:8080/"), safe + "?target=other",
        )) assertEquals(302, checkRedirect(location))
    }
}
