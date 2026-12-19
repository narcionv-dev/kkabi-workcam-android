package com.kkabi.workcam.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache

/**
 * 파일 경로 + 최대 크기 단위로 디코딩한 Bitmap을 메모리에 잠깐 캐시한다.
 * 사진이 삭제되면 [invalidate]로 캐시에서도 즉시 비운다.
 */
object ThumbnailLoader {
    private const val MAX_CACHE_BYTES = 12 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun key(path: String, maxDimension: Int): String = "$path@$maxDimension"

    @Synchronized
    fun get(path: String, maxDimension: Int): Bitmap? {
        val cacheKey = key(path, maxDimension)
        cache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        val decoded = decode(path, maxDimension) ?: return null
        cache.put(cacheKey, decoded)
        return decoded
    }

    @Synchronized
    fun invalidate(path: String) {
        val prefix = "$path@"
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
    }

    @Synchronized
    fun clearAll() {
        cache.evictAll()
    }

    private fun decode(path: String, maxDimension: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDimension > 0 && longest / (sample * 2) >= maxDimension) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(path, options) ?: return null
            if (maxDimension <= 0) return decoded

            val currentLongest = maxOf(decoded.width, decoded.height)
            if (currentLongest <= maxDimension) return decoded

            val scale = maxDimension.toFloat() / currentLongest.toFloat()
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
            if (scaled !== decoded) decoded.recycle()
            scaled
        }.getOrNull()
    }
}
