package io.github.wuyhong715.tidetune

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.view.Choreographer
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Export
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Transfer
import io.github.wuyhong715.tidetune.work.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TideFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun waitForInteractiveActivity() {
        compose.waitUntil(15_000) { compose.runOnUiThread { compose.activity.hasWindowFocus() } }
    }

    private fun waitForKeyboardHidden() {
        compose.waitUntil(10_000) {
            compose.runOnUiThread {
                val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                insets?.isVisible(WindowInsetsCompat.Type.ime()) == false
            }
        }
    }

    @Test fun gameMirrorFallbackPlaysAndSavesTheVerifiedRecording() {
        val app = testApp
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        val content = silence(6)
        val track = testTrack(6).copy(
            id = "game:" + content.toByteString().sha256().hex(),
            source = Source.GAME, uri = fixtureMirror, page = "https://opengameart.org/content/fixture",
        )
        val file = File(app.cacheDir, "mirror-fallback.wav")
        try {
            compose.runOnUiThread { model.dispatch(Action.Play(listOf(track))) }
            compose.waitUntil(20_000) {
                model.playing.value.track?.id == track.id && model.playing.value.active && model.position.value > 0
            }
            runBlocking(Dispatchers.IO) { app.downloader.fetch(track, file) { _, _ -> } }
            assertTrue(content.contentEquals(file.readBytes()))
        } finally {
            compose.runOnUiThread { model.dispatch(Action.Stop) }
            compose.waitUntil(5_000) { model.playing.value.track == null }
            file.delete()
        }
    }

    @Test fun selectAndSwitchNewSourcesWithoutRetypingTheQuery() {
        val app = testApp
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        fun openSources() {
            compose.onNodeWithText("音源").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("选择搜索音源").isDisplayed() }
            compose.waitForIdle()
        }
        fun waitFor(source: Source) {
            compose.waitUntil(15_000) {
                val search = model.state.value.search
                search.source == source && !search.loading && search.submitted == "钢琴"
            }
            val search = model.state.value.search
            assertEquals(null, search.error)
            assertTrue(search.results.isNotEmpty())
            assertTrue(search.results.all { it.source == source })
            val title = search.results.first().title
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText(title)[0].isDisplayed()
            }
        }
        try {
            openSources()
            screenshot("04-sources")
            compose.onNodeWithText("国会图书馆").performScrollTo().performClick()
            compose.onNodeWithText("在国会图书馆中搜索").assertIsDisplayed()
            compose.onNodeWithText("钢琴").performClick()
            waitFor(Source.JUKEBOX)
            assertEquals(20, model.state.value.search.results.size)
            compose.onNodeWithText("国会图书馆").assertIsSelected()
            openSources()
            compose.onNodeWithText("CC0 游戏配乐 · GitHub 镜像 · 离线检索").performScrollTo().performClick()
            waitFor(Source.GAME)
            compose.onNodeWithText("OpenGameArt").assertIsSelected()
            screenshot("05-game")
            openSources()
            compose.onNodeWithText("Internet Archive · CC0 专辑与录音原文件").performScrollTo().performClick()
            waitFor(Source.ARCHIVE)
            val archive = model.state.value.search.results.single()
            compose.onNodeWithText("档案静音").assertIsDisplayed().performClick()
            compose.waitUntil(20_000) { model.playing.value.active && model.position.value > 0 }
            compose.runOnUiThread { model.dispatch(Action.Stop) }
            val target = File(app.cacheDir, "fixture-archive.wav")
            try {
                runBlocking(Dispatchers.IO) { app.downloader.fetch(archive, target) { _, _ -> } }
                assertTrue(silence(6).contentEquals(target.readBytes()))
            } finally {
                target.delete()
            }
        } finally {
            compose.runOnUiThread {
                model.dispatch(Action.Stop)
                model.dispatch(Action.ClearHistory)
            }
        }
    }

    @Test fun homeSearchAndFormatSelection() {
        compose.onNodeWithText("月光奏鸣曲").assertIsDisplayed()
        screenshot("01-discover")
        compose.onNodeWithContentDescription("搜索音乐").performTextInput("钢琴")
        compose.onNodeWithContentDescription("提交搜索").assertIsEnabled()
        compose.onNodeWithContentDescription("清空搜索").performClick()
        waitForKeyboardHidden()
        val download = compose.onNodeWithContentDescription("下载，月光奏鸣曲")
        try {
            download.assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("保存音乐").isDisplayed() }
        } catch (failure: Throwable) {
            screenshot("download-error")
            compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { i ->
                Log.e("TideTest", compose.onAllNodes(isRoot())[i].printToString(maxDepth = 5).take(3600))
            }
            throw failure
        }
        compose.onNodeWithText("保存音乐").assertIsDisplayed()
        compose.onNodeWithText("采样率").assertDoesNotExist()
        compose.onNodeWithText("MP3").performClick().assertIsSelected()
        compose.onNodeWithText("320").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("44.1").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("下载并转为 MP3").performScrollTo().assertIsDisplayed().assertIsEnabled()
        screenshot("02-download")
    }

    @Test fun configureSearchSwitchAndClearMusicLibCookie() {
        val app = testApp as FixtureApplication
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        val platform = MusicPlatform.NETEASE
        fun awaitPlatform(expected: MusicPlatform, usesCookie: Boolean) {
            compose.waitUntil(15_000) {
                val state = model.state.value.search
                state.source == expected && state.submitted == "钢琴" && !state.loading
            }
            val state = model.state.value.search
            assertEquals(null, state.error)
            assertTrue(state.results.isEmpty() && state.songs.isNotEmpty())
            assertEquals(expected, app.lastPlatform)
            assertEquals(usesCookie, app.receivedTestCookie)
            assertTrue(!state.toString().contains("fixture="))
        }
        try {
            compose.onNodeWithText("音源").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("music-lib").isDisplayed() }
            compose.onNodeWithText("music-lib").performClick().assertIsSelected()
            compose.onNodeWithContentDescription("设置网易云音乐 Cookie").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("网易云音乐 Cookie").isDisplayed() }
            compose.onNodeWithText("interface3.music.163.com").assertIsDisplayed()
            compose.onNodeWithText("保存").assertIsNotEnabled()
            val field = compose.onNodeWithContentDescription("Cookie 输入框")
            field.performTextInput("invalid")
            compose.onNodeWithText("保存").performClick()
            compose.onNodeWithText("请输入单行", substring = true).assertExists()
            field.performTextReplacement("fixture=netease")
            compose.onNodeWithText("保存").performClick()
            compose.waitUntil(15_000) { compose.onNodeWithContentDescription("修改网易云音乐 Cookie").isDisplayed() }
            compose.onNodeWithContentDescription("设置QQ 音乐 Cookie").assertExists()
            waitForKeyboardHidden()
            screenshot("07-musiclib")
            compose.onNodeWithText("网易云音乐").performClick()
            compose.onNodeWithText("在网易云音乐中搜索").assertIsDisplayed()
            compose.onNodeWithText("钢琴").performClick()
            awaitPlatform(platform, true)
            compose.waitUntil(10_000) { compose.onNodeWithText("山间晨雾").isDisplayed() }
            compose.onNodeWithContentDescription("在官网打开，山间晨雾").assertIsDisplayed()
            compose.onNodeWithContentDescription("下载，山间晨雾").assertDoesNotExist()
            screenshot("08-platform-results")
            compose.onNodeWithText("QQ 音乐").performClick()
            awaitPlatform(MusicPlatform.QQ, false)
            compose.onNodeWithText("网易云音乐").performClick()
            awaitPlatform(platform, true)
            compose.onNodeWithContentDescription("修改网易云音乐 Cookie").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("清除 Cookie").isDisplayed() }
            compose.onNodeWithText("替换").assertIsNotEnabled()
            compose.onNodeWithText("清除 Cookie").performClick()
            compose.onNodeWithText("确认清除").performClick()
            compose.waitUntil(15_000) { model.state.value.configuredPlatforms.isEmpty() }
            awaitPlatform(platform, false)
            assertEquals(null, app.cookies.read(platform))
            compose.onNodeWithContentDescription("设置网易云音乐 Cookie").assertExists()
        } finally {
            app.cookies.update(platform, null)
            compose.runOnUiThread { model.dispatch(Action.ClearHistory) }
        }
    }

    @Test fun conversionRequiresInputAndHidesBitratesForLosslessFormats() {
        compose.onNodeWithText("转码").performClick()
        compose.onNodeWithText("选择音频文件").assertIsDisplayed()
        compose.onNodeWithText("开始转码").assertIsNotEnabled()
        compose.onNodeWithText("192").assertIsSelected()
        compose.onNodeWithText("自动").assertIsSelected()
        screenshot("03-convert")
        compose.onNodeWithText("FLAC").performClick().assertIsSelected()
        compose.onNodeWithText("比特率").assertDoesNotExist()
        compose.onNodeWithText("192").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("M4A").performScrollTo().performClick()
        compose.onNodeWithText("自动").assertIsSelected()
        compose.onNodeWithContentDescription("96 kHz").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("MP3").performScrollTo().performClick()
        compose.onNodeWithText("自动").assertIsSelected()
        compose.onNodeWithText("Opus").performScrollTo().performClick()
        compose.onNodeWithText("固定 48 kHz").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("自动").assertDoesNotExist()
        compose.onNodeWithText("任务").performClick()
        compose.onNodeWithText("暂无任务").assertExists()
    }

    private fun grantNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                testApp.packageName, Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    @Test fun localWavToHighRateFlacThroughTheConverter() {
        grantNotifications()
        val app = testApp
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        val local = runBlocking(Dispatchers.IO) {
            val wav = File(app.cacheDir, "rate-source.wav").apply { writeBytes(silence(3)) }
            try {
                val task = Transfer(testTrack(3).copy(title = "本地静音样本"), Export(AudioFormat.ORIGINAL))
                val uri = app.library.publish(task, wav) { _, _ -> }
                app.library.list().first { it.uri == uri.toString() }
            } finally {
                wav.delete()
            }
        }
        try {
            compose.onNodeWithText("转码").performClick()
            compose.onNodeWithText("从本地曲库选择").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText(local.title).isDisplayed() }
            compose.onNodeWithText(local.title).performClick()
            compose.waitUntil(10_000) { model.state.value.input?.uri == local.uri }
            compose.onNodeWithText("44.1 kHz", substring = true).assertIsDisplayed()
            compose.onNodeWithText("FLAC").performClick()
            compose.onNodeWithContentDescription("96 kHz").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("开始转码").performScrollTo().assertIsEnabled()
            screenshot("06-sample-rates")
            compose.onNodeWithText("开始转码").performClick()
            compose.waitUntil(90_000) {
                model.state.value.jobs.any { it.transfer.track.id == local.id && it.stage.finished }
            }
            val item = model.state.value.jobs.single { it.transfer.track.id == local.id }
            assertEquals(item.error.orEmpty(), Stage.DONE, item.stage)
            assertEquals(Export(AudioFormat.FLAC, sampleRateHz = 96_000), item.transfer.export)
            compose.waitUntil(10_000) { model.state.value.files.any { it.uri == item.output } }
            val converted = model.state.value.files.single { it.uri == item.output }
            assertEquals("flac", converted.ext)
            assertEquals(96_000, converted.sampleRateHz)
            val original = app.contentResolver.openInputStream(Uri.parse(local.uri))!!.use { it.readBytes() }
            assertTrue(silence(3).contentEquals(original))
        } finally {
            runBlocking(Dispatchers.IO) {
                val own = model.state.value.jobs.filter { it.transfer.track.id == local.id }
                own.filterNot { it.stage.finished }.forEach { app.queue.cancel(it.id) }
                app.queue.clearFinished(own, null)
                val uris = own.mapNotNull { it.output } + local.uri
                app.library.list().filter { it.uri in uris }.forEach { app.library.delete(it) }
            }
        }
    }

    @Test fun searchDownloadTranscodeAndFindInLibrary() {
        val app = testApp
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        grantNotifications()
        val title = "静音样本"
        try {
            compose.onNodeWithContentDescription("搜索音乐").performTextInput(title)
            compose.onNodeWithContentDescription("提交搜索").performClick()
            compose.waitUntil(15_000) { !model.state.value.search.loading && model.state.value.search.results.isNotEmpty() }
            val result = model.state.value.search.results.single()
            assertEquals("commons:999", result.id)
            compose.onNodeWithContentDescription("下载，$title").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("保存音乐").isDisplayed() }
            compose.onNodeWithText("MP3").performClick()
            compose.onNodeWithText("192").assertIsSelected()
            compose.onNodeWithText("48").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("下载并转为 MP3").performScrollTo().performClick()
            compose.waitUntil(90_000) {
                model.state.value.jobs.any { it.transfer.track.id == result.id && it.stage.finished }
            }
            val item = model.state.value.jobs.single { it.transfer.track.id == result.id }
            assertEquals(item.error.orEmpty(), Stage.DONE, item.stage)
            compose.waitUntil(15_000) { model.state.value.files.any { it.uri == item.output } }
            val file = model.state.value.files.single { it.uri == item.output }
            assertEquals(title, file.title)
            assertEquals("mp3", file.ext)
            assertEquals(48_000, item.transfer.export.sampleRateHz)
            assertEquals(48_000, file.sampleRateHz)
            assertTrue(file.bytes > 0)
            val audio = MediaExtractor()
            try {
                audio.setDataSource(app, Uri.parse(file.uri), null)
                assertEquals("audio/mpeg", audio.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
                assertEquals(48_000, audio.getTrackFormat(0).getInteger(MediaFormat.KEY_SAMPLE_RATE))
            } finally {
                audio.release()
            }
            compose.onNodeWithText("任务").performClick()
            compose.onNodeWithText("已完成").assertIsDisplayed()
            compose.onNodeWithText("下载并转码 · MP3 · 192 kbps · 48 kHz").assertIsDisplayed()
            compose.onNodeWithText("清除已结束").performClick()
            compose.waitUntil(10_000) { model.state.value.jobs.none { it.id == item.id } }
            compose.onNodeWithText("曲库").performClick()
            compose.onNodeWithText(title).assertIsDisplayed()
            compose.onNodeWithText("MP3  ·  48 kHz", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("更多操作，$title").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("从设备删除").isDisplayed() }
            compose.onNodeWithText("从设备删除").performClick()
            compose.onNodeWithText("删除").performClick()
            compose.waitUntil(10_000) { model.state.value.files.none { it.uri == file.uri } }
        } finally {
            compose.runOnUiThread { model.dispatch(Action.ClearHistory) }
            runBlocking(Dispatchers.IO) {
                val own = model.state.value.jobs.filter { it.transfer.track.id == "commons:999" }
                own.filterNot { it.stage.finished }.forEach { app.queue.cancel(it.id) }
                app.queue.clearFinished(own, null)
                own.mapNotNull { it.output }.forEach { output ->
                    app.library.list().singleOrNull { it.uri == output }?.let { app.library.delete(it) }
                }
            }
        }
    }

    @Test fun localPlaybackAndLibraryActions() {
        val app = testApp
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[TideModel::class.java] }
        val local = runBlocking(Dispatchers.IO) {
            val source = File(app.cacheDir, "playback.wav").apply { writeBytes(silence(18)) }
            try {
                val uri = app.library.publish(
                    Transfer(testTrack(18), Export(AudioFormat.ORIGINAL)), source,
                ) { _, _ -> }
                app.library.list().first { it.uri == uri.toString() }
            } finally {
                source.delete()
            }
        }
        try {
            compose.onNodeWithText("曲库").performClick()
            compose.waitUntil(15_000) { model.state.value.files.any { it.uri == local.uri } }
            compose.onNodeWithContentDescription("搜索本地曲库").performTextInput("flac")
            compose.onNodeWithText("曲库中没有匹配的音频").assertExists()
            compose.onNodeWithContentDescription("清空搜索").performClick()
            waitForKeyboardHidden()
            compose.onNodeWithContentDescription("搜索本地曲库").performTextInput("wav")
            compose.onNodeWithText(local.title).performClick()
            try {
                waitForKeyboardHidden()
                compose.waitUntil(15_000) {
                    model.playing.value.track?.id == local.id && model.playing.value.active && model.position.value > 0 &&
                        compose.onNodeWithContentDescription("暂停").isDisplayed()
                }
            } catch (failure: Throwable) {
                screenshot("playback-control-error")
                Log.e("TideTest", compose.onRoot().printToString(maxDepth = 6).take(3800))
                throw failure
            }
            compose.onNodeWithContentDescription("搜索本地曲库").assertTextContains("wav")
            compose.onNodeWithContentDescription("暂停").assertIsDisplayed().performClick()
            compose.waitUntil(8_000) {
                !model.playing.value.active && compose.onNodeWithContentDescription("继续播放").isDisplayed()
            }
            compose.onNodeWithContentDescription("更多操作，${local.title}").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("转码为其他格式").isDisplayed() }
            compose.onNodeWithText("转码为其他格式").performClick()
            compose.onNodeWithText("开始转码").assertIsEnabled()
            assertTrue(model.state.value.input?.uri == local.uri)
            compose.runOnUiThread { model.dispatch(Action.Stop) }
            compose.waitUntil(5_000) { model.playing.value.track == null }
            compose.onNodeWithText("移除").performClick()
            compose.onNodeWithText("从本地曲库选择").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText(local.title).isDisplayed() }
            compose.onNodeWithText(local.title).performClick()
            compose.waitUntil(5_000) { model.state.value.input?.uri == local.uri }
        } finally {
            compose.runOnUiThread { model.dispatch(Action.Stop) }
            runBlocking(Dispatchers.IO) { app.library.delete(local) }
        }
    }

    /** Save actual emulator frames outside the test APK sandbox for the CI artifact. */
    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        // Compose can be idle before a newly opened dialog has reached SurfaceFlinger.
        instrumentation.uiAutomation.waitForIdle(250, 5_000)
        val frames = CountDownLatch(4)
        instrumentation.runOnMainSync {
            val choreographer = Choreographer.getInstance()
            choreographer.postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    frames.countDown()
                    if (frames.count > 0) choreographer.postFrameCallback(this)
                }
            })
        }
        check(frames.await(5, TimeUnit.SECONDS))
        val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val gallery = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TideTuneTests/")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = instrumentation.targetContext.contentResolver
        val uri = requireNotNull(resolver.insert(gallery, values))
        resolver.openOutputStream(uri)!!.use { out -> check(screen.compress(Bitmap.CompressFormat.PNG, 100, out)) }
        screen.recycle()
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }
}
