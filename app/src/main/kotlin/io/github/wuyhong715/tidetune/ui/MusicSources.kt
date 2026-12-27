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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.SearchSource
import io.github.wuyhong715.tidetune.engine.Source

private val sources = Source.entries.filterNot { it == Source.DEVICE }
private val allSources: List<SearchSource> = sources + MusicPlatform.entries

internal val SearchSource.label: String get() = when (this) {
    is MusicPlatform -> label
    is Source -> sourceLabel
}

private val Source.sourceLabel: String get() = when (this) {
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

internal fun SearchSource.suggestions() = when (this) {
    MusicPlatform.KUGOU, MusicPlatform.KUWO -> listOf("茉莉花", "钢琴", "古筝", "民谣", "古典", "电子", "爵士")
    is MusicPlatform -> listOf("钢琴", "民谣", "古筝", "电子", "爵士", "古典", "摇滚")
    Source.JUKEBOX -> listOf("爵士", "歌剧", "钢琴", "古典", "小提琴", "进行曲", "圆舞曲")
    Source.GAME -> listOf("战斗", "太空", "像素", "钢琴", "奇幻", "循环", "森林")
    Source.ARCHIVE -> listOf("钢琴", "巴赫", "氛围", "爵士", "电子", "吉他", "古典")
    Source.OPENVERSE -> listOf("雨声", "自然", "海浪", "吉他", "氛围", "钢琴", "电子")
    else -> listOf("钢琴", "爵士", "小提琴", "古典", "吉他", "自然", "氛围")
}

@Composable
internal fun SourceTabs(source: SearchSource, select: (SearchSource) -> Unit, modifier: Modifier = Modifier) {
    val index = allSources.indexOf(source)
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
        items(allSources, key = { it.label }) { option ->
            Choice(option.label, option == source, { select(option) }, Modifier.widthIn(min = 106.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceSheet(
    source: SearchSource,
    configured: Set<MusicPlatform>,
    select: (SearchSource) -> Unit,
    configure: (MusicPlatform) -> Unit,
    dismiss: () -> Unit,
) {
    var platforms by rememberSaveable(source) { mutableStateOf(source is MusicPlatform) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Text("选择搜索音源", Modifier.padding(start = 4.dp), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Choice("开放音源", !platforms, { platforms = false }, Modifier.weight(1f), R.drawable.ic_globe)
                Choice("music-lib", platforms, { platforms = true }, Modifier.weight(1f), R.drawable.ic_headphones)
            }
            if (platforms) {
                PlatformOptions(source, configured, select, configure)
            } else {
                OpenOptions(source, select)
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun OpenOptions(source: SearchSource, select: (SearchSource) -> Unit) {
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
}

@get:DrawableRes
internal val MusicPlatform.icon: Int get() = when (this) {
    MusicPlatform.NETEASE -> R.drawable.ic_disc_3
    MusicPlatform.QQ -> R.drawable.ic_music_4
    MusicPlatform.KUGOU -> R.drawable.ic_audio_lines
    MusicPlatform.KUWO -> R.drawable.ic_headphones
    MusicPlatform.JOOX -> R.drawable.ic_music_2
}

@Composable
private fun PlatformOptions(
    source: SearchSource,
    configured: Set<MusicPlatform>,
    select: (SearchSource) -> Unit,
    configure: (MusicPlatform) -> Unit,
) {
    Text(
        "选择平台搜索曲目，点右侧可单独设置 Cookie。",
        Modifier.padding(start = 4.dp, bottom = 10.dp), fontSize = 13.sp,
        color = colors.onSurfaceVariant, lineHeight = 19.sp,
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (platform in MusicPlatform.entries) {
            val active = platform == source
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (active) colors.primaryContainer else colors.surface).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).selectable(active, role = Role.RadioButton, onClick = { select(platform) })
                        .padding(start = 10.dp, end = 4.dp, top = 13.dp, bottom = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(40.dp).background(colors.surfaceVariant, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(platform.icon, size = 22.dp, tint = colors.primary)
                    }
                    Text(platform.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (active) Glyph(R.drawable.ic_check, size = 17.dp, tint = colors.primary)
                }
                CookieButton(platform, platform in configured, { configure(platform) })
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Glyph(R.drawable.ic_lock_keyhole, size = 16.dp, tint = colors.primary)
        Text(
            "Cookie 可选，仅在本机加密保存。曲目在官方平台打开，播放和下载遵循平台授权。",
            fontSize = 13.sp, color = colors.onSurfaceVariant, lineHeight = 20.sp,
        )
    }
}
