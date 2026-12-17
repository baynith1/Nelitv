package com.example.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Coroutine-cancellable OkHttp execution helper.
 *
 * Unlike blocking `newCall(request).execute()`, this hooks into coroutine cancellation
 * (e.g. `withTimeoutOrNull`, Compose `LaunchedEffect` key changes) and immediately calls
 * `call.cancel()` so slow or unreachable sockets abort in milliseconds instead of hanging
 * structured concurrency scopes for 20-60+ seconds.
 */
internal suspend fun OkHttpClient.executeCancellable(request: Request): Response =
    suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response) {
                        runCatching { response.close() }
                    }
                } else {
                    runCatching { response.close() }
                }
            }
        })
    }
