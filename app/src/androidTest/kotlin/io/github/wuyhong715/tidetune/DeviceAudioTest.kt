package io.github.wuyhong715.tidetune

import android.content.Context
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
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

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
    @Test fun everyOfferedSampleRateIsActuallyEncoded() {
        runBlocking(Dispatchers.IO) {
            val input = testTrack(1)
            val work = File(testApp.cacheDir, "sample-rates").apply { mkdirs() }
            try {
                val source = File(work, "stereo.wav").apply { writeBytes(silence(1)) }
                for (format in AudioFormat.entries.filterNot { it == AudioFormat.ORIGINAL }) {
                    for (hz in format.sampleRatesHz) {
                        val export = Export(format, sampleRateHz = hz)
                        val output = File(work, "converted.${format.extension}")
                        withTimeout(25_000) {
                            AudioEncoder.convert(Transfer(input, export), source, output) {}
                        }
                        val stream = FFprobeKit.getMediaInformation(output.absolutePath)
                            .mediaInformation?.streams?.singleOrNull()
                        val expected = if (hz == 0) 44_100 else hz
                        assertEquals(export.description, expected, stream?.sampleRate?.toIntOrNull())
                        output.delete()
                    }
                }
            } finally {
                work.deleteRecursively()
            }
        }
    }

    @Test fun readsExistingQueueRecordsWithoutSampleRates() {
        val id = UUID.randomUUID()
        val prefs = testApp.getSharedPreferences("transfer_requests", Context.MODE_PRIVATE)
        try {
            for (format in AudioFormat.entries) {
                val json = JSONObject().put("created", 1L).put("track", testTrack(1).encode())
                    .put("format", format.name).put("rate", format.defaultRate)
                prefs.edit().putString(id.toString(), json.toString()).apply()
                val restored = testApp.queue.read(id)!!.transfer.export
                assertEquals(Export(format), restored)
            }
        } finally {
            prefs.edit().remove(id.toString()).apply()
        }
    }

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
                // Simulate upgrading from 0.1, which did not record the original sample rate.
                val index = app.getSharedPreferences("audio_index", Context.MODE_PRIVATE)
                val old = JSONObject(requireNotNull(index.getString(original.toString(), null)))
                old.remove("sampleRateHz")
                index.edit().putString(original.toString(), old.toString()).apply()
                val local = app.library.list().first { it.uri == original.toString() }
                assertEquals(44_100, local.sampleRateHz)
                assertEquals(44_100, Track.decode(requireNotNull(index.getString(local.uri, null))).sampleRateHz)
                val task = Transfer(local, Export(AudioFormat.MP3, 128, 32_000))
                assertTrue(app.queue.enqueue(task))
                val items = withTimeout(90_000) {
                    app.queue.items.first { jobs -> jobs.any { it.transfer.key == task.key && it.stage.finished } }
                }
                val item = items.first { it.transfer.key == task.key }
                assertEquals(item.error.orEmpty(), Stage.DONE, item.stage)
                created.add(Uri.parse(requireNotNull(item.output)))
                val files = app.library.list()
                assertEquals(task, app.queue.read(item.id)?.transfer)
                assertTrue(files.any { it.uri == item.output && it.ext == "mp3" && it.bytes > 0 && it.sampleRateHz == 32_000 })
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
