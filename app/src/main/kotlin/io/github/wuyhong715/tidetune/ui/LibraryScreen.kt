package io.github.wuyhong715.tidetune.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
    Column(modifier) {
        PageHeading("本地曲库") {
            GlyphButton(R.drawable.ic_refresh_cw, "刷新曲库", { dispatch(Action.Refresh) }, size = 20.dp)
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
                                "${files.size} 首  ·  ${byteText(files.sumOf { it.bytes })}",
                                color = colors.onPrimaryContainer, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                            )
                            Text("Music/TideTune", color = colors.onPrimaryContainer, fontSize = 13.sp)
                        }
                        FilledTonalButton(
                            { dispatch(Action.Play(files)) },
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
                itemsIndexed(files, key = { _, track -> track.id }) { i, item ->
                    TrackRow(
                        item, playing.active && playing.track?.id == item.id,
                        { dispatch(Action.Play(files, i)) }, { onDetails(item) },
                        details = listOf(item.ext.uppercase(), timeText(item.durationMs), byteText(item.bytes))
                            .filter(String::isNotEmpty).joinToString("  ·  "),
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
