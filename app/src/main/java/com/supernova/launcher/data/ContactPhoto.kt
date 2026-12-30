package com.supernova.launcher.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import androidx.core.net.toUri
import kotlin.math.roundToInt

// Both search and the feed ask Contacts for PHOTO_THUMBNAIL_URI. Providers
// choose the thumbnail size, so decode only the square the avatar needs.
internal fun loadContactPhoto(resolver: ContentResolver, photoUri: String?, sizePx: Int): Bitmap? {
    photoUri ?: return null
    return runCatching {
        val source = ImageDecoder.createSource(resolver, photoUri.toUri())
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // A search result can be drawn onto a software canvas when pinned.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val shortSide = minOf(width, height)
            val side = minOf(shortSide, sizePx)
            val scale = side.toDouble() / shortSide
            val scaledWidth = (width * scale).roundToInt()
            val scaledHeight = (height * scale).roundToInt()
            decoder.setTargetSize(scaledWidth, scaledHeight)
            val left = (scaledWidth - side) / 2
            val top = (scaledHeight - side) / 2
            decoder.crop = Rect(left, top, left + side, top + side)
        }
    }.getOrNull()
}
