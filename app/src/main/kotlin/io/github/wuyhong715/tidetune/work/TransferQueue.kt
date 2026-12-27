package io.github.wuyhong715.tidetune.work

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import io.github.wuyhong715.tidetune.TideApplication
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Export
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.Transfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class Stage(val label: String) {
    QUEUED("等待中"), RETRY("等待网络重试"), DOWNLOAD("下载中"), IMPORT("读取中"),
    ENCODE("转码中"), SAVE("正在保存"), DONE("已完成"), FAILED("未完成"), CANCELLED("已取消"),
    ;

    val finished get() = this == DONE || this == FAILED || this == CANCELLED
}

data class QueueItem(
    val id: UUID,
    val transfer: Transfer,
    val created: Long,
    val stage: Stage = Stage.QUEUED,
    val percent: Int = -1,
    val error: String? = null,
    val output: String? = null,
)

private const val QUEUE_TAG = "audio-exports"
internal const val STAGE = "stage"
internal const val PERCENT = "percent"
internal const val ERROR = "error"
internal const val OUTPUT = "output"

/**
 * WorkManager owns execution state and restart policy. Store the source with the request ID
 * separately so even a long document URI stays out of WorkManager's 10 KB progress payload.
 */
class TransferQueue(private val app: TideApplication) {
    private val manager = WorkManager.getInstance(app)
    private val requests = app.getSharedPreferences("transfer_requests", Context.MODE_PRIVATE)
    private val revisions = MutableStateFlow(0)
    private val enqueueLock = Mutex()

    val items = combine(manager.getWorkInfosByTagFlow(QUEUE_TAG), revisions) { jobs, _ ->
        jobs.mapNotNull { job ->
            val item = read(job.id) ?: return@mapNotNull null
            val stage = when (job.state) {
                WorkInfo.State.RUNNING -> job.progress.getString(STAGE)?.let(Stage::valueOf) ?: Stage.QUEUED
                WorkInfo.State.SUCCEEDED -> Stage.DONE
                WorkInfo.State.FAILED -> Stage.FAILED
                WorkInfo.State.CANCELLED -> Stage.CANCELLED
                else -> if (job.runAttemptCount > 0) Stage.RETRY else Stage.QUEUED
            }
            item.copy(
                stage = stage,
                percent = job.progress.getInt(PERCENT, -1),
                error = job.outputData.getString(ERROR),
                output = job.outputData.getString(OUTPUT),
            )
        }.sortedWith(compareBy<QueueItem> { it.stage.finished }.thenByDescending { it.created })
    }.flowOn(Dispatchers.IO)

    fun read(id: UUID): QueueItem? {
        val raw = requests.getString(id.toString(), null) ?: return null
        return runCatching {
            val data = JSONObject(raw)
            val track = Track.decode(data.getString("track"))
            val format = AudioFormat.valueOf(data.getString("format"))
            val export = Export(format, data.getInt("rate"), data.optInt("sampleRateHz", format.sampleRatesHz.first()))
            QueueItem(id, Transfer(track, export), data.getLong("created"))
        }.getOrNull()
    }

    suspend fun enqueue(transfer: Transfer): Boolean = withContext(Dispatchers.IO) {
        enqueueLock.withLock {
            val key = "export:" + UUID.nameUUIDFromBytes(transfer.key.toByteArray())
            if (manager.getWorkInfosForUniqueWork(key).get().any { !it.state.isFinished }) {
                return@withLock false
            }
            val request = OneTimeWorkRequestBuilder<AudioWorker>()
                .addTag(QUEUE_TAG)
                .setConstraints(Constraints.Builder().apply {
                    setRequiresStorageNotLow(true)
                    if (!transfer.track.local) setRequiredNetworkType(NetworkType.CONNECTED)
                }.build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .keepResultsForAtLeast(30, TimeUnit.DAYS)
                .build()
            val data = JSONObject()
                .put("created", System.currentTimeMillis())
                .put("track", transfer.track.encode())
                .put("format", transfer.export.format.name)
                .put("rate", transfer.export.kbps)
                .put("sampleRateHz", transfer.export.sampleRateHz)
            check(requests.edit().putString(request.id.toString(), data.toString()).commit())
            manager.enqueueUniqueWork(key, ExistingWorkPolicy.KEEP, request).await()
            true
        }
    }

    fun cancel(id: UUID) {
        manager.cancelWorkById(id)
    }

    suspend fun clearFinished(items: List<QueueItem>, selectedInput: Track?) = withContext(Dispatchers.IO) {
        val keep = items.filter { !it.stage.finished }.map { it.transfer.track.uri } + selectedInput?.uri
        val editor = requests.edit()
        items.filter { it.stage.finished }.forEach { item ->
            editor.remove(item.id.toString())
            val track = item.transfer.track
            if (track.local && track.uri !in keep) app.library.releaseDocument(Uri.parse(track.uri))
        }
        editor.apply()
        revisions.value++
    }
}
