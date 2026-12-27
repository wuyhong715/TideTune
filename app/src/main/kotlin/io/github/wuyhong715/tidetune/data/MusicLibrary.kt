package io.github.wuyhong715.tidetune.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import android.provider.OpenableColumns
import io.github.wuyhong715.tidetune.engine.CopyProgress
import io.github.wuyhong715.tidetune.engine.InvalidAudio
import io.github.wuyhong715.tidetune.engine.MAX_INPUT_BYTES
import io.github.wuyhong715.tidetune.engine.Rights
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.engine.copyAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

class MusicLibrary(private val context: Context) {
    private val resolver get() = context.contentResolver
    private val metadata = context.getSharedPreferences("audio_index", Context.MODE_PRIVATE)
    private val collection = Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val folder = "${Environment.DIRECTORY_MUSIC}/TideTune/"

    suspend fun list(): List<Track> = withContext(Dispatchers.IO) {
        val columns = arrayOf(
            Media._ID, Media.DISPLAY_NAME, Media.TITLE, Media.ARTIST, Media.DURATION, Media.SIZE,
        )
        val result = mutableListOf<Track>()
        val upgrades = lazy { metadata.edit() }
        val selection = "${Media.RELATIVE_PATH}=? AND ${Media.IS_PENDING}=0 AND ${Media.OWNER_PACKAGE_NAME}=?"
        resolver.query(
            collection, columns, selection, arrayOf(folder, context.packageName),
            "${Media.DATE_ADDED} DESC, ${Media._ID} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0)).toString()
                val raw = metadata.getString(uri, null)
                val record = raw?.let { runCatching { Track.decode(it) }.getOrNull() }
                // Upgrade 0.1 records once, including a zero when Android cannot read the format.
                val hz = if (raw != null && record?.sampleRateHz == 0 && !JSONObject(raw).has("sampleRateHz")) {
                    readSampleRate { setDataSource(context, Uri.parse(uri), null) }.also { rate ->
                        upgrades.value.putString(uri, record.copy(sampleRateHz = rate).encode())
                    }
                } else record?.sampleRateHz ?: 0
                val name = cursor.getString(1).orEmpty()
                val storedArtist = cursor.getString(3).orEmpty().takeUnless { it == "<unknown>" }.orEmpty()
                result += Track(
                    id = uri,
                    title = record?.title ?: cursor.getString(2).orEmpty().ifBlank {
                        name.substringBeforeLast('.').ifBlank { "未命名录音" }
                    },
                    artist = record?.artist ?: storedArtist,
                    uri = uri,
                    ext = record?.ext ?: extensionOf(name),
                    source = Source.DEVICE,
                    rights = Rights.LOCAL,
                    durationMs = cursor.getLong(4).takeIf { it > 0 } ?: record?.durationMs ?: 0,
                    bytes = cursor.getLong(5).coerceAtLeast(0),
                    art = record?.art ?: uri.hashCode().and(7),
                    sampleRateHz = hz,
                )
            }
        }
        if (upgrades.isInitialized()) upgrades.value.apply()
        result
    }

    /** Keep a read-only grant for the selected document so deferred work survives process death. */
    suspend fun inspectDocument(uri: Uri): Track = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") throw InvalidAudio("请选择系统文件中的音频")
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        var name = "本地音频"
        var bytes = 0L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0).orEmpty().ifBlank { name }
                        bytes = cursor.getLong(1).coerceAtLeast(0)
                    }
                }
            if (bytes > MAX_INPUT_BYTES) throw InvalidAudio("输入文件超过 1 GB")
            val info = runCatching {
                MediaMetadataRetriever().use { reader ->
                    reader.setDataSource(context, uri)
                    reader.audioInfo()
                }
            }.getOrNull()
            Track(
                id = uri.toString(),
                title = info?.title.orEmpty().ifBlank { name.substringBeforeLast('.').ifBlank { name } }.take(180),
                artist = info?.artist.orEmpty().take(100),
                uri = uri.toString(),
                ext = extensionOf(name),
                source = Source.DEVICE,
                rights = Rights.LOCAL,
                durationMs = info?.duration ?: 0,
                bytes = bytes,
                sampleRateHz = readSampleRate { setDataSource(context, uri, null) },
            )
        } catch (e: Exception) {
            releaseDocument(uri)
            throw e
        }
    }

    fun releaseDocument(uri: Uri) {
        if (uri.authority != MediaStore.AUTHORITY) {
            runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    suspend fun copyInput(track: Track, target: File, report: CopyProgress) {
        require(track.local)
        val input = resolver.openInputStream(Uri.parse(track.uri)) ?: throw IOException("无法打开输入文件")
        input.use {
            target.outputStream().use { output ->
                copyAudio(input, output, track.bytes, onProgress = report)
            }
        }
    }

    /** A row stays hidden until the entire copy is closed and ready for other players. */
    suspend fun publish(task: Transfer, output: File, report: CopyProgress): Uri {
        val track = task.track
        val values = ContentValues().apply {
            put(Media.DISPLAY_NAME, task.export.fileName(track))
            put(Media.MIME_TYPE, task.export.mimeType(track))
            put(Media.RELATIVE_PATH, folder)
            put(Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建音乐文件")
        try {
            val sink = resolver.openOutputStream(uri, "w") ?: throw IOException("无法写入音乐文件")
            sink.use {
                output.inputStream().use { input ->
                    copyAudio(input, sink, output.length(), Long.MAX_VALUE, report)
                }
            }
            currentCoroutineContext().ensureActive()
            val record = track.copy(
                id = uri.toString(), uri = uri.toString(), source = Source.DEVICE, rights = Rights.LOCAL,
                ext = task.export.extension(track), bytes = output.length(), page = "", keywords = "",
                sampleRateHz = readSampleRate { setDataSource(output.absolutePath) },
            )
            metadata.edit().putString(uri.toString(), record.encode()).apply()
            val complete = ContentValues().apply { put(Media.IS_PENDING, 0) }
            if (resolver.update(uri, complete, null, null) != 1) throw IOException("文件保存未完成")
            return uri
        } catch (error: Exception) {
            metadata.edit().remove(uri.toString()).apply()
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    suspend fun delete(track: Track) = withContext(Dispatchers.IO) {
        require(track.local && track.uri.startsWith("$collection/"))
        val removed = resolver.delete(
            Uri.parse(track.uri), "${Media.OWNER_PACKAGE_NAME}=? AND ${Media.RELATIVE_PATH}=?",
            arrayOf(context.packageName, folder),
        )
        if (removed == 0) throw IOException("该文件已移动或删除")
        metadata.edit().remove(track.uri).apply()
    }
}

/** Probe the actual first audio stream. Missing platform support must not block FFmpeg imports. */
private fun readSampleRate(open: MediaExtractor.() -> Unit): Int = runCatching {
    val extractor = MediaExtractor()
    try {
        extractor.open()
        (0 until extractor.trackCount).firstNotNullOfOrNull { index ->
            val format = extractor.getTrackFormat(index)
            if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true &&
                format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
            ) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 } else null
        } ?: 0
    } finally {
        extractor.release()
    }
}.getOrDefault(0)

private data class AudioInfo(val title: String?, val artist: String?, val duration: Long)

private fun MediaMetadataRetriever.audioInfo() = AudioInfo(
    title = extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
    artist = extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
    duration = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
)

private fun extensionOf(name: String) = name.substringAfterLast('.', "").lowercase()
    .takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "audio"
