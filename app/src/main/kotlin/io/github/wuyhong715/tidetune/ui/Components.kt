package io.github.wuyhong715.tidetune.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.engine.Rights
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.sampleRateLabel
import java.util.Locale

private val Light = lightColorScheme(
    primary = Color(0xFF075E50), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9EEE5), onPrimaryContainer = Color(0xFF064D42),
    secondary = Color(0xFF416A61), secondaryContainer = Color(0xFFE5F2EA),
    background = Color(0xFFFAFAF7), onBackground = Color(0xFF142925),
    surface = Color(0xFFFAFAF7), onSurface = Color(0xFF142925),
    surfaceContainer = Color.White, surfaceVariant = Color(0xFFEDF1EC),
    onSurfaceVariant = Color(0xFF526660), outline = Color(0xFF70847D),
    outlineVariant = Color(0xFFE1E7E1), error = Color(0xFFB4352C),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8CDDC1), onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF174A40), onPrimaryContainer = Color(0xFFB5F0D8),
    secondary = Color(0xFF99C9BB), secondaryContainer = Color(0xFF213D34),
    background = Color(0xFF101715), onBackground = Color(0xFFE2F0E9),
    surface = Color(0xFF101715), onSurface = Color(0xFFE2F0E9),
    surfaceContainer = Color(0xFF19231F), surfaceVariant = Color(0xFF22302B),
    onSurfaceVariant = Color(0xFFA7BFB5), outline = Color(0xFF7A9288),
    outlineVariant = Color(0xFF2F3E38), error = Color(0xFFFFB5AA),
)

@Composable
fun TideTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}

internal val colors @Composable get() = MaterialTheme.colorScheme

private val covers = intArrayOf(
    R.drawable.cover_0, R.drawable.cover_1, R.drawable.cover_2, R.drawable.cover_3,
    R.drawable.cover_4, R.drawable.cover_5, R.drawable.cover_6, R.drawable.cover_7,
)

@Composable
internal fun Cover(track: Track, modifier: Modifier = Modifier, radius: Dp = 11.dp) {
    Image(
        painterResource(covers[track.art]), contentDescription = null,
        modifier = modifier.aspectRatio(1f).clip(RoundedCornerShape(radius)),
        contentScale = ContentScale.Crop,
    )
}

@Composable
internal fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF085B4D)),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.logo_wave), null, Modifier.fillMaxSize().scale(1.43f))
        }
        Spacer(Modifier.width(10.dp))
        Text("音汐", fontWeight = FontWeight.Bold, fontSize = 23.sp, letterSpacing = 0.7.sp)
        Spacer(Modifier.width(7.dp))
        Text("TideTune", fontWeight = FontWeight.Medium, fontSize = 15.sp, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun Glyph(
    @DrawableRes id: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    tint: Color = LocalContentColor.current,
    size: Dp = 22.dp,
) {
    Icon(painterResource(id), description, modifier.size(size), tint = tint)
}

@Composable
internal fun GlyphButton(
    @DrawableRes id: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = colors.onSurface,
    size: Dp = 22.dp,
) {
    IconButton(onClick, modifier) { Glyph(id, description = description, tint = tint, size = size) }
}

@Composable
internal fun PageHeading(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp).heightIn(min = 70.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 26.sp)
        trailing()
    }
}

@Composable
internal fun BlockHeading(
    title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        action?.invoke()
    }
}

@Composable
internal fun SmallAction(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null,
) {
    TextButton(onClick, modifier, contentPadding = PaddingValues(horizontal = 8.dp)) {
        if (icon != null) {
            Glyph(icon, size = 15.dp)
            Spacer(Modifier.width(5.dp))
        }
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun Choice(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
) {
    val bg = if (active) colors.primary else colors.surfaceVariant
    val ink = if (active) colors.onPrimary else colors.onSurface
    Row(
        modifier.heightIn(min = 44.dp)
            .semantics { selected = active }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, tint = ink, size = 17.dp)
            Spacer(Modifier.width(7.dp))
        }
        Text(title, color = ink, fontSize = 14.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun TrackRow(
    track: Track,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    details: String = listOf(track.byline(), timeText(track.durationMs)).joinToString("  ·  "),
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Cover(track, Modifier.size(53.dp))
            if (isPlaying) {
                Box(Modifier.size(53.dp).background(Color.Black.copy(alpha = .48f), RoundedCornerShape(11.dp)))
                Glyph(R.drawable.ic_audio_lines, description = "正在播放", tint = Color.White)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                track.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
                color = if (isPlaying) colors.primary else colors.onSurface,
                maxLines = if (track.title.length > 26) 2 else 1, overflow = TextOverflow.Ellipsis,
            )
            Text(details, fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (track.local) {
            GlyphButton(R.drawable.ic_ellipsis_vertical, "更多操作，${track.title}", onOptions)
        } else {
            GlyphButton(R.drawable.ic_download, "下载，${track.title}", onOptions, tint = colors.primary, size = 21.dp)
        }
    }
}

@Composable
internal fun EmptyView(
    icon: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(76.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(icon, size = 32.dp, tint = colors.onPrimaryContainer)
        }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, fontSize = 14.sp, lineHeight = 22.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

internal fun Track.byline() = artist.ifBlank { if (local) "本地音频" else "未知艺术家" }
internal fun Track.fileDetails() = listOfNotNull(
    ext.uppercase(),
    sampleRateHz.takeIf { it > 0 }?.let { "${sampleRateLabel(it)} kHz" },
    durationMs.takeIf { it > 0 }?.let(::timeText),
    byteText(bytes).takeIf { it.isNotEmpty() },
).joinToString("  ·  ")
internal fun Track.licenseLabel() = when (rights) {
    Rights.PD -> if (source == Source.JUKEBOX) "公有领域（美国）" else "公有领域"
    Rights.CC0 -> "CC0"
    Rights.LOCAL -> "本地音频"
}
internal fun Track.sourceLabel() = when (source) {
    Source.OPENVERSE -> "Openverse · Freesound 预览版"
    else -> source.label
}

internal fun timeText(ms: Long): String {
    if (ms <= 0) return "0:00"
    val sec = ms / 1000
    return if (sec < 3600) String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60)
    else String.format(Locale.ROOT, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
}

internal fun byteText(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024 * 1024 -> "${maxOf(1L, bytes / 1024)} KB"
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    else -> String.format(Locale.ROOT, "%.1f GB", bytes / 1073741824.0)
}
