package io.github.wuyhong715.tidetune

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.wuyhong715.tidetune.engine.AudioFormat
import io.github.wuyhong715.tidetune.engine.Rights
import io.github.wuyhong715.tidetune.engine.Source
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.media.Playing
import io.github.wuyhong715.tidetune.ui.TideScreen
import io.github.wuyhong715.tidetune.ui.TideTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun submitChangeSourceAndRequestTheDisplayedPreview() {
        val preview = Track(
            id = "openverse:fixture", title = "预览测试", artist = "TideTune",
            uri = "https://cdn.freesound.org/previews/1/fixture.mp3", ext = "mp3",
            source = Source.OPENVERSE, rights = Rights.CC0,
            page = "https://freesound.org/people/fixture/sounds/1", durationMs = 75_000,
        )
        val featured = testApp.selection
        var state by mutableStateOf(TideState(featured))
        var lastAction: Action? = null
        compose.setContent {
            TideTheme(dark = true) {
                TideScreen(
                    state = state, playing = Playing(), position = 0,
                    pickFile = {}, openUrl = {}, share = {},
                    dispatch = { event ->
                        lastAction = event
                        when (event) {
                            is Action.Edit -> state = state.copy(search = SearchState(text = event.text))
                            is Action.Search -> {
                                val source = event.source ?: Source.COMMONS
                                val tracks = if (source == Source.OPENVERSE) listOf(preview) else featured.take(3)
                                state = state.copy(search = SearchState(event.text, event.text, source, results = tracks))
                            }
                            else -> Unit
                        }
                    },
                )
            }
        }
        compose.onNodeWithContentDescription("搜索音乐").performTextInput("钢琴")
        compose.onNodeWithContentDescription("提交搜索").performClick()
        compose.runOnIdle { assertEquals(Action.Search("钢琴"), lastAction) }
        compose.onNodeWithText("维基共享资源").assertIsSelected()
        compose.onNodeWithText("Openverse").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(Action.Search("钢琴", Source.OPENVERSE), lastAction) }
        compose.onNodeWithContentDescription("下载，预览测试").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("下载预览版").isDisplayed() }
        compose.onNodeWithText("下载原文件").assertDoesNotExist()
        compose.onNodeWithText("下载预览版").performClick()
        compose.runOnIdle {
            val request = (lastAction as Action.Add).transfer
            assertEquals(preview, request.track)
            assertEquals(AudioFormat.ORIGINAL, request.export.format)
        }
    }
}
