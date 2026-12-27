package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal fun fixtureHttp(block: (Interceptor.Chain) -> Response): OkHttpClient =
    musicHttpClient().newBuilder().addInterceptor { block(it) }.build()

internal fun Interceptor.Chain.reply(text: String, status: Int = 200): Response = Response.Builder()
    .request(request()).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
    .body(text.toResponseBody()).build()

internal fun fixtureTrack() = Track(
    "commons:4711", "Night Song", "Artist", "https://upload.wikimedia.org/wikipedia/commons/b/b1/Test.ogg",
    "ogg", Source.COMMONS, Rights.PD, "https://commons.wikimedia.org/?curid=4711", 65_000,
)

class CatalogTest {
    private fun media(id: Int, license: String = "pd", duration: Int = 75, file: String = "Test.ogg") =
        JSONObject(
            """{
            "pageid":$id, "index":$id, "title":"File:$file", "imageinfo":[{
            "size":1048576,"duration":$duration,"mediatype":"AUDIO","mime":"application/ogg",
            "url":"https://upload.wikimedia.org/wikipedia/commons/3/30/$file?utm_campaign=imageinfo",
            "extmetadata":{
             "LicenseShortName":{"value":"${if (license == "cc0") "CC0" else "Public domain"}"},
             "License":{"value":"$license"},"Copyrighted":{"value":"False"},
             "Artist":{"value":"<a>Artist &amp; Co</a>"}
            }}]}""",
        )

    private fun commons(vararg pages: JSONObject) = JSONObject()
        .put("query", JSONObject().put("pages", JSONArray(pages.toList())))
        .put("continue", JSONObject().put("gsroffset", 30))

    @Test fun acceptsOnlyVerifiedAudioAndPrioritizesWholeTracks() {
        val contradicted = media(6)
        contradicted.getJSONArray("imageinfo").getJSONObject(0).getJSONObject("extmetadata")
            .getJSONObject("Copyrighted").put("value", "True")
        val result = parseCommons(commons(
            media(4, "cc0"), media(1, duration = 7), media(2, "cc-by"), media(3, file = "bad.mid"),
            media(4), contradicted, JSONObject(),
        ))
        assertEquals(listOf("commons:4", "commons:1"), result.tracks.map { it.id })
        assertEquals(30, result.next)
        with(result.tracks.first()) {
            assertEquals(Rights.CC0, rights)
            assertEquals("Artist & Co", artist)
            assertEquals("Test", title)
            assertEquals(75_000L, durationMs)
            assertFalse(uri.contains("?"))
        }
    }

    @Test fun handlesSourceRestrictionsAndPageNumbering() {
        val sound = JSONObject("""{
            "id":"f-1","title":"Song","creator":"Name","license":"cc0","source":"freesound",
            "url":"https://cdn.freesound.org/previews/42/42_1-hq.mp3","filetype":"mp3",
            "duration":61800,"filesize":9999999,"foreign_landing_url":"https://freesound.org/people/Name/sounds/42"
        }""")
        val data = JSONObject().put("page_count", 2).put("results", JSONArray().apply {
            put(sound)
            put(JSONObject(sound.toString()).put("id", "f-2").put("license", "by"))
            put(JSONObject(sound.toString()).put("id", "f-3").put("url", "https://unknown.invalid/file.mp3"))
            put(JSONObject(sound.toString()).put("id", "f-4").put("mature", true))
        })
        val result = parseOpenverse(data, 1)
        assertEquals(1, result.next)
        assertEquals(61_800L, result.tracks.single().durationMs)
        assertEquals(0L, result.tracks.single().bytes)
        assertNull(parseOpenverse(data, 2).next)
    }

    @Test fun busyBackendFallsBackWithoutDroppingLicenseChecks() = runBlocking {
        val calls = mutableListOf<String>()
        val api = Catalog(fixtureHttp { chain ->
            val url = chain.request().url
            assertEquals("commons.wikimedia.org", url.host)
            calls += url.queryParameter("gsrsearch").orEmpty()
            if (calls.size == 1) chain.reply("""{"error":{"code":"cirrussearch-too-busy-error"}}""")
            else chain.reply(commons(media(1), media(2, "by")).toString())
        })
        val result = api.search(Source.COMMONS, "肖邦夜曲")
        assertEquals(1, result.tracks.size)
        assertEquals(2, calls.size)
        assertEquals("intitle:\"Chopin nocturne\" filetype:audio haswbstatement:P6216=Q19652", calls.last())
    }

    @Test fun openverseUsesCc0FilterAndReportsThrottling() {
        val api = Catalog(fixtureHttp { chain ->
            val url = chain.request().url
            assertEquals("api.openverse.org", url.host)
            assertEquals("cc0", url.queryParameter("license"))
            assertEquals("2", url.queryParameter("page"))
            chain.reply("", 429)
        })
        val error = assertThrows(CatalogException::class.java) {
            runBlocking { api.search(Source.OPENVERSE, "自然", 1) }
        }
        assertTrue(error.message!!.contains("频繁"))
    }

    @Test fun restrictsAudioHostsAndSchemes() {
        val track = fixtureTrack()
        for (bad in listOf(
            "http://upload.wikimedia.org/wikipedia/commons/a/ab/file.ogg",
            "https://upload.wikimedia.org.bad.example/wikipedia/commons/a/ab/file.ogg",
            "https://upload.wikimedia.org:8080/wikipedia/commons/a/ab/file.ogg",
            "https://upload.wikimedia.org/notcommons/file.ogg",
            "file:///folder/file.ogg",
        )) assertThrows(IllegalArgumentException::class.java) { track.copy(uri = bad) }
        assertThrows(IllegalArgumentException::class.java) { track.copy(rights = Rights.LOCAL) }
    }

    @Test fun persistsAllMetadataAndSearchesChineseAliases() {
        val input = fixtureTrack().copy(keywords = "肖邦 钢琴", artist = "名字", title = "Nocturne")
        assertEquals(input, Track.decode(input.encode()))
        assertTrue(input.matches("NOCTURNE 钢琴"))
        assertTrue(input.matches("名字 OGG"))
        assertEquals("Moonlight Sonata", searchTerm(" 月光奏鸣曲 "))
        assertEquals("Bach piano", searchTerm("巴赫  钢琴"))
    }
}
