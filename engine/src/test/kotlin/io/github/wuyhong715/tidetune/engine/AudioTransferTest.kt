package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class AudioTransferTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun streamCopyHandlesUnknownSizeAndReportsBytes() {
        val source = ByteArray(160_005) { it.toByte() }
        val sink = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        val bytes = runBlocking {
            copyAudio(source.inputStream(), sink, -1) { n, _ -> progress.add(n) }
        }
        assertArrayEquals(source, sink.toByteArray())
        assertEquals(160_005L, bytes)
        assertEquals(bytes, progress.last())
        assertTrue(progress.size >= 3)
    }

    @Test fun rejectsEmptyOversizedOrTruncatedStreams() {
        fun copy(size: Int, expected: Long, limit: Long) = runBlocking {
            copyAudio(ByteArray(size).inputStream(), ByteArrayOutputStream(), expected, limit)
        }
        assertThrows(InvalidAudio::class.java) { copy(0, -1, 100) }
        assertThrows(InvalidAudio::class.java) { copy(101, -1, 100) }
        assertThrows(InvalidAudio::class.java) { copy(100, 101, 100) }
        assertThrows(IOException::class.java) { copy(99, 100, 100) }
    }

    @Test fun downloadsOnlyAudioAndCleansInvalidResults() {
        val output = File(temp.root, "output.ogg")
        val audio = "OggS" + "a".repeat(128)
        val downloader = Downloader(fixtureHttp { it.reply(audio) })
        runBlocking { downloader.fetch(fixtureTrack(), output) { _, _ -> } }
        assertEquals(audio, output.readText())
        assertThrows(InvalidAudio::class.java) {
            runBlocking {
                Downloader(fixtureHttp { it.reply("<html>unavailable</html>") }).fetch(fixtureTrack(), output) { _, _ -> }
            }
        }
        assertFalse(output.exists())
    }

    @Test fun cancellationCleansPrivatePartialFile() {
        val output = File(temp.root, "partial.ogg")
        val downloader = Downloader(fixtureHttp { it.reply("OggS" + "x".repeat(150_000)) })
        assertThrows(CancellationException::class.java) {
            runBlocking {
                downloader.fetch(fixtureTrack(), output) { _, _ -> throw CancellationException("stop") }
            }
        }
        assertFalse(output.exists())
    }

    @Test fun errorsDoNotInstallRedirectsOrHtmlAsMusic() {
        val output = File(temp.root, "error.ogg")
        val downloader = Downloader(fixtureHttp { it.reply("redirect", 302) })
        val error = assertThrows(ServerFailure::class.java) {
            runBlocking { downloader.fetch(fixtureTrack(), output) { _, _ -> } }
        }
        assertEquals(302, error.status)
        assertFalse(output.exists())
    }
}
