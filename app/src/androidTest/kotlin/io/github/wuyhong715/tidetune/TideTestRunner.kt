package io.github.wuyhong715.tidetune

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import io.github.wuyhong715.tidetune.engine.musicHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

internal val fixtureCommit = "b".repeat(40)
internal val fixtureMirror = "https://raw.githubusercontent.com/zuujis-cc0/opengameart-music/$fixtureCommit/fixture/test.wav"

class TideTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, name: String, context: Context): Application =
        super.newApplication(cl, FixtureApplication::class.java.name, context)
}

/** Only the HTTP boundary is replaced. Search, transfer, playback and storage use the real app. */
class FixtureApplication : TideApplication() {
    override val http by lazy {
        musicHttpClient().newBuilder().addInterceptor { chain ->
            val url = chain.request().url
            val body = when {
                url.toString() == fixtureMirror ->
                    return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(503).message("Unavailable").body("".toResponseBody()).build()
                url.host == "api.github.com" &&
                    url.encodedPath == "/repos/zuujis-cc0/opengameart-music/contents/fixture/test.wav" &&
                    url.queryParameter("ref") == fixtureCommit &&
                    chain.request().header("Accept") == "application/vnd.github.raw+json" ->
                    silence(6).toResponseBody("application/vnd.github.raw+json; charset=utf-8".toMediaType())
                url.host == "archive.org" && url.encodedPath == "/advancedsearch.php" &&
                    url.queryParameter("q")?.contains("title:\"piano\"") == true -> {
                    """{"response":{"numFound":1,"docs":[{"identifier":"fixture",
                        "licenseurl":"https://creativecommons.org/publicdomain/zero/1.0/"}]}}"""
                        .toResponseBody("application/json".toMediaType())
                }
                url.host == "archive.org" && url.encodedPath == "/metadata/fixture" -> {
                    """{"metadata":{"identifier":"fixture","mediatype":"audio","creator":"TideTune",
                        "licenseurl":"https://creativecommons.org/publicdomain/zero/1.0/"},
                        "files":[{"name":"silent test.wav","title":"档案静音","size":${testTrack(6).bytes},
                        "length":"00:06","source":"original"}]}"""
                        .toResponseBody("application/json".toMediaType())
                }
                url.toString() == "https://archive.org/download/fixture/silent%20test.wav" -> {
                    return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(302).message("Found").body("".toResponseBody())
                        .header("Location", "https://dn721200.ca.archive.org/0/items/fixture/silent%20test.wav").build()
                }
                url.toString() == "https://dn721200.ca.archive.org/0/items/fixture/silent%20test.wav" ->
                    silence(6).toResponseBody("audio/wav".toMediaType())
                url.host == "commons.wikimedia.org" && url.encodedPath == "/w/api.php" &&
                    url.queryParameter("gsrsearch")?.startsWith("静音样本 ") == true -> {
                    val wav = testTrack(6)
                    """
                    {"query":{"pages":[{
                      "pageid":999,"title":"File:静音样本.wav","index":1,
                      "imageinfo":[{
                        "url":"${wav.uri}","mediatype":"AUDIO","mime":"audio/wav",
                        "size":${wav.bytes},"duration":6,
                        "extmetadata":{
                          "LicenseShortName":{"value":"CC0"},"License":{"value":"cc0"},
                          "Artist":{"value":"TideTune"}
                        }
                      }]
                    }]}}
                    """.trimIndent().toResponseBody("application/json".toMediaType())
                }
                url.toString() == testTrack(6).uri -> silence(6).toResponseBody("audio/wav".toMediaType())
                else -> throw IOException("No network fixture for this request")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body).build()
        }.build()
    }
}
