package org.avium.dialer.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PhotoCache {

    private val cache = LruCache<String, ImageBitmap>(64)

    fun getCached(uriString: String?): ImageBitmap? {
        if (uriString.isNullOrBlank()) return null
        return cache.get(uriString)
    }

    suspend fun load(context: Context, uriString: String?): ImageBitmap? {
        if (uriString.isNullOrBlank()) return null
        cache.get(uriString)?.let { return it }

        return withContext(Dispatchers.IO) {
            val loaded = runCatching {
                val uri = Uri.parse(uriString)
                val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, optsBounds)
                }
                val maxSide = maxOf(optsBounds.outWidth, optsBounds.outHeight)
                var sampleSize = 1
                while (maxSide / sampleSize > 256) {
                    sampleSize *= 2
                }
                val optsDecode = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, optsDecode)?.asImageBitmap()
                }
            }.getOrNull()

            if (loaded != null) {
                cache.put(uriString, loaded)
            }
            loaded
        }
    }
}
