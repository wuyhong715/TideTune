package io.github.wuyhong715.tidetune.engine

import java.io.File

enum class AudioFormat(
    val label: String,
    val extension: String,
    val bitrates: List<Int> = emptyList(),
) {
    ORIGINAL("原格式", ""),
    MP3("MP3", "mp3", listOf(128, 192, 256, 320)),
    M4A("M4A", "m4a", listOf(96, 128, 192, 256)),
    FLAC("FLAC", "flac"),
    WAV("WAV", "wav"),
    OPUS("Opus", "opus", listOf(64, 96, 128, 160)),
    ;

    val defaultRate: Int get() = when (this) {
        MP3, M4A -> 192
        OPUS -> 128
        else -> 0
    }
}

data class Export(val format: AudioFormat, val kbps: Int = format.defaultRate) {
    init {
        require(if (format.bitrates.isEmpty()) kbps == 0 else kbps in format.bitrates)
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

    val description: String get() = if (kbps > 0) "${format.label} · $kbps kbps" else format.label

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
            add(output.absolutePath)
        }.toTypedArray()
    }
}

data class Transfer(val track: Track, val export: Export) {
    init {
        require(!track.local || export.format != AudioFormat.ORIGINAL)
    }

    val key get() = "${track.id}|${export.format.name}|${export.kbps}"
}
