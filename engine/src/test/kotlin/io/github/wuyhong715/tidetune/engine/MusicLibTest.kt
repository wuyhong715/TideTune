package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicLibTest {
    private fun route(platform: MusicPlatform): JSONObject = JSONObject()
        .put("method", if (platform.postType == null) "GET" else "POST")
        .put("host", platform.host).put("path", platform.path)
        .put("query", "keyword=%E9%92%A2%E7%90%B4").put("body", if (platform.postType == null) "" else "test")

    @Test fun acceptsRequestCookieValuesWithoutExposingThemInDiagnostics() {
        val cookie = requireNotNull(PlatformCookie.parse("  Cookie: demo=abc==;lang=zh-CN; value=%20;  "))
        assertEquals("demo=abc==; lang=zh-CN; value=%20", cookie.header)
        assertEquals(cookie.header, cookie.bytes().decodeToString())
        assertEquals("[redacted]", cookie.toString())
        assertEquals("field=\"value\"", PlatformCookie.parse("field=\"value\"")?.header)
    }

    @Test fun rejectsInjectedHeadersInvalidNamesAndSetCookieAttributes() {
        for (invalid in listOf(
            "", "Cookie: ", "a", "a=1\r\nX-Test: yes", "a=b\n", "a=hello world", "Set-Cookie: a=1",
            "a=b; Path=/", "field=1;secure", "a=b; a=c", "a=1;;b=2", "a=你好", "a=b\u0000",
            "a=1;domain=other.invalid", "cookie=" + "x".repeat(8192), "a=b,b=c", "a=hello\\world",
        )) assertNull(PlatformCookie.parse(invalid))
    }

    @Test fun buildsOnlyFixedHttpsRoutesIgnoringUpstreamHeaders() {
        for (platform in MusicPlatform.entries) {
            val descriptor = route(platform).put("scheme", "http").put("headers", JSONObject().put("Cookie", "wrong=1"))
            val request = platform.searchRequest(descriptor) { selected ->
                assertEquals(platform, selected)
                PlatformCookie.parse("test=${selected.key}")
            }
            assertTrue(request.url.isHttps)
            assertEquals(platform.host, request.url.host)
            assertEquals(443, request.url.port)
            assertEquals(platform.path, request.url.encodedPath)
            assertEquals("钢琴", request.url.queryParameter("keyword"))
            assertEquals(listOf("test=${platform.key}"), request.headers.values("Cookie"))
            assertNull(request.header("X-Forwarded-For"))
            assertNull(request.header("Authorization"))
            assertFalse(request.url.toString().contains("test="))
            assertNull(platform.searchRequest(descriptor) { null }.header("Cookie"))
        }
    }

    @Test fun mismatchedDestinationNeverReadsTheCookie() {
        val platform = MusicPlatform.KUWO
        for ((key, value) in listOf(
            "host" to "www.kuwo.cn.example.org", "host" to MusicPlatform.QQ.host, "host" to "www.kuwo.cn:443",
            "path" to "/login", "path" to "/search/../search/searchMusicBykeyWord",
            "method" to "POST", "query" to "x=1\r\nCookie: test", "body" to "not a get",
        )) {
            assertThrows(CatalogException::class.java) {
                platform.searchRequest(route(platform).put(key, value)) { error("unexpected access") }
            }
        }
    }

    @Test fun rejectsRedirectsHugeMetadataAndAuthErrorsWithoutEchoingResponse() {
        val request = Request.Builder().url("https://www.kuwo.cn/search/searchMusicBykeyWord").build()
        for (status in listOf(200, 301, 307, 401, 403, 429, 503)) {
            val http = fixtureHttp { chain ->
                val payload = if (status == 200) "x".repeat(2 * 1024 * 1024 + 1) else "sensitive body"
                chain.reply(payload, status).newBuilder().header("Location", "https://other.invalid/").build()
            }
            val failure = assertThrows(CatalogException::class.java) { runBlocking { http.newCall(request).metadata() } }
            assertFalse(failure.message.orEmpty().contains("sensitive"))
        }
    }

    @Test fun buildsFirstPartySongLinksAndNeverTrustsApiLinks() {
        val ids = mapOf(
            MusicPlatform.NETEASE to ("345" to "music.163.com"), MusicPlatform.QQ to ("ABC76" to "y.qq.com"),
            MusicPlatform.KUGOU to ("b".repeat(32) to "www.kugou.com"), MusicPlatform.KUWO to ("456" to "www.kuwo.cn"),
            MusicPlatform.JOOX to ("X_Q+abc==" to "www.joox.com"),
        )
        for ((platform, values) in ids) {
            val (id, host) = values
            val row = JSONObject().put("id", id).put("name", " <em>静</em>音 ")
                .put("artist", "A &amp; B").put("duration", 62).put("url", "https://untrusted.invalid/test.mp3")
            val items = JSONArray().put(row).put(row).put(JSONObject().put("name", "bad").put("id", "../outside"))
            val song = parsePlatformSongs(platform, items).single()
            assertEquals("静音", song.title)
            assertEquals("A & B", song.artist)
            assertEquals(62000L, song.durationMs)
            assertEquals(host, song.page.toHttpUrl().host)
            val fallback = platform.searchPage("钢琴 & ?# /")
            assertEquals(host, fallback.toHttpUrl().host)
            assertTrue(fallback.startsWith("https://"))
            for (invalid in listOf("https://bad.invalid", "bad#id", "1?url=https://test", "%2f", "..", "")) {
                assertNull(platform.page(invalid))
            }
        }
    }
}
