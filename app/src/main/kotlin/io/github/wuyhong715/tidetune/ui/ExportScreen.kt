package io.github.wuyhong715.tidetune.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.Section
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Export
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.engine.sampleRateLabel
import io.github.wuyhong715.tidetune.work.QueueItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConvertScreen(
    input: Track?,
    files: List<Track>,
    reading: Boolean,
    jobs: List<QueueItem>,
    dispatch: (Action) -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        ModalBottomSheet(onDismissRequest = { choosing = false }, containerColor = colors.surface) {
            Text("从本地曲库选择", Modifier.padding(horizontal = 20.dp), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            if (files.isEmpty()) {
                EmptyView(R.drawable.ic_disc_3, "曲库还是空的", "可以先从设备中选择音频，或在发现页下载音乐。") {
                    Button({ choosing = false; onPick() }) { Text("选择设备文件") }
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 14.dp)) {
                    items(files, key = { it.id }) { file ->
                        TrackSummary(
                            file,
                            Modifier.clickable {
                                choosing = false
                                dispatch(Action.UseInput(file))
                            }.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        PageHeading("音频转码")
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (input == null) {
                Surface(
                    onClick = onPick,
                    enabled = !reading,
                    color = colors.primaryContainer,
                    shape = RoundedCornerShape(23.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        if (reading) CircularProgressIndicator(Modifier.size(35.dp))
                        else Glyph(R.drawable.ic_folder_plus, size = 35.dp, tint = colors.onPrimaryContainer)
                        Text(
                            if (reading) "读取文件中" else "选择音频文件",
                            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer,
                        )
                        Text("在设备上处理，原文件保留", color = colors.onPrimaryContainer, fontSize = 13.sp)
                    }
                }
                TextButton(
                    { dispatch(Action.Refresh); choosing = true },
                    Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Glyph(R.drawable.ic_library_big, size = 16.dp)
                    Spacer(Modifier.width(7.dp))
                    Text("从本地曲库选择")
                }
            } else {
                Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceVariant) {
                    Column(Modifier.padding(start = 15.dp, end = 15.dp, top = 15.dp)) {
                        TrackSummary(input)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            SmallAction("更换文件", onPick, icon = R.drawable.ic_folder_open)
                            SmallAction("移除", { dispatch(Action.UseInput(null)) }, icon = R.drawable.ic_x)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ExportForm(
                input = input, jobs = jobs, dispatch = dispatch,
                onSubmit = { task -> dispatch(Action.Add(task)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun DownloadContent(
    track: Track,
    jobs: List<QueueItem>,
    dispatch: (Action) -> Unit,
    openUrl: (String) -> Unit,
    dismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
        Text("保存音乐", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        TrackSummary(track)
        TextButton(
            { openUrl(track.page) }, contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            Text("${track.sourceLabel()}  ·  ${track.licenseLabel()}", fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
            Glyph(R.drawable.ic_external_link, size = 14.dp)
        }
        HorizontalDivider(color = colors.outlineVariant)
        Spacer(Modifier.height(13.dp))
        ExportForm(
            input = track, jobs = jobs, dispatch = { dismiss(); dispatch(it) },
            onSubmit = { task -> dismiss(); dispatch(Action.Add(task)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
internal fun TrackSummary(track: Track, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Cover(track, Modifier.size(64.dp), radius = 13.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                track.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Text(track.fileDetails(), fontSize = 13.sp, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExportForm(
    input: Track?,
    jobs: List<QueueItem>,
    dispatch: (Action) -> Unit,
    onSubmit: (Transfer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val download = input != null && !input.local
    val preview = input?.source == Source.OPENVERSE
    var format by rememberSaveable(download) {
        mutableStateOf(if (download) AudioFormat.ORIGINAL else AudioFormat.MP3)
    }
    var rate by rememberSaveable(format) { mutableIntStateOf(format.defaultRate) }
    var preferredHz by rememberSaveable { mutableIntStateOf(0) }
    val sampleRateHz = preferredHz.takeIf { it in format.sampleRatesHz } ?: format.sampleRatesHz.first()
    val export = Export(format, rate, sampleRateHz)
    val queued = jobs.any {
        !it.stage.finished && it.transfer.track.id == input?.id && it.transfer.export == export
    }
    val formats = AudioFormat.entries.filter { download || it != AudioFormat.ORIGINAL }
    Column(modifier) {
        BlockHeading("输出格式")
        Spacer(Modifier.height(5.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            formats.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    for (option in row) {
                        Choice(
                            if (option == AudioFormat.ORIGINAL && preview) "预览版" else option.label,
                            option == format, { format = option }, Modifier.weight(1f),
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            when (format) {
                AudioFormat.ORIGINAL -> if (preview) "保存 Freesound 提供的 MP3 预览版。"
                    else "直接保存来源提供的 ${input?.ext?.uppercase()} 文件。"
                AudioFormat.MP3 -> "适合车载设备和大多数音乐播放器。"
                AudioFormat.M4A -> "采用 AAC 编码，适合手机播放。"
                AudioFormat.FLAC -> "无损压缩，无法恢复原录音已丢失的细节。"
                AudioFormat.WAV -> "16 位 PCM，适合音频编辑，占用空间较大。"
                AudioFormat.OPUS -> "节省空间，部分旧播放器可能不支持。"
            },
            fontSize = 13.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant,
        )
        if (format.bitrates.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            BlockHeading("比特率") { Text("kbps", color = colors.onSurfaceVariant, fontSize = 13.sp) }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                for (kbps in format.bitrates) {
                    Choice(kbps.toString(), kbps == rate, { rate = kbps }, Modifier.weight(1f))
                }
            }
        }
        if (format != AudioFormat.ORIGINAL) {
            Spacer(Modifier.height(12.dp))
            BlockHeading("采样率") {
                Text(if (format == AudioFormat.OPUS) "固定 48 kHz" else "kHz",
                    color = colors.onSurfaceVariant, fontSize = 13.sp)
            }
            if (format.sampleRatesHz.size > 1) {
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    format.sampleRatesHz.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            for (hz in row) {
                                val label = sampleRateLabel(hz)
                                Choice(
                                    label, hz == sampleRateHz, { preferredHz = hz },
                                    Modifier.weight(1f).semantics {
                                        contentDescription = if (hz > 0) "$label kHz" else "自动采样率"
                                    },
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    if (sampleRateHz == 0) "自动会在格式支持时保留原采样率。"
                    else "提高采样率无法恢复已丢失的细节。",
                    fontSize = 13.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                .background(colors.surfaceVariant).padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(R.drawable.ic_folder_open, size = 18.dp, tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text("保存到 Music/TideTune", fontSize = 14.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (queued) dispatch(Action.Navigate(Section.TASKS))
                else if (input != null) onSubmit(Transfer(input, export))
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            enabled = input != null, shape = RoundedCornerShape(17.dp),
        ) {
            Glyph(
                when {
                    queued -> R.drawable.ic_list_checks
                    download -> R.drawable.ic_download
                    else -> R.drawable.ic_audio_lines
                },
                size = 19.dp,
            )
            Spacer(Modifier.width(9.dp))
            Text(
                when {
                    queued -> "查看任务进度"
                    !download -> "开始转码"
                    format == AudioFormat.ORIGINAL && preview -> "下载预览版"
                    format == AudioFormat.ORIGINAL -> "下载原文件"
                    else -> "下载并转为 ${format.label}"
                },
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
