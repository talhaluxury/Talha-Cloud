package com.talhacloud.data.mydrive

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loads the real thumbnails Google returns (thumbnailLink). In-memory cache only, never written to disk. */
@Singleton
class ThumbnailLoader @Inject constructor() {
    private val cacheHolder = lazy {
        object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }
    private val cache get() = cacheHolder.value

    suspend fun load(url: String): Bitmap? {
        if (!isAllowed(url)) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 20_000
                try {
                    if (conn.responseCode in 200..299) conn.inputStream.use { BitmapFactory.decodeStream(it) } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()?.also { cache.put(url, it) }
        }
    }

    fun clear() {
        if (cacheHolder.isInitialized()) cache.evictAll()
    }

    companion object {
        /** Only Google's own https image hosts are fetched. */
        fun isAllowed(url: String): Boolean {
            val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            val host = u.host?.lowercase() ?: return false
            return u.scheme == "https" && (host.endsWith(".googleusercontent.com") || host == "drive.google.com" || host.endsWith(".drive.google.com"))
        }
    }
}
