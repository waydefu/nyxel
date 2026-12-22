package io.github.waydefu.nyxel.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A thumbnail box: the grey placeholder (SPEC §3) until [load] returns bytes, then the image, cropped. [key] identifies the
 * image: loading restarts when it changes, and decoded images are remembered by it, so scrolling back does not flash.
 * Decorative: the title next to it already says what it is.
 */
@Composable
fun Thumbnail(key: Any?, load: suspend () -> ByteArray?, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    val shape = RoundedCornerShape(corner)
    var image by remember(key) { mutableStateOf(key?.let(memory::get)) }
    LaunchedEffect(key) {
        if (image != null) return@LaunchedEffect
        image = try {
            withContext(Dispatchers.Default) { load()?.let(::decodeThumbnail) }?.also { if (key != null) memory.put(key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    Box(modifier.clip(shape).background(NyxelColors.PanelRaised, shape)) {
        image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}

/** Decoded images, shared by all lists. A 480 px wide one takes about 0.5 MB. */
private val memory = object : LruCache<Any, ImageBitmap>(16 * 1024) {
    override fun sizeOf(key: Any, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount / 1024 + 1
}

/** Downsampled to about [targetWidth] px: site thumbnails are up to 1280 wide and are shown at a fraction of that. */
fun decodeThumbnail(bytes: ByteArray, targetWidth: Int = 480): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
