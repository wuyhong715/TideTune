package io.github.wuyhong715.tidetune.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.engine.Source

private val sources = listOf(Source.COMMONS, Source.OPENVERSE, Source.ARCHIVE, Source.JUKEBOX, Source.GAME)

internal val Source.label: String get() = when (this) {
    Source.COMMONS -> "维基共享资源"
    Source.OPENVERSE -> "Openverse"
    Source.ARCHIVE -> "互联网档案馆"
    Source.JUKEBOX -> "国会图书馆"
    Source.GAME -> "OpenGameArt"
    Source.DEVICE -> "本地文件"
}

internal val Source.note: String get() = when (this) {
    Source.COMMONS -> "公有领域及 CC0 录音 · 原文件"
    Source.OPENVERSE -> "Freesound · CC0 音频，仅提供 MP3 预览版"
    Source.ARCHIVE -> "Internet Archive · CC0 专辑与录音原文件"
    Source.JUKEBOX -> "美国历史录音 · 1900–1922 年 · 离线检索"
    Source.GAME -> "CC0 游戏配乐 · GitHub 镜像 · 离线检索"
    Source.DEVICE -> "本地文件"
}

@get:DrawableRes
private val Source.icon: Int get() = when (this) {
    Source.COMMONS -> R.drawable.ic_globe
    Source.OPENVERSE -> R.drawable.ic_audio_waveform
    Source.ARCHIVE -> R.drawable.ic_archive
    Source.JUKEBOX -> R.drawable.ic_landmark
    Source.GAME -> R.drawable.ic_gamepad_2
    Source.DEVICE -> R.drawable.ic_folder_open
}

internal fun Source.suggestions() = when (this) {
    Source.JUKEBOX -> listOf("爵士", "歌剧", "钢琴", "古典", "小提琴", "进行曲", "圆舞曲")
    Source.GAME -> listOf("战斗", "太空", "像素", "钢琴", "奇幻", "循环", "森林")
    Source.ARCHIVE -> listOf("钢琴", "巴赫", "氛围", "爵士", "电子", "吉他", "古典")
    Source.OPENVERSE -> listOf("雨声", "自然", "海浪", "吉他", "氛围", "钢琴", "电子")
    else -> listOf("钢琴", "爵士", "小提琴", "古典", "吉他", "自然", "氛围")
}

@Composable
internal fun SourceTabs(source: Source, select: (Source) -> Unit, modifier: Modifier = Modifier) {
    val index = sources.indexOf(source)
    val row = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    LaunchedEffect(source) {
        val selected = row.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (selected == null || selected.offset < 0 || selected.offset + selected.size > row.layoutInfo.viewportEndOffset) {
            row.scrollToItem(index.coerceAtLeast(0))
        }
    }
    LazyRow(
        state = row, modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sources, key = { it.name }) { option ->
            Choice(option.label, option == source, { select(option) }, Modifier.widthIn(min = 106.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceSheet(source: Source, select: (Source) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Text("选择搜索音源", Modifier.padding(start = 4.dp), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Spacer(Modifier.height(15.dp))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (option in sources) {
                    val active = source == option
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(if (active) colors.primaryContainer else colors.surface)
                            .selectable(active, role = Role.RadioButton, onClick = { select(option) })
                            .padding(horizontal = 13.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(option.icon, tint = colors.primary, size = 23.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(option.label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(option.note, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                        if (active) Glyph(R.drawable.ic_check, tint = colors.primary, size = 20.dp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "离线目录仅含曲目信息，试听和下载需要联网。",
                Modifier.padding(horizontal = 4.dp), color = colors.onSurfaceVariant, fontSize = 13.sp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
