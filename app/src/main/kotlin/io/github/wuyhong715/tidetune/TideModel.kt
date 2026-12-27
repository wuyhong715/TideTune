package io.github.wuyhong715.tidetune

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.wuyhong715.tidetune.engine.CatalogException
import io.github.wuyhong715.tidetune.engine.InvalidAudio
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.PlatformCookie
import io.github.wuyhong715.tidetune.engine.PlatformSong
import io.github.wuyhong715.tidetune.engine.SearchSource
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.media.Playback
import io.github.wuyhong715.tidetune.work.QueueItem
import io.github.wuyhong715.tidetune.work.Stage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

enum class Section(val title: String, val icon: Int) {
    DISCOVER("发现", R.drawable.ic_compass),
    LIBRARY("曲库", R.drawable.ic_library_big),
    CONVERT("转码", R.drawable.ic_audio_lines),
    TASKS("任务", R.drawable.ic_list_checks),
}

data class SearchState(
    val text: String = "",
    val submitted: String = "",
    val source: SearchSource = Source.COMMONS,
    val results: List<Track> = emptyList(),
    val songs: List<PlatformSong> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val next: Int? = null,
    val history: List<String> = emptyList(),
)

data class TideState(
    val featured: List<Track>,
    val section: Section = Section.DISCOVER,
    val search: SearchState = SearchState(),
    val configuredPlatforms: Set<MusicPlatform> = emptySet(),
    val files: List<Track> = emptyList(),
    val input: Track? = null,
    val readingFile: Boolean = false,
    val jobs: List<QueueItem> = emptyList(),
)

sealed interface Action {
    data class Navigate(val section: Section) : Action
    data class Edit(val text: String) : Action
    data class Search(val text: String, val source: SearchSource? = null) : Action
    data class SelectSource(val source: SearchSource) : Action
    data object More : Action
    data object ClearSearch : Action
    data object ClearHistory : Action
    data class Play(val tracks: List<Track>, val index: Int = 0) : Action
    data object Toggle : Action
    data object Next : Action
    data object Previous : Action
    data class Seek(val toMs: Long) : Action
    data object Mode : Action
    data object Stop : Action
    data class Add(val transfer: Transfer) : Action
    data class Cancel(val id: UUID) : Action
    data object ClearFinished : Action
    data class UseInput(val track: Track?) : Action
    data class Delete(val track: Track) : Action
    data object Refresh : Action
}

class TideModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TideApplication
    private val prefs = application.getSharedPreferences("search", Context.MODE_PRIVATE)
    private val notifications = Channel<String>(Channel.BUFFERED)
    val messages = notifications.receiveAsFlow()
    private val _state = MutableStateFlow(
        TideState(featured = app.selection, search = SearchState(history = loadHistory())),
    )
    val state = _state.asStateFlow()
    private val playback = Playback(app, viewModelScope, ::message)
    val playing = playback.state
    val position = playback.position
    private var searchJob: Job? = null
    private var refreshJob: Job? = null

    init {
        refreshLibrary()
        viewModelScope.launch {
            val configured = withContext(Dispatchers.IO) { app.cookies.configured() }
            _state.update { it.copy(configuredPlatforms = configured) }
        }
        viewModelScope.launch {
            app.queue.items.collect { items ->
                val previous = state.value.jobs
                _state.update { it.copy(jobs = items) }
                if (items.any { item ->
                        item.stage == Stage.DONE && previous.none { it.id == item.id && it.stage == Stage.DONE }
                    }
                ) refreshLibrary()
            }
        }
    }

    fun dispatch(action: Action) {
        when (action) {
            is Action.Navigate -> {
                if (action.section == Section.LIBRARY) refreshLibrary()
                _state.update { it.copy(section = action.section) }
            }
            is Action.Edit -> edit(action.text)
            is Action.Search -> search(action.text, action.source ?: state.value.search.source)
            is Action.SelectSource -> {
                require(action.source != Source.DEVICE)
                searchJob?.cancel()
                setSearch { SearchState(text = it.text, source = action.source, history = it.history) }
            }
            Action.ClearSearch -> edit("")
            Action.ClearHistory -> {
                prefs.edit().remove("history").apply()
                setSearch { it.copy(history = emptyList()) }
            }
            Action.More -> with(state.value.search) {
                if (!loading && next != null) search(submitted, source, next)
            }
            is Action.Play -> playback.start(action.tracks, action.index)
            Action.Toggle -> playback.toggle()
            Action.Previous -> playback.previous()
            Action.Next -> playback.next()
            Action.Mode -> playback.cycleMode()
            is Action.Seek -> playback.seek(action.toMs)
            Action.Stop -> playback.stop()
            is Action.Add -> enqueue(action.transfer)
            is Action.Cancel -> app.queue.cancel(action.id)
            Action.ClearFinished -> viewModelScope.launch {
                app.queue.clearFinished(state.value.jobs, state.value.input)
            }
            is Action.UseInput -> useInput(action.track)
            is Action.Delete -> deleteFile(action.track)
            Action.Refresh -> refreshLibrary()
        }
    }

    fun message(value: String) {
        notifications.trySend(value)
    }

    private fun setSearch(reduce: (SearchState) -> SearchState) {
        _state.update { it.copy(search = reduce(it.search)) }
    }

    private fun edit(text: String) {
        searchJob?.cancel()
        setSearch { SearchState(text = text.take(120), source = it.source, history = it.history) }
    }

    // Keep secrets out of UI state, action traces, history and the work queue.
    suspend fun changeCookie(platform: MusicPlatform, value: PlatformCookie?): Boolean = viewModelScope.async {
        try {
            val configured = withContext(Dispatchers.IO) {
                app.cookies.update(platform, value)
                app.cookies.configured()
            }
            _state.update { it.copy(configuredPlatforms = configured) }
            val current = state.value.search
            if (current.source == platform && current.submitted.isNotBlank()) search(current.submitted, platform)
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        }
    }.await()

    private fun search(raw: String, source: SearchSource, cursor: Int = 0) {
        val query = raw.trim().take(120)
        if (query.isBlank()) return
        searchJob?.cancel()
        val previous = state.value.search
        val immediate = if (cursor > 0) previous.results else state.value.featured.filter {
            it.source == source && it.matches(query)
        }
        val history = (listOf(query) + previous.history).distinctBy { it.lowercase() }.take(8)
        prefs.edit().putString("history", JSONArray(history).toString()).apply()
        setSearch { SearchState(query, query, source, immediate, loading = true, history = history) }
        searchJob = viewModelScope.launch {
            try {
                when (source) {
                    is MusicPlatform -> {
                        val songs = app.musicLib.search(source, query)
                        setSearch { it.copy(loading = false, songs = songs) }
                    }
                    is Source -> {
                        val page = app.catalog.search(source, query, cursor)
                        setSearch { current ->
                            current.copy(
                                loading = false, results = (immediate + page.tracks).distinctBy { it.id },
                                next = page.next?.takeIf { it > cursor },
                            )
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                val reason = (failure as? CatalogException)?.message ?: "连接曲库失败，请检查网络后重试"
                setSearch { it.copy(loading = false, error = reason, next = cursor.takeIf { it > 0 }) }
            }
        }
    }

    private fun loadHistory() = runCatching {
        val array = JSONArray(prefs.getString("history", "[]")!!)
        List(array.length()) { array.getString(it) }
    }.getOrDefault(emptyList())

    private fun enqueue(transfer: Transfer) {
        viewModelScope.launch {
            try {
                if (app.queue.enqueue(transfer)) {
                    message("已加入任务 · ${transfer.export.description}")
                } else message("相同任务已在队列中")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("无法添加任务，请稍后重试")
            }
        }
    }

    private fun refreshLibrary() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            try {
                val files = app.library.list()
                _state.update { it.copy(files = files) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("无法读取本地曲库，请稍后刷新")
            }
        }
    }

    fun openDocument(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(readingFile = true) }
            try {
                useInput(app.library.inspectDocument(uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidAudio) {
                message(e.message ?: "不支持此文件")
            } catch (_: Exception) {
                message("无法读取音频，请选择可访问的本地文件")
            } finally {
                _state.update { it.copy(readingFile = false) }
            }
        }
    }

    private fun useInput(track: Track?) {
        val old = state.value.input
        if (old != null && old.uri != track?.uri && state.value.jobs.none { it.transfer.track.uri == old.uri }) {
            app.library.releaseDocument(Uri.parse(old.uri))
        }
        _state.update { it.copy(input = track, section = Section.CONVERT) }
    }

    private fun deleteFile(track: Track) {
        if (state.value.jobs.any { !it.stage.finished && it.transfer.track.uri == track.uri }) {
            message("该文件正在转码，结束任务后可删除")
            return
        }
        viewModelScope.launch {
            try {
                app.library.delete(track)
                playback.remove(track)
                _state.update { it.copy(input = it.input?.takeUnless { item -> item.uri == track.uri }) }
                message("已从设备删除")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("无法删除该文件，可能已移动或删除")
            } finally {
                refreshLibrary()
            }
        }
    }

    override fun onCleared() {
        playback.release()
        super.onCleared()
    }
}
