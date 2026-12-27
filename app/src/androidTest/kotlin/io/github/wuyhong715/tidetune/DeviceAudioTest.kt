package io.github.wuyhong715.tidetune

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFprobeKit
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Downloader
import io.github.wuyhong715.tidetune.engine.Export
import io.github.wuyhong715.tidetune.engine.Rights
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.engine.musicHttpClient
import io.github.wuyhong715.tidetune.media.AudioEncoder
import io.github.wuyhong715.tidetune.work.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal val testApp get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TideApplication

internal fun silence(seconds: Int): ByteArray {
    val size = 44_100 * 4 * seconds
    return ByteBuffer.allocate(size + 44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(size + 36).put("WAVEfmt ".toByteArray())
        putInt(16).putShort(1).putShort(2).putInt(44_100).putInt(176_400)
        putShort(4).putShort(16).put("data".toByteArray()).putInt(size)
    }.array()
}

internal fun testTrack(seconds: Int) = Track(
    id = "test:silence", title = "静音测试", artist = "TideTune",
    uri = "https://upload.wikimedia.org/wikipedia/commons/a/aa/test-silence.wav",
    page = "https://commons.wikimedia.org/", ext = "wav",
    source = Source.COMMONS, rights = Rights.CC0, durationMs = seconds * 1000L,
    bytes = 44L + 176_400L * seconds,
)

@RunWith(AndroidJUnit4::class)
class DeviceAudioTest {
    @Test fun downloadedWavConvertsToEachOutputAndHasAudioSamples() {
        runBlocking(Dispatchers.IO) {
            val input = testTrack(2)
            val work = File(testApp.cacheDir, "test audio").apply { mkdirs() }
            try {
                // Keep the test fully deterministic. The real download path receives a fixture response.
                val body = silence(2)
                val http = musicHttpClient().newBuilder().addInterceptor { chain ->
                    check(chain.request().url.toString() == input.uri)
                    Response.Builder().request(chain.request()).message("OK").code(200).protocol(Protocol.HTTP_1_1)
                        .body(body.toResponseBody("audio/wav".toMediaType())).build()
                }.build()
                val source = File(work, "静音 input.wav")
                Downloader(http).fetch(input, source) { _, _ -> }
                assertArrayEquals(body, source.readBytes())
                for ((format, expectedMime) in mapOf(
                    AudioFormat.MP3 to "audio/mpeg", AudioFormat.M4A to "audio/mp4a-latm",
                    AudioFormat.FLAC to "audio/flac", AudioFormat.WAV to "audio/raw",
                    AudioFormat.OPUS to "audio/opus",
                )) {
                    val output = File(work, "output.${format.extension}")
                    withTimeout(25_000) {
                        AudioEncoder.convert(Transfer(input, Export(format)), source, output) {}
                    }
                    val probe = FFprobeKit.getMediaInformation(output.absolutePath)
                    val actualCodec = probe.mediaInformation?.streams?.singleOrNull()?.codec
                    val expectedCodec = when (format) {
                        AudioFormat.MP3 -> "mp3"
                        AudioFormat.M4A -> "aac"
                        AudioFormat.FLAC -> "flac"
                        AudioFormat.OPUS -> "opus"
                        AudioFormat.WAV -> "pcm_s16le"
                        AudioFormat.ORIGINAL -> error("No codec for pass-through")
                    }
                    assertEquals("Encoded file: $format", expectedCodec, actualCodec)
                    val extractor = MediaExtractor()
                    try {
                        extractor.setDataSource(output.absolutePath)
                        assertEquals(format.name, 1, extractor.trackCount)
                        val audio = extractor.getTrackFormat(0)
                        // Android's FLAC extractor can expose already-decoded PCM samples.
                        // The container's actual codec was verified independently with FFprobe.
                        val mime = audio.getString(MediaFormat.KEY_MIME)
                        assertTrue("$format: $mime", mime == expectedMime ||
                            (format == AudioFormat.FLAC && mime == "audio/raw"))

                        extractor.selectTrack(0)
                        assertTrue(format.name, extractor.readSampleData(ByteBuffer.allocate(1_048_576), 0) > 0)
                        if (audio.containsKey(MediaFormat.KEY_DURATION)) {
                            assertTrue("$format: $audio", audio.getLong(MediaFormat.KEY_DURATION) in 1_800_000..2_200_000)
                        }
                    } finally {
                        extractor.release()
                    }
                }
            } finally {
                work.deleteRecursively()
            }
        }
    }

    @Test fun queuedJobPublishesResultAndPreservesTheInput() {
        runBlocking(Dispatchers.IO) {
            val app = testApp
            val fixture = File(app.cacheDir, "queued.wav").apply { writeBytes(silence(3)) }
            val created = mutableListOf<Uri>()
            try {
                val original = app.library.publish(
                    Transfer(testTrack(3), Export(AudioFormat.ORIGINAL)), fixture,
                ) { _, _ -> }
                created.add(original)
                val local = app.library.list().first { it.uri == original.toString() }
                val task = Transfer(local, Export(AudioFormat.MP3, 128))
                assertTrue(app.queue.enqueue(task))
                val items = withTimeout(90_000) {
                    app.queue.items.first { jobs -> jobs.any { it.transfer.key == task.key && it.stage.finished } }
                }
                val item = items.first { it.transfer.key == task.key }
                assertEquals(item.error.orEmpty(), Stage.DONE, item.stage)
                created.add(Uri.parse(requireNotNull(item.output)))
                val files = app.library.list()
                assertTrue(files.any { it.uri == item.output && it.ext == "mp3" && it.bytes > 0 })
                val originalBytes = app.contentResolver.openInputStream(original)!!.use { it.readBytes() }
                assertArrayEquals(fixture.readBytes(), originalBytes)
                app.queue.clearFinished(listOf(item), null)
            } finally {
                fixture.delete()
                app.library.list().filter { Uri.parse(it.uri) in created }.forEach { app.library.delete(it) }
            }
        }
    }
}
