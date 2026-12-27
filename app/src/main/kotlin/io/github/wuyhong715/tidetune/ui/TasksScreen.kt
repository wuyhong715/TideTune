package io.github.wuyhong715.tidetune.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.Section
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.sampleRateLabel
import io.github.wuyhong715.tidetune.work.QueueItem
import io.github.wuyhong715.tidetune.work.Stage

@Composable
internal fun TasksScreen(
    jobs: List<QueueItem>,
    files: List<Track>,
    dispatch: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        val active = jobs.count { !it.stage.finished }
        PageHeading("任务") {
            if (jobs.size > active) SmallAction("清除已结束", { dispatch(Action.ClearFinished) })
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (jobs.isEmpty()) item {
                EmptyView(
                    R.drawable.ic_list_checks, "暂无任务",
                    "这里会显示下载和转码进度，完成后可在曲库中播放。",
                    Modifier.padding(top = 32.dp),
                ) {
                    Button({ dispatch(Action.Navigate(Section.DISCOVER)) }) { Text("去发现音乐") }
                }
            }
            if (active > 0) item {
                BlockHeading("进行中 · $active", Modifier.padding(horizontal = 20.dp))
            }
            items(jobs.take(active), key = { it.id }) {
                TaskRow(it, files, dispatch)
            }
            if (jobs.size > active) item {
                BlockHeading("最近任务", Modifier.padding(horizontal = 20.dp))
            }
            items(jobs.drop(active), key = { it.id }) { item ->
                TaskRow(item, files, dispatch)
            }
        }
    }
}

@Composable
private fun TaskRow(
    item: QueueItem,
    files: List<Track>,
    dispatch: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val task = item.transfer
    val track = task.track
    val ext = task.export.extension(track).uppercase()
    val kind = when {
        track.local -> "转码"
        task.export.format == AudioFormat.ORIGINAL -> "下载"
        else -> "下载并转码"
    }
    val outputIndex = files.indexOfFirst { it.uri == item.output }
    val failed = item.stage == Stage.FAILED
    val finished = item.stage.finished
    val detail = listOfNotNull(
        "$kind · $ext",
        task.export.kbps.takeIf { it > 0 }?.let { "$it kbps" },
        (files.getOrNull(outputIndex)?.sampleRateHz?.takeIf { it > 0 } ?: task.export.sampleRateHz)
            .takeIf { it > 0 }?.let { "${sampleRateLabel(it)} kHz" },
    ).joinToString(" · ")
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 9.dp, top = 12.dp, bottom = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(track, Modifier.size(55.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(track.title, fontSize = 16.sp, maxLines = 1, fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
                Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
                val label = when {
                    failed -> item.error ?: item.stage.label
                    item.stage == Stage.DONE && outputIndex < 0 -> "已完成 · 文件不在曲库"
                    !finished && item.percent >= 0 -> "${item.stage.label}  ${item.percent}%"
                    else -> item.stage.label
                }
                Text(
                    label, fontSize = 13.sp, lineHeight = 18.sp,
                    color = if (failed) colors.error else if (!finished || item.stage == Stage.DONE) colors.primary
                    else colors.onSurfaceVariant,
                )
            }
            when {
                !finished -> GlyphButton(R.drawable.ic_x, "取消任务，${track.title}", { dispatch(Action.Cancel(item.id)) })
                failed || item.stage == Stage.CANCELLED ->
                    SmallAction("重试", { dispatch(Action.Add(task)) })
                outputIndex >= 0 -> GlyphButton(
                    R.drawable.ic_play, "播放，${track.title}", { dispatch(Action.Play(files, outputIndex)) },
                    tint = colors.primary, size = 19.dp,
                )
            }
        }
        if (!finished) {
            val bar = Modifier.padding(top = 11.dp, end = 11.dp).fillMaxWidth()
            if (item.percent >= 0) LinearProgressIndicator(progress = { item.percent / 100f }, modifier = bar)
            else LinearProgressIndicator(modifier = bar)
        }
    }
}
