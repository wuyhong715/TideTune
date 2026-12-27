package io.github.wuyhong715.tidetune.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.media.PlayMode
import io.github.wuyhong715.tidetune.media.Playing

@Composable
internal fun MiniPlayer(
    playing: Playing,
    position: Long,
    dispatch: (Action) -> Unit,
    expand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playing.track ?: return
    Surface(
        onClick = expand, color = colors.primaryContainer, shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(Modifier.padding(start = 10.dp, end = 3.dp, top = 8.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(43.dp), radius = 10.dp)
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (playing.buffering) "正在缓冲…" else track.byline(),
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = colors.onPrimaryContainer.copy(alpha = .82f),
                    )
                }
                GlyphButton(
                    if (playing.active) R.drawable.ic_pause else R.drawable.ic_play,
                    if (playing.active) "暂停" else "继续播放", { dispatch(Action.Toggle) },
                )
                if (playing.hasMore) GlyphButton(R.drawable.ic_skip_forward, "下一首", { dispatch(Action.Next) })
                else GlyphButton(R.drawable.ic_x, "停止播放", { dispatch(Action.Stop) }, size = 18.dp)
            }
            val line = Modifier.fillMaxWidth().height(2.dp)
            if (playing.buffering) LinearProgressIndicator(modifier = line)
            else LinearProgressIndicator(
                progress = { (position.toFloat() / playing.duration.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = line, trackColor = colors.primary.copy(alpha = .08f),
            )
        }
    }
}

@Composable
internal fun PlayerSheet(
    playing: Playing,
    position: Long,
    dispatch: (Action) -> Unit,
    onDetails: (Track) -> Unit,
    dismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playing.track ?: return
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(R.drawable.ic_chevron_down, "收起播放器", dismiss)
            Text(
                if (playing.buffering) "正在缓冲…" else "正在播放",
                Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            )
            GlyphButton(R.drawable.ic_x, "停止播放", { dispatch(Action.Stop); dismiss() }, size = 19.dp)
        }
        Spacer(Modifier.height(18.dp))
        Cover(track, Modifier.widthIn(max = 330.dp).fillMaxWidth(.84f), radius = 25.dp)
        Spacer(Modifier.height(22.dp))
        Text(
            track.title, Modifier.fillMaxWidth(), fontWeight = FontWeight.Bold,
            fontSize = 22.sp, lineHeight = 29.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(5.dp))
        Text(track.byline(), color = colors.onSurfaceVariant, maxLines = 2, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        var drag by remember(track.id) { mutableStateOf<Float?>(null) }
        val playhead = drag ?: position.toFloat()
        val duration = playing.duration.coerceAtLeast(1L).toFloat()
        Slider(
            value = playhead.coerceIn(0f, duration),
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let { dispatch(Action.Seek(it.toLong())) }
                drag = null
            },
            enabled = playing.duration > 0,
            valueRange = 0f..duration,
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(timeText(playhead.toLong()), fontSize = 12.sp, color = colors.onSurfaceVariant)
            Text(timeText(playing.duration), fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mode = when (playing.mode) {
                PlayMode.ORDER -> R.drawable.ic_list_music to "顺序播放"
                PlayMode.ONE -> R.drawable.ic_repeat_1 to "单曲循环"
                PlayMode.SHUFFLE -> R.drawable.ic_shuffle to "随机播放"
            }
            GlyphButton(mode.first, "播放模式，${mode.second}", { dispatch(Action.Mode) }, tint = colors.primary)
            GlyphButton(R.drawable.ic_skip_back, "上一首", { dispatch(Action.Previous) }, size = 24.dp)
            FilledIconButton({ dispatch(Action.Toggle) }, Modifier.size(68.dp)) {
                Glyph(
                    if (playing.active) R.drawable.ic_pause else R.drawable.ic_play,
                    description = if (playing.active) "暂停" else "播放", size = 30.dp,
                )
            }
            GlyphButton(R.drawable.ic_skip_forward, "下一首", { dispatch(Action.Next) }, size = 24.dp)
            GlyphButton(
                if (track.local) R.drawable.ic_ellipsis_vertical else R.drawable.ic_download,
                if (track.local) "本地文件操作" else "下载音乐", { onDetails(track) }, tint = colors.primary,
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(
            "${track.sourceLabel()}  ·  ${track.ext.uppercase()}", color = colors.onSurfaceVariant,
            fontSize = 13.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
    }
}
