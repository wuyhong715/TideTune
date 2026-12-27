package io.github.wuyhong715.tidetune.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.Section
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.media.Playing

@Composable
internal fun LibraryScreen(
    files: List<Track>,
    playing: Playing,
    dispatch: (Action) -> Unit,
    onDetails: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val filtered = remember(files, query) {
        if (query.isBlank()) files else files.filter { it.matches(query) }
    }
    val dismissKeyboard = {
        keyboard?.hide()
        focus.clearFocus()
    }
    val clear = { dismissKeyboard(); query = "" }
    val play: (Int) -> Unit = { index ->
        // The keyboard hides the mini player. Keep the filter but reveal the transport controls.
        dismissKeyboard()
        dispatch(Action.Play(filtered, index))
    }
    BackHandler(editing || query.isNotEmpty(), onBack = clear)
    Column(modifier) {
        PageHeading("本地曲库") {
            GlyphButton(R.drawable.ic_refresh_cw, "刷新曲库", { dispatch(Action.Refresh) }, size = 20.dp)
        }
        if (files.isNotEmpty()) {
            QueryBar(
                text = query, editing = editing, onEdit = { query = it.take(120) },
                onSearch = dismissKeyboard, onClear = clear,
                onFocusChange = { editing = it },
                placeholder = "按曲名、艺术家或格式筛选",
                label = "搜索本地曲库", explicitSubmit = false,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (files.isEmpty()) {
                item {
                    EmptyView(
                        R.drawable.ic_disc_3,
                        "曲库还是空的",
                        "下载或转码完成后，音乐会保存在 Music/TideTune，可以离线播放。",
                        Modifier.padding(top = 32.dp),
                    ) {
                        Button({ dispatch(Action.Navigate(Section.DISCOVER)) }) { Text("去发现音乐") }
                        TextButton({ dispatch(Action.Navigate(Section.CONVERT)) }) { Text("转码本地文件") }
                    }
                }
            } else if (filtered.isEmpty()) {
                item {
                    EmptyView(R.drawable.ic_search, "曲库中没有匹配的音频", "试试其他曲名、艺术家或格式。") {
                        TextButton(clear) { Text("清空筛选") }
                    }
                }
            } else {
                item {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 5.dp)
                            .fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(18.dp))
                            .padding(horizontal = 15.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${filtered.size} 首  ·  ${byteText(filtered.sumOf { it.bytes })}",
                                color = colors.onPrimaryContainer, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                            )
                            Text("Music/TideTune", color = colors.onPrimaryContainer, fontSize = 13.sp)
                        }
                        FilledTonalButton(
                            { play(0) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.primary, contentColor = colors.onPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Glyph(R.drawable.ic_play, size = 14.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("播放全部")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                itemsIndexed(filtered, key = { _, track -> track.id }) { i, item ->
                    TrackRow(
                        item, playing.active && playing.track?.id == item.id,
                        { play(i) }, { dismissKeyboard(); onDetails(item) },
                        details = item.fileDetails(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun FileOptions(
    track: Track,
    onConvert: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        TrackSummary(track, Modifier.padding(horizontal = 22.dp))
        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 15.dp), color = colors.outlineVariant)
        MenuLine(R.drawable.ic_audio_lines, "转码为其他格式", onConvert)
        MenuLine(R.drawable.ic_share_2, "分享音频文件", onShare)
        MenuLine(R.drawable.ic_trash_2, "从设备删除", onDelete, danger = true)
    }
}

@Composable
internal fun MenuLine(
    icon: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, tint = if (danger) colors.error else colors.primary, size = 20.dp)
        Spacer(Modifier.width(13.dp))
        Text(title, Modifier.weight(1f), fontSize = 16.sp, color = if (danger) colors.error else colors.onSurface)
        if (!danger) Glyph(R.drawable.ic_chevron_right, tint = colors.outline, size = 17.dp)
    }
}
