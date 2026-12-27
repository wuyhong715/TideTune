package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import okhttp3.Request
import java.io.File

/** Opt-in check of real upstream contracts. It requests only metadata and HTTP headers. */
object CatalogProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val client = musicHttpClient()
        val catalog = Catalog(client) { name -> File("../app/src/main/assets/catalogs", name).inputStream() }
        val query = args.joinToString(" ").ifBlank { "钢琴" }
        try {
            runBlocking {
                val errors = mutableListOf<String>()
                for (source in Source.entries.filterNot { it == Source.DEVICE }) {
                    try {
                        val page = catalog.search(source, query)
                        val first = page.tracks.firstOrNull() ?: error("No eligible results")
                        val head = Request.Builder().url(first.uri).head().build()
                        client.newCall(head).execute().use { response ->
                            check(response.isSuccessful) { "HEAD HTTP ${response.code}" }
                            val type = response.header("Content-Type").orEmpty().substringBefore(';')
                            check(response.hasAudioType(source)) { "Unexpected response type: $type" }
                            val bytes = response.header("Content-Length")?.toLongOrNull()
                            check(first.bytes <= 0 || bytes == null || bytes == first.bytes) { "File size changed" }
                            println("$source · ${page.tracks.size} results · ${first.rights} · ${response.code} $type")
                        }
                    } catch (e: Exception) {
                        errors += "$source: ${e.message}"
                    }
                }
                check(errors.isEmpty()) { errors.joinToString() }
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
