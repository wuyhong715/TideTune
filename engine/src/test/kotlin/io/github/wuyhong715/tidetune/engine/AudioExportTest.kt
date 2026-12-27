package io.github.wuyhong715.tidetune.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AudioExportTest {
    @Test fun filenamesStayInMusicDirectoryAndPreserveUnicode() {
        val track = fixtureTrack().copy(title = "../月光*|<>:曲 /" + "猫".repeat(150), artist = "")
        val name = Export(AudioFormat.MP3).fileName(track)
        assertTrue(name.contains("月光"))
        assertTrue(name.endsWith(".mp3"))
        assertFalse(name.contains("/"))
        assertFalse(name.startsWith("."))
        assertTrue(name.toByteArray().size < 240)
        assertEquals("ogg", Export(AudioFormat.ORIGINAL).extension(track.copy(ext = "oga")))
    }

    @Test fun validatesBitratesAndOriginalFormat() {
        assertThrows(IllegalArgumentException::class.java) { Export(AudioFormat.WAV, 128) }
        assertThrows(IllegalArgumentException::class.java) { Export(AudioFormat.MP3, 1) }
        assertThrows(IllegalArgumentException::class.java) {
            Export(AudioFormat.ORIGINAL).arguments(fixtureTrack(), File("in.wav"), File("out.mp3"))
        }
        assertEquals(0, Export(AudioFormat.FLAC).kbps)
        assertEquals("audio/mp4", Export(AudioFormat.M4A).mimeType(fixtureTrack()))
    }

    @Test fun argumentsPreserveSpacesAndDoNotForwardNetworkLocations() {
        val track = fixtureTrack().copy(title = "x -i https://invalid.invalid/one")
        for ((format, codec) in mapOf(
            AudioFormat.MP3 to "libmp3lame", AudioFormat.M4A to "aac", AudioFormat.FLAC to "flac",
            AudioFormat.WAV to "pcm_s16le", AudioFormat.OPUS to "libopus",
        )) {
            val input = File("in file.ogg")
            val output = File("out file." + format.extension)
            val args = Export(format).arguments(track, input, output).toList()
            assertEquals(codec, args[args.indexOf("-c:a") + 1])
            assertEquals("file", args[args.indexOf("-protocol_whitelist") + 1])
            assertEquals(input.absolutePath, args[args.indexOf("-i") + 1])
            assertEquals(1, args.count { it == "-i" })
            assertTrue("title=${track.title}" in args)
            assertEquals(output.absolutePath, args.last())
            assertEquals(format.bitrates.isNotEmpty(), "-b:a" in args)
        }
    }
}
