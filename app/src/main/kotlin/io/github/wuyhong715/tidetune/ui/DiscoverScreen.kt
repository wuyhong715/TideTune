package io.github.wuyhong715.tidetune.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.SearchState
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.PlatformSong
import io.github.wuyhong715.tidetune.engine.SearchSource
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.media.Playing

@Composable
internal fun DiscoverScreen(
    featured: List<Track>,
    search: SearchState,
    playing: Playing,
    dispatch: (Action) -> Unit,
    onDetails: (Track) -> Unit,
    onAbout: () -> Unit,
    configured: Set<MusicPlatform>,
    changeCookie: CookieChange,
    openUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }
    var configuring by remember { mutableStateOf<MusicPlatform?>(null) }
    val platform = search.source as? MusicPlatform
    val list = rememberLazyListState()
    val submitted = search.submitted.isNotBlank()
    val showHistory = !submitted && (editing || search.text.isNotBlank())
    val selectSource: (SearchSource) -> Unit = { source ->
        showSources = false
        if (source != search.source) {
            focus.clearFocus()
            if (submitted) dispatch(Action.Search(search.submitted, source))
            else dispatch(Action.SelectSource(source))
        }
    }
    if (showSources) SourceSheet(search.source, configured, selectSource, { configuring = it }) { showSources = false }
    configuring?.let { item ->
        CookieSettings(item, item in configured, changeCookie) { configuring = null }
    }
    BackHandler(editing && search.text.isBlank()) { focus.clearFocus() }
    val startSearch: (String) -> Unit = { value ->
        if (value.isNotBlank()) {
            focus.clearFocus()
            dispatch(Action.Search(value))
        }
    }
    // Search history and the landing page share suggestion chips. Reset their scroll
    // anchor as the keyboard closes so the featured controls return to the screen.
    LaunchedEffect(search.submitted, search.source, showHistory) { list.scrollToItem(0) }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp).heightIn(min = 66.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Brand(Modifier.weight(1f))
            TextButton(
                { focus.clearFocus(); showSources = true },
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("音源", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(3.dp))
                Glyph(R.drawable.ic_chevron_down, size = 16.dp)
            }
            GlyphButton(R.drawable.ic_info, "关于音汐", onAbout, tint = colors.onSurfaceVariant)
        }
        QueryBar(
            text = search.text, editing = editing, onEdit = { dispatch(Action.Edit(it)) },
            onSearch = { startSearch(search.text) },
            onClear = { focus.clearFocus(); dispatch(Action.ClearSearch) },
            onFocusChange = { editing = it },
            placeholder = if (search.source == Source.COMMONS) "搜索曲名、作曲家或乐器"
                else "在${search.source.label}中搜索",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        LazyColumn(
            state = list, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
        ) {
            if (submitted) {
                item(key = "source") {
                    SourceTabs(search.source, selectSource)
                    if (platform != null) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("music-lib · 点曲目在官网打开", Modifier.weight(1f),
                                fontSize = 13.sp, color = colors.onSurfaceVariant)
                            CookieButton(platform, platform in configured, { configuring = platform })
                        }
                    } else {
                        Text(
                            (search.source as Source).note, Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            fontSize = 13.sp, color = colors.onSurfaceVariant,
                        )
                    }
                    if (search.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
                if (search.error != null) {
                    item(key = "offline") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                                .background(colors.surfaceVariant, RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(R.drawable.ic_cloud_off, size = 18.dp, tint = colors.onSurfaceVariant)
                            Spacer(Modifier.width(9.dp))
                            Text(search.error, Modifier.weight(1f), fontSize = 13.sp, lineHeight = 18.sp)
                            SmallAction("重试", {
                                if (search.next != null) dispatch(Action.More)
                                else startSearch(search.submitted)
                            })
                        }
                    }
                }
                if (platform != null && !search.loading && search.songs.isEmpty()) {
                    item(key = "platform-empty") {
                        EmptyView(
                            platform.icon,
                            if (search.error == null) "平台未返回可展示的曲目" else "也可以在官网搜索",
                            "可更换关键词或音源，也可前往${platform.label}继续搜索「${search.submitted}」。",
                        ) {
                            OutlinedButton(onClick = { openUrl(platform.searchPage(search.submitted)) }) {
                                Text("去官网搜索")
                                Spacer(Modifier.width(6.dp))
                                Glyph(R.drawable.ic_external_link, size = 16.dp)
                            }
                        }
                    }
                } else if (platform == null && search.results.isEmpty() && !search.loading && search.error == null) {
                    item(key = "empty") {
                        EmptyView(
                            R.drawable.ic_search, "未找到可用的录音",
                            if (search.next != null) "本页没有符合许可和格式要求的音频，可继续查看下一页。"
                            else "换一个曲名或作者，或切换上方曲库再试。",
                        )
                    }
                }
                itemsIndexed(search.songs, key = { _, song -> "${song.platform.key}:${song.id}" }) { index, song ->
                    PlatformSongRow(song, index + 1, { openUrl(song.page) })
                }
                itemsIndexed(search.results, key = { _, track -> track.id }) { index, track ->
                    TrackRow(
                        track, playing.active && playing.track?.id == track.id,
                        { dispatch(Action.Play(search.results, index)) }, { onDetails(track) },
                        details = listOfNotNull(
                            track.byline().take(24), track.ext.uppercase(),
                            track.durationMs.takeIf { it > 0 }?.let(::timeText), track.licenseLabel(),
                        ).joinToString(" · "),
                    )
                }
                if (search.next != null && !search.loading && search.error == null) {
                    item(key = "next") {
                        TextButton({ dispatch(Action.More) }, Modifier.fillMaxWidth()) {
                            Text("加载更多")
                            Glyph(R.drawable.ic_chevron_down, size = 17.dp)
                        }
                    }
                }
            } else {
                if (showHistory && search.history.isNotEmpty()) {
                    item("history") {
                        BlockHeading("最近搜索", Modifier.padding(start = 20.dp, end = 12.dp)) {
                            SmallAction("清空", { dispatch(Action.ClearHistory) }, icon = R.drawable.ic_trash_2)
                        }
                        SearchChips(search.history, startSearch)
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (!showHistory && platform != null) {
                    item("platform") {
                        SourceTabs(platform, selectSource)
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
                                .background(colors.primaryContainer, RoundedCornerShape(19.dp))
                                .padding(start = 16.dp, end = 6.dp, top = 15.dp, bottom = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(platform.icon, tint = colors.onPrimaryContainer, size = 24.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(platform.label, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                                Text("music-lib · 在官网打开曲目", fontSize = 12.sp, color = colors.onPrimaryContainer)
                            }
                            CookieButton(platform, platform in configured, { configuring = platform })
                        }
                    }
                } else if (!showHistory) {
                    item("hero") {
                        val track = featured.first()
                        val active = playing.active && playing.track?.id == track.id
                        FeatureBanner(
                            track, active, onPlay = {
                                if (playing.track?.id == track.id) dispatch(Action.Toggle)
                                else dispatch(Action.Play(featured))
                            },
                            onDownload = { onDetails(track) },
                            modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
                        )
                    }
                }
                item(if (showHistory) "history-suggestions" else "suggestions") {
                    if (showHistory || platform != null) BlockHeading("试试这些", Modifier.padding(horizontal = 20.dp))
                    else Spacer(Modifier.height(16.dp))
                    SearchChips(search.source.suggestions(), startSearch)
                    Spacer(Modifier.height(10.dp))
                }
                if (!showHistory) {
                    item("selection-title") {
                        BlockHeading(if (platform == null) "精选曲目" else "开放音源精选", Modifier.padding(start = 20.dp, end = 12.dp)) {
                            SmallAction(
                                "播放全部", { dispatch(Action.Play(featured.drop(1))) },
                                icon = R.drawable.ic_list_music,
                            )
                        }
                    }
                    itemsIndexed(featured.drop(1), key = { _, item -> item.id }) { index, track ->
                        TrackRow(
                            track, playing.active && playing.track?.id == track.id,
                            onPlay = { dispatch(Action.Play(featured, index + 1)) },
                            onOptions = { onDetails(track) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformSongRow(song: PlatformSong, number: Int, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "在${song.platform.label}打开", onClick = open)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(
            Modifier.size(46.dp).background(colors.surfaceVariant, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString().padStart(2, '0'), fontWeight = FontWeight.Bold, color = colors.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(song.artist, song.album).filter(String::isNotBlank).joinToString(" · ").ifBlank { song.platform.label },
                fontSize = 13.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (song.durationMs > 0) Text(timeText(song.durationMs), color = colors.onSurfaceVariant, fontSize = 13.sp)
        Glyph(R.drawable.ic_external_link, description = "在官网打开，${song.title}", tint = colors.primary, size = 18.dp)
    }
}

@Composable
internal fun QueryBar(
    text: String,
    editing: Boolean,
    onEdit: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索曲名、作曲家或乐器",
    label: String = "搜索音乐",
    explicitSubmit: Boolean = true,
) {
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(17.dp))
            .background(colors.surfaceVariant).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(R.drawable.ic_search, tint = colors.onSurfaceVariant, size = 20.dp)
        Spacer(Modifier.width(11.dp))
        BasicTextField(
            value = text, onValueChange = onEdit, singleLine = true,
            modifier = Modifier.weight(1f).onFocusChanged { onFocusChange(it.isFocused) }
                .semantics { contentDescription = label },
            textStyle = TextStyle(color = colors.onSurface, fontSize = 16.sp),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { field ->
                Box(Modifier.heightIn(min = 50.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(placeholder, fontSize = 15.sp, color = colors.onSurfaceVariant)
                    field()
                }
            },
        )
        if (editing && text.isEmpty()) {
            GlyphButton(R.drawable.ic_x, "取消搜索", onClear, size = 18.dp, tint = colors.onSurfaceVariant)
        }
        if (text.isNotEmpty()) {
            GlyphButton(R.drawable.ic_x, "清空搜索", onClear, size = 18.dp, tint = colors.onSurfaceVariant)
            if (explicitSubmit) IconButton(onSearch, enabled = text.isNotBlank()) {
                Box(Modifier.size(37.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Glyph(R.drawable.ic_arrow_right, description = "提交搜索", tint = colors.onPrimary, size = 20.dp)
                }
            }
        }
    }
}

@Composable
private fun SearchChips(items: List<String>, select: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        for (item in items) {
            Surface(
                onClick = { select(item) }, shape = CircleShape, color = colors.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier.heightIn(min = 38.dp),
            ) {
                Box(Modifier.padding(horizontal = 17.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(item, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun FeatureBanner(
    track: Track,
    active: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(23.dp))) {
        Image(
            painterResource(R.drawable.night_lake), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd,
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(listOf(Color(0x66062334), Color.Transparent)),
            ),
        )
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                .heightIn(min = (maxWidth / 2 - 32.dp).coerceIn(136.dp, 200.dp)),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_radio, tint = Color(0xFFFFE3AF), size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text("本期选听", color = Color(0xFFFFE3AF), fontSize = 12.sp, letterSpacing = 1.sp)
            }
            Column(Modifier.padding(vertical = 7.dp)) {
                Text(track.title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text("${track.artist}  ·  ${timeText(track.durationMs)}", color = Color(0xFFE6F1F0), fontSize = 14.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFF4D9), contentColor = Color(0xFF092E37)),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Glyph(if (active) R.drawable.ic_pause else R.drawable.ic_play, size = 15.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(if (active) "暂停" else "播放", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                FilledIconButton(
                    onDownload, colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White.copy(alpha = .18f), contentColor = Color.White,
                    ),
                ) { Glyph(R.drawable.ic_download, description = "下载，${track.title}", size = 18.dp) }
            }
        }
    }
}
