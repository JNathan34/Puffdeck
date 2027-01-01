package com.henriquesebastiao.downtify.feature.social

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import kotlin.math.roundToInt
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Bound decode memory even for panoramas, rotate and centre-crop, then drop all EXIF metadata. */
internal fun profilePhoto(resolver: ContentResolver, uri: Uri, banner: Boolean): String =
    Base64.encodeToString(photoJpeg(resolver, uri, banner), Base64.NO_WRAP)

internal fun photoJpeg(resolver: ContentResolver, uri: Uri, banner: Boolean = false, squareSize: Int = 256): ByteArray {
    val source = readPhoto(resolver, uri, banner, squareSize)
    return try {
        source.jpeg(Crop())
    } finally {
        source.bitmap.recycle()
    }
}

internal fun readPhoto(resolver: ContentResolver, uri: Uri, banner: Boolean, squareSize: Int = 256): PhotoSource {
    fun stream() = requireNotNull(resolver.openInputStream(uri))
    val width = if (banner) 1080 else squareSize
    val height = if (banner) 432 else squareSize
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    val longest = max(options.outWidth, options.outHeight)
    require(longest in 1..65536)
    options.inSampleSize = 1
    while (longest / options.inSampleSize > width * 2) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    val orientation = runCatching {
        stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrDefault(1)
    val source = requireNotNull(stream().use { BitmapFactory.decodeStream(it, null, options) })
    val transform = Matrix().apply {
        if (orientation in listOf(2, 4, 5, 7)) postScale(-1f, 1f)
        postRotate(when (orientation) { 3, 4 -> 180f; 5, 8 -> -90f; 6, 7 -> 90f; else -> 0f })
    }
    val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height, transform, true)
    if (upright !== source) source.recycle()
    return PhotoSource(upright, width, height)
}

internal data class Crop(val zoom: Float = 1f, val x: Float = .5f, val y: Float = .5f)

internal class PhotoSource(val bitmap: Bitmap, val width: Int, val height: Int) {
    // Canvas and encoder use the same source rectangle after EXIF correction.
    fun region(crop: Crop): Rect {
        val scale = max(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height) * crop.zoom.coerceIn(1f, 4f)
        val w = (width / scale).roundToInt().coerceIn(1, bitmap.width)
        val h = (height / scale).roundToInt().coerceIn(1, bitmap.height)
        val left = ((bitmap.width - w) * crop.x.coerceIn(0f, 1f)).roundToInt()
        val top = ((bitmap.height - h) * crop.y.coerceIn(0f, 1f)).roundToInt()
        return Rect(left, top, left + w, top + h)
    }

    fun jpeg(crop: Crop): ByteArray {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            android.graphics.Canvas(output).drawBitmap(bitmap, region(crop), Rect(0, 0, width, height),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            val bytes = ByteArrayOutputStream()
            val limit = if (width > 256) 430000 else 89000
            for (quality in listOf(88, 76, 60, 40)) {
                bytes.reset()
                check(output.compress(Bitmap.CompressFormat.JPEG, quality, bytes))
                if (bytes.size() < limit) return bytes.toByteArray()
            }
            error("Photo is too large")
        } finally {
            output.recycle()
        }
    }
}
