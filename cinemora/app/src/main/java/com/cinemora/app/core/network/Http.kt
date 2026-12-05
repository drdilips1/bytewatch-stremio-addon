package com.cinemora.app.core.network

import android.content.Context
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Http {
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 Cinemora"

    fun client(context: Context): OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "http"), 30L * 1024 * 1024))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        // Artwork comes mostly from one host; the default limit of 5 parallel requests per host made rows load slowly.
        .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 16 })
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .build()

    /**
     * Artwork client for Coil. No OkHttp cache: Coil keeps its own disk cache, and caching every image twice
     * doubled the disk writes while rows were loading.
     */
    fun imageClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .cache(null)
        // Fewer parallel downloads per host finish each visible cover sooner on a phone connection.
        .dispatcher(Dispatcher().apply { maxRequests = 24; maxRequestsPerHost = IMAGE_PER_HOST })
        // A stalled cover is noticed and retried quickly instead of hanging for 20 s.
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    const val IMAGE_PER_HOST = 8

    /** For the Settings diagnostic: follows a URL by hand and reports every hop. */
    suspend fun probe(client: OkHttpClient, url: String): String = withContext(Dispatchers.IO) {
        val plain = client.newBuilder().followRedirects(false).followSslRedirects(false).cache(null).build()
        val hops = StringBuilder()
        var current = url
        repeat(5) {
            val res = try {
                plain.newCall(Request.Builder().url(current).build()).execute()
            } catch (e: Exception) {
                hops.append("→ ${e.javaClass.simpleName}: ${e.message}\n"); return@withContext hops.toString()
            }
            res.use {
                hops.append("${it.code} ${it.header("Content-Type") ?: ""} ${it.body?.contentLength() ?: -1} bytes\n")
                val next = it.header("Location") ?: return@withContext hops.toString()
                current = it.request.url.resolve(next)?.toString() ?: next
                hops.append("→ $current\n")
            }
        }
        hops.toString()
    }
}

suspend fun OkHttpClient.getText(url: String): String = withContext(Dispatchers.IO) {
    newCall(Request.Builder().url(url).build()).execute().use { res ->
        if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
        res.body?.string() ?: throw IOException("Empty response")
    }
}
