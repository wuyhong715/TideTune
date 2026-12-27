package io.github.wuyhong715.tidetune.media

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import io.github.wuyhong715.tidetune.engine.InvalidAudio
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.engine.verifyAudio
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

object AudioEncoder {
    // Keep native memory bounded when users enqueue several large files at once.
    private val encoder = Mutex()

    suspend fun convert(
        transfer: Transfer,
        input: File,
        output: File,
        report: (Int) -> Unit,
    ) = encoder.withLock {
        val args = transfer.export.arguments(transfer.track, input, output)
        val completed = CompletableDeferred<Boolean>()
        val duration = transfer.track.durationMs
        val session = FFmpegKit.executeWithArgumentsAsync(
            args,
            { result -> completed.complete(ReturnCode.isSuccess(result.returnCode)) },
            null,
            { stats ->
                if (duration > 0 && !completed.isCompleted) {
                    report((100 * stats.time / duration).toInt().coerceIn(0, 99))
                }
            },
        )
        try {
            if (!completed.await()) throw InvalidAudio("转码失败，请检查源文件或换一种格式")
            currentCoroutineContext().ensureActive()
            output.verifyAudio()
        } finally {
            if (!completed.isCompleted) {
                session.cancel()
                withContext(NonCancellable) { withTimeoutOrNull(5000) { completed.await() } }
            }
        }
    }
}
