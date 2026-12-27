package io.github.wuyhong715.tidetune.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.wuyhong715.tidetune.MainActivity
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.TideApplication
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.CopyProgress
import io.github.wuyhong715.tidetune.engine.InvalidAudio
import io.github.wuyhong715.tidetune.engine.ServerFailure
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.media.AudioEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

class AudioWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val app get() = applicationContext as TideApplication
    private val progress = MutableStateFlow(Stage.QUEUED to -1)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val transfer = app.queue.read(id)?.transfer ?: return@withContext failed("任务信息已丢失，请重新创建")
        val dir = File(app.cacheDir, "transfer-$id")
        try {
            val notificationId = id.hashCode().and(Int.MAX_VALUE).coerceAtLeast(1)
            val info = foreground(transfer, notificationId)
            try {
                setForeground(info)
            } catch (_: IllegalStateException) {
                // If the OS does not allow foreground promotion from the background,
                // WorkManager may still run a normal time-limited job.
            }
            slots.withPermit {
                dir.mkdirs()
                if (transfer.track.bytes > 0 && dir.usableSpace < transfer.track.bytes + 16L * 1024 * 1024) {
                    throw InvalidAudio("存储空间不足")
                }
                process(transfer, dir)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidAudio) {
            failed(e.message ?: "无法读取音频")
        } catch (e: ServerFailure) {
            if ((e.status == 429 || e.status in 500..599) && runAttemptCount < 2) Result.retry()
            else failed("下载失败（${e.status}），请重新搜索或更换来源")
        } catch (_: SecurityException) {
            failed("无法访问文件，请重新选择")
        } catch (_: FileNotFoundException) {
            failed("文件已移动、删除或无法打开")
        } catch (e: IOException) {
            when {
                e.message.orEmpty().contains("ENOSPC") -> failed("存储空间不足")
                progress.value.first == Stage.DOWNLOAD && runAttemptCount < 2 -> Result.retry()
                progress.value.first == Stage.DOWNLOAD -> failed("网络中断，请检查连接后重试")
                else -> failed("文件读写失败，请检查空间和文件权限")
            }
        } catch (_: LinkageError) {
            failed("此设备无法载入音频编码器")
        } catch (_: Exception) {
            failed("任务未完成，请尝试其他音频或格式")
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun process(task: Transfer, dir: File) = coroutineScope {
        val updates = launch {
            progress.collect { (stage, percent) ->
                setProgress(workDataOf(STAGE to stage.name, PERCENT to percent))
                delay(300)
            }
        }
        try {
            val track = task.track
            val source = File(dir, "input.${track.ext}")
            val stage = if (track.local) Stage.IMPORT else Stage.DOWNLOAD
            progress.value = stage to -1
            if (track.local) app.library.copyInput(track, source, report(stage))
            else app.downloader.fetch(track, source, report(stage))
            val file = if (task.export.format == AudioFormat.ORIGINAL) source else {
                val target = File(dir, "output.${task.export.extension(track)}")
                progress.value = Stage.ENCODE to -1
                AudioEncoder.convert(task, source, target) { progress.value = Stage.ENCODE to it }
                source.delete()
                target
            }
            progress.value = Stage.SAVE to -1
            val uri = app.library.publish(task, file, report(Stage.SAVE))
            Result.success(workDataOf(OUTPUT to uri.toString()))
        } finally {
            updates.cancel()
        }
    }

    private fun report(stage: Stage): CopyProgress = { count, total ->
        progress.value = stage to if (total > 0) (100L * count / total).toInt().coerceIn(0, 100) else -1
    }

    private fun failed(message: String) = Result.failure(workDataOf(ERROR to message))

    private fun foreground(task: Transfer, notificationId: Int): ForegroundInfo {
        val channelId = "tidetune.transfers"
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, app.getString(R.string.task_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = Intent(app, MainActivity::class.java).apply {
            action = ACTION_QUEUE
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val cancel = WorkManager.getInstance(app).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(app, channelId)
            .setSmallIcon(R.drawable.ic_audio_lines)
            .setContentTitle(task.track.title)
            .setContentText(if (task.track.local) "正在转码 · ${task.export.description}" else "正在下载 · ${task.export.description}")
            .setContentIntent(PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setProgress(0, 0, true)
            .addAction(R.drawable.ic_x, app.getString(R.string.cancel_task), cancel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val ACTION_QUEUE = "io.github.wuyhong715.tidetune.QUEUE"
        private val slots = Semaphore(2)
    }
}
