package com.bergod27.day

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pictures next to the news, straight from the papers' own servers. DayApp has Android keep them on the phone for a while. */
class Pictures(private val get: (address: String) -> ByteArray? = ::download) {
    private val ready = object : LruCache<String, ImageBitmap>(32 shl 20) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    private val few = Dispatchers.IO.limitedParallelism(6)

    fun ready(address: String, width: Int, height: Int): ImageBitmap? = ready["$address $width $height"]

    /** At least [width] by [height] pixels, or [NONE]. */
    suspend fun load(address: String, width: Int, height: Int): ImageBitmap = withContext(few) {
        val picture = try { get(address)?.let { decode(it, width, height) } } catch (e: IOException) { null } ?: NONE
        picture.also { ready.put("$address $width $height", it) }
    }

    /** Forgets which ones did not load, so that they are tried again. */
    fun retry() = ready.snapshot().forEach { (key, picture) -> if (picture === NONE) ready.remove(key) }

    private fun decode(bytes: ByteArray, width: Int, height: Int): ImageBitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inSampleSize = minOf(options.outWidth / width, options.outHeight / height).coerceAtLeast(1).takeHighestOneBit()
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    companion object { val NONE = ImageBitmap(1, 1) }
}

val LocalPictures = staticCompositionLocalOf { Pictures() }

/** Nothing at all when the picture can't be had. */
@Composable
fun Picture(address: String, size: DpSize) {
    val pictures = LocalPictures.current
    val (width, height) = with(LocalDensity.current) { size.width.roundToPx() to size.height.roundToPx() }
    val picture by produceState(pictures.ready(address, width, height), pictures, address, width, height) { if (value == null) value = pictures.load(address, width, height) }
    if (picture === Pictures.NONE) return
    Box(Modifier.size(size).clip(Tokens.radiusSm).background(Tokens.well)) {
        picture?.let { Image(it, null, Modifier.size(size), contentScale = ContentScale.Crop) }
    }
}

private const val MOST = 8 shl 20

/** The paper learns nothing but that a phone asked for it: no cookies, no page it is shown on, no model of the phone. */
private fun download(address: String): ByteArray? {
    val http = URL(address.replaceFirst(Regex("^http:", RegexOption.IGNORE_CASE), "https:")).openConnection() as HttpURLConnection
    try {
        http.connectTimeout = 10_000
        http.readTimeout = 20_000
        http.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10; K)")
        return if (http.responseCode == 200) http.inputStream.use { it.readAtMost(MOST) } else null
    } finally {
        http.disconnect()
    }
}

private fun InputStream.readAtMost(most: Int): ByteArray? {
    val all = ByteArrayOutputStream()
    val part = ByteArray(16 * 1024)
    while (all.size() <= most) {
        val count = read(part)
        if (count < 0) return all.toByteArray()
        all.write(part, 0, count)
    }
    return null
}
