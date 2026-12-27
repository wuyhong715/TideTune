package io.github.wuyhong715.tidetune.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AudioExportTest {
    @Test fun everySampleRateIsPassedInHertzAsAnOutputOption() {
        assertEquals("自动", sampleRateLabel(0))
        assertEquals("22.05", sampleRateLabel(22_050))
        assertEquals("44.1", sampleRateLabel(44_100))
        assertEquals("192", sampleRateLabel(192_000))
        val track = fixtureTrack()
        for (format in AudioFormat.entries.filter { it != AudioFormat.ORIGINAL }) {
            for (hz in format.sampleRatesHz) {
                val export = Export(format, sampleRateHz = hz)
                val args = export.arguments(track, File("input"), File("output")).toList()
                if (hz == 0) {
                    assertFalse("-ar" in args)
                } else {
                    assertEquals(1, args.count { it == "-ar" })
                    assertTrue(args.indexOf("-ar") > args.indexOf("-i"))
                    assertEquals(hz.toString(), args[args.indexOf("-ar") + 1])
                    assertTrue(export.description.endsWith("${sampleRateLabel(hz)} kHz"))
                }
            }
        }
    }

    @Test fun incompatibleRatesAreRejectedAndDistinctExportsDoNotCollide() {
        for ((format, hz) in listOf(
            AudioFormat.ORIGINAL to 48_000, AudioFormat.MP3 to 96_000, AudioFormat.M4A to 192_000,
            AudioFormat.FLAC to -1, AudioFormat.WAV to 48, AudioFormat.OPUS to 44_100,
        )) assertThrows(IllegalArgumentException::class.java) { Export(format, sampleRateHz = hz) }
        val track = fixtureTrack()
        val keys = AudioFormat.MP3.sampleRatesHz.map { Transfer(track, Export(AudioFormat.MP3, 192, it)).key }
        assertEquals("commons:4711|MP3|192", keys.first())
        assertEquals(4, keys.distinct().size)
        assertEquals("commons:4711|OPUS|128", Transfer(track, Export(AudioFormat.OPUS)).key)
        assertEquals("MP3 · 192 kbps · 44.1 kHz", Export(AudioFormat.MP3, 192, 44_100).description)
        val local = track.copy(sampleRateHz = 44_100)
        assertEquals(local, Track.decode(local.encode()))
    }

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
