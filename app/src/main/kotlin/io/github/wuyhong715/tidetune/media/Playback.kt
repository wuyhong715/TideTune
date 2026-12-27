package io.github.wuyhong715.tidetune.media

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.wuyhong715.tidetune.engine.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PlayMode { ORDER, ONE, SHUFFLE }

data class Playing(
    val track: Track? = null,
    val active: Boolean = false,
    val buffering: Boolean = false,
    val duration: Long = 0L,
    val mode: PlayMode = PlayMode.ORDER,
    val hasMore: Boolean = false,
)

/** UI-side controller. Service ownership keeps playback alive across activity recreation. */
class Playback(
    private val context: Context,
    private val scope: CoroutineScope,
    private val message: (String) -> Unit,
) : Player.Listener {
    private val playing = MutableStateFlow(Playing())
    val state = playing.asStateFlow()
    private val elapsed = MutableStateFlow(0L)
    val position = elapsed.asStateFlow()
    private var ticker: Job? = null
    private var controller: MediaController? = null
    private var pending: Pair<List<Track>, Int>? = null
    private var unavailable = false
    private val future = MediaController.Builder(
        context, SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).buildAsync()

    init {
        future.addListener({
            runCatching { future.get() }.onSuccess { player ->
                controller = player
                player.addListener(this)
                refresh(player)
                pending?.let { (list, index) -> start(list, index) }
                pending = null
            }.onFailure {
                unavailable = true
                if (pending != null) message("播放服务暂不可用，请重新打开应用")
            }
        }, context.mainExecutor)
    }

    fun start(tracks: List<Track>, index: Int = 0) {
        if (index !in tracks.indices) return
        val player = controller
        if (player == null) {
            if (unavailable) message("无法连接播放服务") else pending = tracks to index
            return
        }
        // Keep binder transactions and the active queue small even after many search pages.
        val from = (index - 20).coerceAtLeast(0)
        val list = tracks.drop(from).take(80)
        player.setMediaItems(list.map(::mediaItem), index - from, 0L)
        player.prepare()
        player.play()
    }

    fun toggle() {
        val player = controller ?: return
        if (playing.value.active) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun previous() {
        controller?.let { player ->
            if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
            else player.seekTo(player.mediaItemCount - 1, 0L)
            player.play()
        }
    }

    fun next() {
        controller?.let { player ->
            if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(0, 0L)
            player.play()
        }
    }

    fun seek(to: Long) {
        elapsed.value = to
        controller?.seekTo(to)
    }

    fun cycleMode() {
        val player = controller ?: return
        when (playing.value.mode) {
            PlayMode.ORDER -> player.repeatMode = Player.REPEAT_MODE_ONE
            PlayMode.ONE -> {
                player.repeatMode = Player.REPEAT_MODE_OFF
                player.shuffleModeEnabled = true
            }
            PlayMode.SHUFFLE -> player.shuffleModeEnabled = false
        }
    }

    fun remove(track: Track) {
        val player = controller ?: return
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == track.id) player.removeMediaItem(i)
        }
    }

    fun stop() {
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        refresh(player)
    }

    private fun refresh(player: Player) {
        val item = player.currentMediaItem
        val track = item?.mediaMetadata?.extras?.getString("track")?.let {
            runCatching { Track.decode(it) }.getOrNull()
        }
        val mode = when {
            player.shuffleModeEnabled -> PlayMode.SHUFFLE
            player.repeatMode == Player.REPEAT_MODE_ONE -> PlayMode.ONE
            else -> PlayMode.ORDER
        }
        playing.value = Playing(
            track = track,
            active = player.playWhenReady && player.playbackState !in listOf(Player.STATE_IDLE, Player.STATE_ENDED),
            buffering = player.playbackState == Player.STATE_BUFFERING,
            duration = player.duration.takeIf { it > 0L } ?: track?.durationMs ?: 0L,
            mode = mode,
            hasMore = player.mediaItemCount > 1,
        )
        elapsed.value = player.currentPosition.coerceAtLeast(0)
        if (!player.isPlaying) ticker?.cancel()
        else if (ticker?.isActive != true) ticker = scope.launch {
            while (isActive) {
                if (elapsed.subscriptionCount.value > 0) elapsed.value = player.currentPosition.coerceAtLeast(0)
                delay(500)
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        message(when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "文件已移动或删除"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "播放连接失败，请检查网络"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "曲目链接暂不可用，请尝试其他录音"
            else -> "无法播放此音频，可尝试转码为 MP3"
        })
    }

    private fun mediaItem(track: Track): MediaItem {
        val extras = Bundle().apply { putString("track", track.encode()) }
        val artwork = android.net.Uri.parse("android.resource://${context.packageName}/drawable/cover_${track.art}")
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { "未知艺术家" })
            .setArtworkUri(artwork)
            .setExtras(extras)
            .build()
        return MediaItem.Builder().setMediaId(track.id).setUri(track.uri).setMediaMetadata(metadata).build()
    }

    fun release() {
        pending = null
        ticker?.cancel()
        controller?.removeListener(this)
        MediaController.releaseFuture(future)
    }
}
