package com.vickyplay.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import com.vickyplay.app.api.USER_AGENT
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.Executors

object ThumbLoader {
    private val client = OkHttpClient()
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(url: String?, view: ImageView) {
        view.tag = url
        if (url.isNullOrEmpty()) {
            view.setImageDrawable(null)
            return
        }
        cache.get(url)?.let {
            view.setImageBitmap(it)
            return
        }
        view.setImageDrawable(null)
        executor.execute {
            val bitmap = runCatching {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    BitmapFactory.decodeStream(response.body.byteStream())
                }
            }.getOrNull()
            if (bitmap != null) cache.put(url, bitmap)
            main.post {
                if (view.tag == url && bitmap != null) view.setImageBitmap(bitmap)
            }
        }
    }
}
