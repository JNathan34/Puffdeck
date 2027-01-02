package com.henriquesebastiao.downtify.feature.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.PathParser
import androidx.core.graphics.drawable.toBitmap

internal fun savePalette(context: Context, colors: List<Int>?) {
    context.getSharedPreferences("app_mark", Context.MODE_PRIVATE).edit()
        .putString("colors", colors?.joinToString(",")).apply()
}

internal fun savedPalette(context: Context): List<Int>? =
    context.getSharedPreferences("app_mark", Context.MODE_PRIVATE).getString("colors", null)
        ?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }

// The two paths are the original launcher foreground, rendered at the adaptive icon’s visible scale.
internal fun customMark(base: Int, ring: Int, play: Int): Bitmap {
    val image = Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    canvas.drawColor(base or 0xff000000.toInt())
    canvas.translate(144f, 144f)
    val scale = 288f / 256f * 0.65f * 1.5f
    canvas.scale(scale, scale)
    canvas.translate(-128f, -128f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ring or 0xff000000.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 19f
    }
    canvas.drawPath(PathParser.createPathFromPathData("M176 78A69 69 0 1 0 176 178"), paint)
    paint.style = Paint.Style.FILL
    paint.color = play or 0xff000000.toInt()
    canvas.drawPath(PathParser.createPathFromPathData("M117 98a7 7 0 0 0-11 6v48a7 7 0 0 0 11 6l40-24a7 7 0 0 0 0-12z"), paint)
    return image
}

internal fun appMark(context: Context): Bitmap {
    val photo = runCatching { PersonalShortcut.read(context)?.photo }.getOrNull()
    if (photo == null) return requireNotNull(context.getDrawable(LauncherStyle.current(context).icon)).toBitmap(192, 192)
    val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.clipPath(android.graphics.Path().apply { addCircle(96f, 96f, 96f, android.graphics.Path.Direction.CW) })
    canvas.drawBitmap(photo, null, android.graphics.Rect(0, 0, 192, 192), Paint(Paint.FILTER_BITMAP_FLAG))
    return bitmap
}

@Composable
internal fun markPainter(): BitmapPainter {
    val context = LocalContext.current
    return remember(context) { BitmapPainter(appMark(context).asImageBitmap()) }
}

@Suppress("DEPRECATION")
internal fun Activity.applyTaskIcon(name: String, style: LauncherStyle, photo: Bitmap?) {
    val image = photo ?: requireNotNull(getDrawable(style.icon)).toBitmap(144, 144)
    setTaskDescription(ActivityManager.TaskDescription(name, image))
}
