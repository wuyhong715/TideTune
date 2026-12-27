package io.github.wuyhong715.tidetune

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Export
import io.github.wuyhong715.tidetune.engine.Transfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TideFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun homeSearchAndFormatSelection() {
        compose.onNodeWithText("月光奏鸣曲").assertIsDisplayed()
        screenshot("01-discover")
        compose.onNodeWithContentDescription("搜索音乐").performTextInput("钢琴")
        compose.onNodeWithContentDescription("提交搜索").assertIsEnabled()
        compose.onNodeWithContentDescription("清空搜索").performClick()
        compose.onNodeWithContentDescription("下载，月光奏鸣曲").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("保存音乐").isDisplayed() }
        compose.onNodeWithText("保存音乐").assertIsDisplayed()
        compose.onNodeWithText("MP3").performClick().assertIsSelected()
        compose.onNodeWithText("320").performClick().assertIsSelected()
        compose.onNodeWithText("下载并转为 MP3").performScrollTo().assertIsEnabled()
        screenshot("02-download")
    }

    @Test fun conversionRequiresInputAndHidesBitratesForLosslessFormats() {
        compose.onNodeWithText("转码").performClick()
        compose.onNodeWithText("选择音频文件").assertIsDisplayed()
        compose.onNodeWithText("开始转码").assertIsNotEnabled()
        compose.onNodeWithText("192").assertIsSelected()
        screenshot("03-convert")
        compose.onNodeWithText("FLAC").performClick().assertIsSelected()
        compose.onNodeWithText("比特率").assertDoesNotExist()
        compose.onNodeWithText("任务").performClick()
        compose.onNodeWithText("暂无任务").assertExists()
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
            compose.onNodeWithText(local.title).performClick()
            compose.waitUntil(25_000) {
                model.playing.value.track?.id == local.id && model.playing.value.active && model.position.value > 0
            }
            compose.onNodeWithContentDescription("暂停").performClick()
            compose.waitUntil(8_000) { !model.playing.value.active }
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
