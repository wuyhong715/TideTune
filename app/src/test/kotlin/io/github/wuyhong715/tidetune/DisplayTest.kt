package io.github.wuyhong715.tidetune

import io.github.wuyhong715.tidetune.ui.byteText
import io.github.wuyhong715.tidetune.ui.timeText
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTest {
    @Test fun showsMinutesAndHours() {
        assertEquals("0:00", timeText(-1))
        assertEquals("3:05", timeText(185_200))
        assertEquals("1:03:05", timeText(3_785_500))
    }

    @Test fun doesNotInventASizeWhenUnknown() {
        assertEquals("", byteText(0))
        assertEquals("1 KB", byteText(10))
        assertEquals("2.5 MB", byteText(2_621_440))
    }
}
