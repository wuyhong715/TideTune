package io.github.wuyhong715.tidetune.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val METADATA_LIMIT = 2L * 1024 * 1024

class MusicLibCatalog(
    private val command: File,
    http: OkHttpClient,
    private val cookieFor: (MusicPlatform) -> PlatformCookie? = { null },
) {
    private val client = http.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun search(platform: MusicPlatform, keyword: String): List<PlatformSong> = withContext(Dispatchers.IO) {
        val term = keyword.trim().take(120)
        require(term.isNotBlank())
        if (!command.canExecute()) throw CatalogException("无法启动 music-lib，请重新安装应用")
        val process = ProcessBuilder(command.absolutePath).start()
        try {
            // Neither the process command line, environment nor pipe receives a Cookie.
            val outgoing = JSONObject().put("platform", platform.key).put("keyword", term)
            process.inputStream.source().buffer().use { input ->
                process.outputStream.use { output ->
                    output.write((outgoing.toString() + "\n").toByteArray())
                    output.flush()
                    val route = JSONObject(input.readUtf8LineStrict(32_768))
                    currentCoroutineContext().ensureActive()
                    val request = platform.searchRequest(route, cookieFor)
                    val payload = client.newCall(request).metadata()
                    currentCoroutineContext().ensureActive()
                    output.write(payload)
                }
                val results = input.readUtf8LineStrict(512 * 1024L)
                if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) {
                    throw CatalogException("music-lib 未能读取搜索结果")
                }
                parsePlatformSongs(platform, JSONArray(results))
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: CatalogException) {
            throw error
        } catch (_: Exception) {
            throw CatalogException("暂时无法读取平台曲目，请重试或前往官网")
        } finally {
            if (process.isAlive) process.destroyForcibly()
            process.errorStream.close()
        }
    }
}

internal fun MusicPlatform.searchRequest(
    route: JSONObject,
    cookieFor: (MusicPlatform) -> PlatformCookie?,
): Request {
    val type = postType
    val method = if (type == null) "GET" else "POST"
    val query = route.getString("query")
    val body = route.getString("body")
    if (route.getString("host") != host || route.getString("path") != path || route.getString("method") != method ||
        (type == null) != body.isEmpty() || query.any { it.isISOControl() || it == '#' }
    ) throw CatalogException("平台搜索接口已变更，请更新应用")
    // Build a new URL from constants. Some upstream adapters still describe their routes as HTTP.
    val url = HttpUrl.Builder().scheme("https").host(host).encodedPath(path)
        .encodedQuery(query.ifEmpty { null }).build()
    val request = Request.Builder().url(url).header("Accept", "application/json").header("Cache-Control", "no-store")
    if (type != null) request.post(body.toByteArray().toRequestBody(type.toMediaType()))
    referrer?.let { request.header("Referer", it) }
    cookieFor(this)?.let { request.header("Cookie", it.header) }
    return request.build()
}

internal suspend fun Call.metadata(): ByteArray = suspendCancellableCoroutine { result ->
    result.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            result.resumeWithException(CatalogException("无法连接平台，请检查网络后重试"))
        }

        override fun onResponse(call: Call, response: Response) {
            val data = try {
                response.use {
                    when (it.code) {
                        200 -> Unit
                        401, 403 -> throw CatalogException("平台拒绝访问，请检查 Cookie 或在官网搜索")
                        429 -> throw CatalogException("平台请求较频繁，请稍后再试")
                        in 300..399 -> throw CatalogException("平台要求跳转，已停止请求")
                        else -> throw CatalogException("平台暂时不可用（${it.code}）")
                    }
                    val body = it.body
                    if (body.contentLength() > METADATA_LIMIT || body.source().request(METADATA_LIMIT + 1)) {
                        throw CatalogException("平台返回的数据过大，请换个关键词")
                    }
                    body.bytes()
                }
            } catch (e: IOException) {
                result.resumeWithException(e as? CatalogException ?: CatalogException("无法读取平台响应"))
                return
            }
            result.resume(data)
        }
    })
}

internal fun parsePlatformSongs(platform: MusicPlatform, items: JSONArray): List<PlatformSong> =
    items.objects().take(50).mapNotNull { item ->
        fun clean(key: String): String {
            val raw = item.text(key).take(500)
            val text = if ('<' in raw || '&' in raw) Jsoup.parseBodyFragment(raw).text() else raw
            return text.filterNot(Char::isISOControl).trim().take(200)
        }
        val id = item.text("id")
        if (platform.page(id) == null) return@mapNotNull null
        val title = clean("name").ifBlank { return@mapNotNull null }
        val duration = item.optLong("duration").takeIf { it in 1..604_800L } ?: 0L
        PlatformSong(platform, id, title, clean("artist"), clean("album"), duration * 1000)
    }.distinctBy { it.id }.toList()
