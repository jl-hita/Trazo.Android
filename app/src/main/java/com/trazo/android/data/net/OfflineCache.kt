package com.trazo.android.data.net

import com.trazo.android.data.local.JsonFileStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Keeps the last answer of the history, progress and Community reads, to show it when there is no connection. It only ever
 * stands in for a server that could not be reached: any answer from the server wins, and one that says the account may no
 * longer see something removes the copy. A change made from this phone empties it, so nothing shown offline is older than
 * what the person has just done.
 */
class OfflineCache(private val dir: File, private val store: JsonFileStore, private val keep: Int = 80) : Interceptor {
    private class Copy(val body: String)

    private val _serving = MutableStateFlow(false)

    /** True while the last of these reads was answered with a copy. */
    val serving: StateFlow<Boolean> = _serving.asStateFlow()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath.substringAfter("/api/v1/", "")
        if (request.method != "GET") {
            val response = chain.proceed(request)
            if (response.isSuccessful && CHANGES.any { path.startsWith(it) }) clear()
            return response
        }
        if (READS.none { path == it || path.startsWith("$it/") }) return chain.proceed(request)
        val name = name(request)
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            val copy = runCatching { store.read<Copy>(name, Copy::class.java) }.getOrNull()
            _serving.value = copy != null
            if (copy == null) throw e
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Offline copy")
                .body(copy.body.toResponseBody(JSON)).build()
        }
        _serving.value = false
        // Never worth losing the answer over: a copy that cannot be written is simply not there later.
        if (response.code == 200) runCatching { store.write(name, Copy(response.peekBody(MAX_BYTES).string())); trim() }
        else if (response.code in GONE) runCatching { File(dir, name).delete() }
        return response
    }

    @Synchronized
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
        _serving.value = false
    }

    @Synchronized
    private fun trim() {
        val files = dir.listFiles() ?: return
        if (files.size > keep) files.sortedBy { it.lastModified() }.take(files.size - keep).forEach { it.delete() }
    }

    /** One copy per address and language. */
    private fun name(request: Request): String =
        MessageDigest.getInstance("SHA-256").digest("${request.url}|${request.header("Accept-Language")}".toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val READS = listOf("plans/journal", "plans/statistics", "plans/achievements", "plans/progress", "community")
        val CHANGES = listOf("plans", "community", "account", "exercises")
        val GONE = setOf(401, 403, 404, 410)
        /** A body is only kept whole: the longest of these reads is far below this. */
        const val MAX_BYTES = 2L * 1024 * 1024
    }
}
