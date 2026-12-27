package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.runBlocking
import java.io.File

/** Opt-in availability report. Uses anonymous search metadata only. */
object MusicLibProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val tool = File(requireNotNull(System.getenv("MUSICLIB_COMMAND")) { "Set MUSICLIB_COMMAND to a host executable" })
        require(tool.canExecute())
        val client = musicHttpClient()
        val catalog = MusicLibCatalog(tool, client)
        val report = File("build/reports/musiclib/availability.txt")
        report.parentFile.mkdirs()
        try {
            val results = runBlocking {
                MusicPlatform.entries.map { platform ->
                    try {
                        val found = catalog.search(platform, args.joinToString(" ").ifBlank { "钢琴" })
                        "${platform.key} · ${found.size} 条曲目"
                    } catch (error: CatalogException) {
                        "${platform.key} · ${error.message}"
                    }
                }
            }
            report.writeText(results.joinToString("\n", postfix = "\n"))
            results.forEach(::println)
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
