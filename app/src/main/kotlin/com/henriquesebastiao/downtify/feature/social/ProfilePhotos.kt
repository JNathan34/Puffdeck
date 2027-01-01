package com.henriquesebastiao.downtify.feature.social

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Bound decode memory even for panoramas, rotate and centre-crop, then drop all EXIF metadata. */
internal fun profilePhoto(resolver: ContentResolver, uri: Uri, banner: Boolean): String =
    Base64.encodeToString(photoJpeg(resolver, uri, banner), Base64.NO_WRAP)

internal fun photoJpeg(resolver: ContentResolver, uri: Uri, banner: Boolean = false, squareSize: Int = 256): ByteArray {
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
        postTranslate(-source.width / 2f, -source.height / 2f)
        if (orientation in listOf(2, 4, 5, 7)) postScale(-1f, 1f)
        postRotate(when (orientation) { 3, 4 -> 180f; 5, 8 -> -90f; 6, 7 -> 90f; else -> 0f })
        val rotated = orientation in 5..8
        val scale = max(width.toFloat() / (if (rotated) source.height else source.width),
            height.toFloat() / (if (rotated) source.width else source.height))
        postScale(scale, scale)
        postTranslate(width / 2f, height / 2f)
    }
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(output).drawBitmap(source, transform, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    source.recycle()
    val bytes = ByteArrayOutputStream()
    for (quality in listOf(88, 76, 60)) {
        bytes.reset()
        check(output.compress(Bitmap.CompressFormat.JPEG, quality, bytes))
        if (bytes.size() < (if (banner || squareSize > 256) 430000 else 89000)) break
    }
    output.recycle()
    return bytes.toByteArray()
}
