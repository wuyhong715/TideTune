package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest

const val MAX_INPUT_BYTES = 1_024L * 1_024L * 1_024L
class InvalidAudio(message: String) : IOException(message)
class ServerFailure(val status: Int) : IOException("下载服务器返回 $status")

typealias CopyProgress = (bytes: Long, total: Long) -> Unit

/** The caller owns both streams. A non-positive expected length denotes an unknown length. */
suspend fun copyAudio(
    input: InputStream,
    output: OutputStream,
    expected: Long,
    limit: Long = MAX_INPUT_BYTES,
    onProgress: CopyProgress = { _, _ -> },
): Long = withContext(Dispatchers.IO) {
    if (expected > limit) throw InvalidAudio("输入文件超过 1 GB")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    while (true) {
        ensureActive()
        val read = input.read(buffer)
        if (read == -1) break
        bytes += read
        if (bytes > limit) throw InvalidAudio("输入文件超过 1 GB")
        output.write(buffer, 0, read)
        onProgress(bytes, expected)
    }
    if (bytes == 0L) throw InvalidAudio("音频文件为空")
    if (expected > 0 && bytes != expected) throw IOException("文件不完整，请重新下载")
    bytes
}

/** The public GitHub Contents API uses its raw media type even for a binary file. */
internal fun Response.hasAudioType(source: Source): Boolean {
    val type = body.contentType() ?: return false
    if (type.type == "audio") return true
    if (type.type != "application") return false
    return type.subtype in setOf("ogg", "octet-stream", "x-flac", "flac") ||
        (source == Source.GAME && request.url.host == "api.github.com" && type.subtype == "vnd.github.raw+json")
}

class Downloader(private val http: OkHttpClient) {
    suspend fun fetch(track: Track, destination: File, onProgress: CopyProgress) = coroutineScope {
        require(!track.local)
        val request = Request.Builder().url(track.uri).header("Accept-Encoding", "identity").build()
        val call = http.newCall(request)
        // Cancelling the waiting coroutine must also interrupt a blocked socket read.
        val transfer = async(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (response.code != 200) throw ServerFailure(response.code)
                    if (response.body.contentType() != null && !response.hasAudioType(track.source)) {
                        throw InvalidAudio("来源未返回音频文件")
                    }
                    val size = response.body.contentLength()
                    if (size > 0 && track.bytes > 0 && size != track.bytes) {
                        throw InvalidAudio("源文件已更新，请重新搜索")
                    }
                    val digest = if (track.source == Source.GAME) MessageDigest.getInstance("SHA-256") else null
                    val stream = response.body.byteStream()
                    val input = if (digest != null) DigestInputStream(stream, digest) else stream
                    destination.outputStream().use { output ->
                        copyAudio(input, output, maxOf(size, track.bytes), onProgress = onProgress)
                    }
                    if (digest != null && digest.digest().toByteString().hex() != track.id.substringAfter(':')) {
                        throw InvalidAudio("文件与来源清单不符，已停止保存")
                    }
                }
                currentCoroutineContext().ensureActive()
                destination.verifyAudio()
            } catch (e: Exception) {
                destination.delete()
                throw e
            }
        }
        try {
            transfer.await()
        } finally {
            call.cancel()
        }
    }
}

fun File.verifyAudio() {
    val head = inputStream().buffered().use { it.readBytesUpTo(12) }
    if (head.size < 12) throw InvalidAudio("无法识别音频文件")
    fun tag(offset: Int) = String(head, offset, 4, Charsets.ISO_8859_1)
    val supported = tag(0) in setOf("OggS", "fLaC") ||
        (tag(0) == "RIFF" && tag(8) == "WAVE") ||
        tag(0).startsWith("ID3") || tag(4) == "ftyp" ||
        ((head[0].toInt() and 0xff) == 0xff && (head[1].toInt() and 0xe0) == 0xe0)
    if (!supported) throw InvalidAudio("文件内容不是支持的音频")
}

private fun InputStream.readBytesUpTo(length: Int): ByteArray {
    val buffer = ByteArray(length)
    var count = 0
    while (count < length) {
        val bytes = read(buffer, count, length - count)
        if (bytes < 0) break
        count += bytes
    }
    return buffer.copyOf(count)
}
