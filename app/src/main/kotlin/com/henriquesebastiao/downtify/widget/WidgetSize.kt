package com.henriquesebastiao.downtify.widget

import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews

internal data class WidgetSize(val width: Int, val height: Int) {
    val albumCount = when {
        height < 144 || width < 244 -> 0
        width >= 400 -> 6
        width >= 296 -> 5
        else -> 4
    }

    val inline = height < 100 || (width < 124 && height < 124)
    val stacked = !inline && (width < 244 || height >= 272 && height >= width * 0.78)
}

/** Modern launchers supply actual sizes. Older hosts supply the extremes across rotations. */
internal fun widgetSizes(options: Bundle, legacyLarge: Boolean): List<WidgetSize> {
    if (Build.VERSION.SDK_INT >= 31) {
        @Suppress("DEPRECATION")
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        val exact = sizes.orEmpty().filter { it.width > 0 && it.height > 0 }
            .map { WidgetSize(it.width.toInt(), it.height.toInt()) }.distinct().take(16)
        if (exact.isNotEmpty()) return exact
    }
    val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 320
    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 }
        ?: if (legacyLarge) 170 else 64
    val portrait = WidgetSize(width, maxOf(height, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)))
    val landscape = WidgetSize(maxOf(width, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)), height)
    return listOf(portrait, landscape).distinct()
}

internal fun List<WidgetSize>.adaptiveViews(build: (WidgetSize) -> RemoteViews): RemoteViews = when {
    size == 1 -> build(first())
    Build.VERSION.SDK_INT >= 31 -> RemoteViews(associate { SizeF(it.width.toFloat(), it.height.toFloat()) to build(it) })
    else -> RemoteViews(build(last()), build(first()))
}
