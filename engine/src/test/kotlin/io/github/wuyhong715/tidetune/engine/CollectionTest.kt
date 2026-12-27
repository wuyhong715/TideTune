package io.github.wuyhong715.tidetune.engine

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CollectionTest {
    @Test fun collectionHasDistinctPlayableEntriesWithOriginAndLicense() {
        val data = JSONArray(File("../app/src/main/assets/collection.json").readText())
        val selection = (0 until data.length()).map { Track.decode(data.getJSONObject(it).toString()) }
        assertTrue(selection.size >= 5)
        assertEquals(selection.size, selection.map { it.id }.distinct().size)
        assertTrue(selection.all { it.source == Source.COMMONS && it.bytes > 0 && it.durationMs > 0 })
        assertTrue(selection.first().matches("月光"))
    }
}
