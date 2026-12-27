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
