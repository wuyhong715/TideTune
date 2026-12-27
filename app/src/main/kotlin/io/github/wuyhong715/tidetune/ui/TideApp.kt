package io.github.wuyhong715.tidetune.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wuyhong715.tidetune.Action
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.Section
import io.github.wuyhong715.tidetune.TideModel
import io.github.wuyhong715.tidetune.TideState
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.media.Playing
import kotlinx.coroutines.flow.collectLatest

@Composable
fun TideApp(model: TideModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val playing by model.playing.collectAsStateWithLifecycle()
    val position by model.position.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val messages = remember { SnackbarHostState() }
    val selectFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::openDocument)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var askedPermission by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model) {
        model.messages.collectLatest { messages.showSnackbar(it, duration = SnackbarDuration.Short) }
    }
    TideTheme {
        Box(Modifier.fillMaxSize()) {
            TideScreen(
                state = state,
                playing = playing,
                position = position,
                changeCookie = model::changeCookie,
                dispatch = { event ->
                    if (event is Action.Add && Build.VERSION.SDK_INT >= 33 && !askedPermission &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        askedPermission = true
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    model.dispatch(event)
                },
                pickFile = {
                    runCatching { selectFile.launch(arrayOf("audio/*", "application/ogg")) }
                        .onFailure { model.message("未找到可用的文件选择器") }
                },
                openUrl = { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { model.message("未找到可用的浏览器") }
                },
                share = { track ->
                    val uri = Uri.parse(track.uri)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "audio/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(track.title, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, "分享音频")) }
                        .onFailure { model.message("找不到可接收音频的应用") }
                },
                modifier = Modifier.fillMaxSize(),
            )
            SnackbarHost(
                messages,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                    .padding(bottom = if (playing.track != null) 148.dp else 76.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TideScreen(
    state: TideState,
    playing: Playing,
    position: Long,
    dispatch: (Action) -> Unit,
    pickFile: () -> Unit,
    openUrl: (String) -> Unit,
    share: (Track) -> Unit,
    changeCookie: CookieChange,
    modifier: Modifier = Modifier,
) {
    var detailJson by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = remember(detailJson) { detailJson?.let(Track::decode) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Track?>(null) }
    val focus = LocalFocusManager.current
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sections = rememberSaveableStateHolder()
    val showOptions: (Track) -> Unit = { track ->
        playerOpen = false
        detailJson = track.encode()
    }
    val go: (Section) -> Unit = {
        focus.clearFocus()
        dispatch(Action.Navigate(it))
    }
    BackHandler(enabled = state.section != Section.DISCOVER || state.search.text.isNotEmpty()) {
        if (state.section != Section.DISCOVER) go(Section.DISCOVER)
        else {
            focus.clearFocus()
            dispatch(Action.ClearSearch)
        }
    }

    Surface(modifier, color = colors.background) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 740.dp).fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    sections.SaveableStateProvider(state.section.name) {
                        val full = Modifier.fillMaxSize()
                        when (state.section) {
                            Section.DISCOVER -> DiscoverScreen(
                                state.featured, state.search, playing, dispatch, showOptions, { about = true },
                                state.configuredPlatforms, changeCookie, openUrl, full,
                            )
                            Section.LIBRARY -> LibraryScreen(state.files, playing, dispatch, showOptions, full)
                            Section.CONVERT -> ConvertScreen(state.input, state.files, state.readingFile, state.jobs, dispatch, pickFile, full)
                            Section.TASKS -> TasksScreen(state.jobs, state.files, dispatch, full)
                        }
                    }
                }
                if (!keyboardVisible) {
                    MiniPlayer(
                        playing, position, dispatch, { playerOpen = true },
                        Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                    BottomNavigation(state.section, state.jobs.count { !it.stage.finished }, go)
                }
            }
        }
    }

    if (detail != null) {
        val close = { detailJson = null }
        ModalBottomSheet(
            onDismissRequest = close, containerColor = colors.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            if (detail.local) FileOptions(
                detail, onConvert = { close(); dispatch(Action.UseInput(detail)) },
                onShare = { close(); share(detail) }, onDelete = { close(); deleting = detail },
            )
            else DownloadContent(detail, state.jobs, dispatch, openUrl, close)
        }
    }
    if (playerOpen && playing.track != null) {
        ModalBottomSheet(
            { playerOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
        ) { PlayerSheet(playing, position, dispatch, showOptions, { playerOpen = false }) }
    }
    if (about) {
        ModalBottomSheet(
            { about = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
        ) { AboutContent(openUrl) }
    }
    deleting?.let { track ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("从设备删除？") },
            text = { Text("将从 Music/TideTune 删除「${track.title}」。此操作无法撤销。") },
            confirmButton = {
                TextButton({ deleting = null; dispatch(Action.Delete(track)) }) { Text("删除", color = colors.error) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun BottomNavigation(
    section: Section, activeTasks: Int, navigate: (Section) -> Unit, modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.outlineVariant, thickness = .65.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            for (entry in Section.entries) {
                val selected = section == entry
                val ink = if (selected) colors.primary else colors.onSurfaceVariant
                Column(
                    Modifier.weight(1f).clip(CircleShape)
                        .selectable(selected, role = Role.Tab, onClick = { navigate(entry) })
                        .padding(vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (selected) Box(Modifier.size(50.dp, 30.dp).background(colors.primaryContainer, CircleShape))
                        else Spacer(Modifier.size(50.dp, 30.dp))
                        Glyph(entry.icon, tint = ink, size = 22.dp)
                        if (entry == Section.TASKS && activeTasks > 0) {
                            Badge(Modifier.align(Alignment.TopEnd)) { Text(activeTasks.toString()) }
                        }
                    }
                    Text(entry.title, fontSize = 12.sp, lineHeight = 16.sp, color = ink,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun AboutContent(openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Column(Modifier.padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Brand()
            Text("搜索与下载", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                "维基共享资源提供公有领域和 CC0 录音。互联网档案馆和 OpenGameArt 提供 CC0 原文件，Openverse 仅提供 Freesound 的 CC0 MP3 预览版。美国国会图书馆的历史录音在美国属于公有领域。请核对来源页与所在地适用的授权条件。",
                fontSize = 14.sp, lineHeight = 22.sp, color = colors.onSurfaceVariant,
            )
            Text("music-lib 与 Cookie", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                "平台搜索只展示曲目信息，点曲目可前往官网。Cookie 可选，在本机加密保存，仅发送至所选平台的搜索接口。可在「音源」的 music-lib 页面替换或清除。",
                fontSize = 14.sp, lineHeight = 22.sp, color = colors.onSurfaceVariant,
            )
            Text("本地处理", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                "国会图书馆和 OpenGameArt 使用离线目录，其他音源会将关键词发往所选服务。搜索记录保存在本机，可随时清空。转码在设备上完成，不上传文件。单个输入文件上限为 1 GB。",
                fontSize = 14.sp, lineHeight = 22.sp, color = colors.onSurfaceVariant,
            )
            HorizontalDivider(color = colors.outlineVariant)
        }
        MenuLine(R.drawable.ic_external_link, "项目主页", { openUrl("https://github.com/wuyhong715/TideTune") })
        MenuLine(R.drawable.ic_external_link, "music-lib 搜索组件源码", {
            openUrl("https://github.com/wuyhong715/TideTune/tree/main/musiclib")
        })
        MenuLine(R.drawable.ic_external_link, "开源组件与许可", {
            openUrl("https://github.com/wuyhong715/TideTune/blob/main/NOTICE.md")
        })
    }
}
