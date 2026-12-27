package io.github.wuyhong715.tidetune.engine

import java.io.File

// Zero asks FFmpeg to keep the input rate when the encoder supports it.
private val musicRates = listOf(0, 32_000, 44_100, 48_000)
private val pcmRates = listOf(
    0, 16_000, 22_050, 24_000, 32_000, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000,
)

fun sampleRateLabel(hz: Int): String {
    require(hz >= 0)
    if (hz == 0) return "自动"
    val fraction = (hz % 1000).toString().padStart(3, '0').trimEnd('0')
    return (hz / 1000).toString() + if (fraction.isEmpty()) "" else ".$fraction"
}

enum class AudioFormat(
    val label: String,
    val extension: String,
    val bitrates: List<Int> = emptyList(),
    val sampleRatesHz: List<Int> = listOf(0),
) {
    ORIGINAL("原格式", ""),
    MP3("MP3", "mp3", listOf(128, 192, 256, 320), musicRates),
    M4A("M4A", "m4a", listOf(96, 128, 192, 256), musicRates + listOf(64_000, 88_200, 96_000)),
    FLAC("FLAC", "flac", sampleRatesHz = pcmRates),
    WAV("WAV", "wav", sampleRatesHz = pcmRates),
    OPUS("Opus", "opus", listOf(64, 96, 128, 160), listOf(48_000)),
    ;

    val defaultRate: Int get() = when (this) {
        MP3, M4A -> 192
        OPUS -> 128
        else -> 0
    }
}

data class Export(
    val format: AudioFormat,
    val kbps: Int = format.defaultRate,
    val sampleRateHz: Int = format.sampleRatesHz.first(),
) {
    init {
        require(if (format.bitrates.isEmpty()) kbps == 0 else kbps in format.bitrates)
        require(sampleRateHz in format.sampleRatesHz)
    }

    fun extension(track: Track): String = when {
        format != AudioFormat.ORIGINAL -> format.extension
        track.ext == "oga" -> "ogg"
        else -> track.ext
    }

    fun mimeType(track: Track): String = when (extension(track)) {
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        else -> error("不支持此文件类型")
    }

    fun fileName(track: Track): String {
        val raw = listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" - ")
        val clean = raw.replace(Regex("""[\p{Cntrl}<>:"/\\|?*]"""), "_")
            .replace(Regex("\\s+"), " ").trim(' ', '.').ifBlank { "TideTune" }
        // 72 UTF-16 units leave room for an extension and MediaStore's collision suffix.
        val safe = clean.take(72).dropLastWhile { it.isHighSurrogate() }.trimEnd(' ', '.')
        return "$safe.${extension(track)}"
    }

    val description: String get() = listOfNotNull(
        format.label,
        kbps.takeIf { it > 0 }?.let { "$it kbps" },
        sampleRateHz.takeIf { it > 0 }?.let { "${sampleRateLabel(it)} kHz" },
    ).joinToString(" · ")

    /** Arguments go straight to FFmpegKit. There is no shell or splitting on user input. */
    fun arguments(track: Track, input: File, output: File): Array<String> {
        require(format != AudioFormat.ORIGINAL)
        require(input != output)
        return buildList {
            addAll(listOf("-hide_banner", "-nostdin", "-loglevel", "error", "-y", "-xerror"))
            addAll(listOf("-protocol_whitelist", "file"))
            // Accept audio containers only. In particular, never interpret a playlist as a file list.
            addAll(listOf("-format_whitelist", "mp3,flac,ogg,wav,mov,mp4,m4a,3gp,3g2,mj2,aac,aiff,matroska,webm,asf,amr,ape,wv,caf,ac3"))
            addAll(listOf("-i", input.absolutePath, "-map", "0:a:0", "-vn", "-sn", "-dn"))
            addAll(listOf("-map_metadata", "0"))
            addAll(listOf("-metadata", "title=${track.title}"))
            if (track.artist.isNotBlank()) addAll(listOf("-metadata", "artist=${track.artist}"))
            when (format) {
                AudioFormat.MP3 -> addAll(listOf("-c:a", "libmp3lame", "-id3v2_version", "3"))
                AudioFormat.M4A -> addAll(listOf("-c:a", "aac", "-movflags", "+faststart"))
                AudioFormat.OPUS -> addAll(listOf("-c:a", "libopus", "-vbr", "on"))
                AudioFormat.FLAC -> addAll(listOf("-c:a", "flac", "-compression_level", "5"))
                AudioFormat.WAV -> addAll(listOf("-c:a", "pcm_s16le"))
                AudioFormat.ORIGINAL -> error("原格式无需转码")
            }
            if (kbps > 0) addAll(listOf("-b:a", "${kbps}k"))
            if (sampleRateHz > 0) addAll(listOf("-ar", sampleRateHz.toString()))
            add(output.absolutePath)
        }.toTypedArray()
    }
}

data class Transfer(val track: Track, val export: Export) {
    init {
        require(!track.local || export.format != AudioFormat.ORIGINAL)
    }

    // Preserve pre-0.2 WorkManager identities for default settings.
    val key get() = "${track.id}|${export.format.name}|${export.kbps}" +
        if (export.sampleRateHz == export.format.sampleRatesHz.first()) "" else "|${export.sampleRateHz}"
}
