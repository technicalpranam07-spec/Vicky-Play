package com.vickyplay.app.api

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Fires the same request at many mirror instances at once and returns the first
 * successful response. This keeps playback fast even when half of the public
 * instances are offline or rate limited.
 */
object ApiRacer {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    suspend fun <T> firstSuccess(
        sources: List<String>,
        buildRequest: (String) -> Request,
        parse: (Response) -> T,
    ): T = suspendCancellableCoroutine { cont ->
        if (sources.isEmpty()) {
            cont.resumeWithException(IOException("No mirror instances available"))
            return@suspendCancellableCoroutine
        }

        val calls: MutableList<Call> = Collections.synchronizedList(ArrayList())
        val remaining = AtomicInteger(sources.size)
        val last = AtomicReference<Throwable?>(null)
        val settled = AtomicBoolean(false)

        fun cancelAll() {
            synchronized(calls) {
                calls.forEach { runCatching { it.cancel() } }
            }
        }

        fun finish(result: Result<T>) {
            if (!settled.compareAndSet(false, true)) return
            cancelAll()
            if (!cont.isActive) return
            result.onSuccess { cont.resume(it) }
                .onFailure { cont.resumeWithException(it) }
        }

        fun fail(error: Throwable) {
            last.set(error)
            if (remaining.decrementAndGet() == 0) {
                finish(Result.failure(IOException("All mirror instances failed", last.get())))
            }
        }

        sources.forEach { source ->
            if (settled.get()) return@forEach
            val call = client.newCall(buildRequest(source))
            synchronized(calls) { calls.add(call) }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = fail(e)

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use { parse(it) }
                    }
                    result.onSuccess { finish(Result.success(it)) }
                        .onFailure { fail(it) }
                }
            })
        }

        cont.invokeOnCancellation { cancelAll() }
    }
}
