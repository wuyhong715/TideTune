package io.github.wuyhong715.tidetune.engine

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/** Only retry transient failures. Keep the same repository, immutable commit and file. */
internal object GameMirrorFallback : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val path = url.pathSegments
        if (request.method !in setOf("GET", "HEAD") || !url.isHttps || url.port != 443 ||
            url.host != "raw.githubusercontent.com" || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.query != null || url.fragment != null || path.size < 5 || path[0] != "zuujis-cc0" ||
            !gameRepository.matches(path[1]) || !gameCommit.matches(path[2]) ||
            path.last().substringAfterLast('.').lowercase() !in Track.remoteExtensions
        ) return chain.proceed(request)
        try {
            val response = chain.proceed(request)
            if (response.code !in 500..599 || chain.call().isCanceled()) return response
            response.close()
        } catch (failure: IOException) {
            if (chain.call().isCanceled()) throw failure
        }
        val endpoint = "https://api.github.com/repos/zuujis-cc0/".toHttpUrl().newBuilder()
            .addPathSegment(path[1]).addPathSegment("contents")
        path.drop(3).forEach { endpoint.addPathSegment(it) }
        val fallback = Request.Builder().url(endpoint.addQueryParameter("ref", path[2]).build())
            .method(request.method, null)
            .header("Accept", "application/vnd.github.raw+json")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", APPLICATION_AGENT)
        request.header("Range")?.let { fallback.header("Range", it) }
        return chain.proceed(fallback.build())
    }
}
