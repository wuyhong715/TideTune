package io.github.wuyhong715.tidetune

import android.app.Application
import io.github.wuyhong715.tidetune.data.CookieVault
import io.github.wuyhong715.tidetune.data.MusicLibrary
import io.github.wuyhong715.tidetune.engine.Catalog
import io.github.wuyhong715.tidetune.engine.Downloader
import io.github.wuyhong715.tidetune.engine.MusicLibCatalog
import io.github.wuyhong715.tidetune.engine.Track
import io.github.wuyhong715.tidetune.engine.musicHttpClient
import io.github.wuyhong715.tidetune.work.TransferQueue
import org.json.JSONArray
import java.io.File

open class TideApplication : Application() {
    open val http by lazy { musicHttpClient() }
    internal val cookies by lazy { CookieVault(this) }
    val musicLib by lazy {
        MusicLibCatalog(File(applicationInfo.nativeLibraryDir, "libmusiclib.so"), http, cookies::read)
    }
    val catalog by lazy { Catalog(http) { file -> assets.open("catalogs/$file") } }
    val library by lazy { MusicLibrary(this) }
    val queue by lazy { TransferQueue(this) }
    val downloader by lazy { Downloader(http) }
    val selection by lazy {
        val data = assets.open("collection.json").bufferedReader().use { JSONArray(it.readText()) }
        (0 until data.length()).map { Track.decode(data.getJSONObject(it).toString()) }
    }
}
