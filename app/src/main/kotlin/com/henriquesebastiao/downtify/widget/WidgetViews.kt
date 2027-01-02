package com.henriquesebastiao.downtify.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import androidx.core.graphics.ColorUtils
import android.widget.RemoteViews
import androidx.media3.common.Player
import com.henriquesebastiao.downtify.MainActivity
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.R as Icons
import com.henriquesebastiao.downtify.core.model.EpisodeIds
import com.henriquesebastiao.downtify.core.model.StreamIds
import com.henriquesebastiao.downtify.core.player.WidgetAction
import com.henriquesebastiao.downtify.core.player.WidgetTrack

internal data class WidgetCover(val image: Bitmap, val tint: Int)

internal data class WidgetAlbum(val id: String, val title: String, val artist: String, val art: Bitmap)

internal fun widgetCover(source: Bitmap, size: Int = 256): WidgetCover {
    val image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val scale = size.toFloat() / minOf(source.width, source.height)
    val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply {
        setScale(scale, scale)
        postTranslate((size - source.width * scale) / 2, (size - source.height * scale) / 2)
    })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = shader
    Canvas(image).drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), size * 0.15f, size * 0.15f, paint)
    // Weight colourful pixels more than neutral borders, then protect the secondary text contrast.
    var red = 0
    var green = 0
    var blue = 0
    var total = 0
    for (x in 1..10) {
        for (y in 1..10) {
            val pixel = image.getPixel(x * size / 11, y * size / 11)
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            val weight = 12 + maxOf(r, g, b) - minOf(r, g, b)
            red += r * weight
            green += g * weight
            blue += b * weight
            total += weight
        }
    }
    val hsv = FloatArray(3)
    Color.RGBToHSV(red / total, green / total, blue / total, hsv)
    hsv[1] = (hsv[1] * 1.35f).coerceAtMost(0.72f)
    hsv[2] = (0.22f + hsv[2] * 0.56f)
    while (ColorUtils.calculateLuminance(Color.HSVToColor(hsv)) > 0.137) hsv[2] -= 0.02f
    return WidgetCover(image, Color.HSVToColor(hsv))
}

internal fun canLike(id: String) = !EpisodeIds.isEpisode(id) && !StreamIds.isStream(id)

internal fun widgetViews(
    context: Context,
    size: WidgetSize,
    track: WidgetTrack?,
    liked: Boolean,
    cover: WidgetCover?,
    albums: List<WidgetAlbum> = emptyList(),
): RemoteViews {
    val (width, height) = size
    val layout = when {
        size.inline -> R.layout.widget_compact
        size.stacked -> R.layout.widget_stacked
        else -> R.layout.widget_expanded
    }
    val views = RemoteViews(context.packageName, layout)
    val item = track?.item
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val open = PendingIntent.getActivity(
        context, if (item == null) 0 else 1,
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("openPlayer", item != null)
        },
        flags,
    )
    views.setOnClickPendingIntent(R.id.widget_root, open)
    fun control(id: Int, action: WidgetAction, description: Int, icon: Int) {
        val intent = Intent(context, CompactWidget::class.java).setAction(action.name)
        if (action == WidgetAction.LIKE) {
            intent.putExtra("track", item?.mediaId)
            intent.putExtra("liked", !liked)
        }
        views.setImageViewResource(id, icon)
        views.setContentDescription(id, context.getString(if (item == null) R.string.widget_open else description))
        views.setOnClickPendingIntent(id, if (item == null) open else PendingIntent.getBroadcast(context, 0, intent, flags))
    }
    fun visible(id: Int, show: Boolean) = views.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
    val density = context.resources.displayMetrics.density
    fun pad(id: Int, horizontal: Int, vertical: Int = 0) {
        val x = (horizontal * density).toInt()
        val y = (vertical * density).toInt()
        views.setViewPadding(id, x, y, x, y)
    }
    fun square(id: Int, dp: Int) {
        if (Build.VERSION.SDK_INT >= 31) {
            views.setViewLayoutWidth(id, dp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(id, dp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
    }
    val inset = when {
        width < 120 -> 0
        width < 244 -> 6
        size.inline -> 10
        else -> 12
    }
    pad(R.id.widget_body, inset)
    val available = width - inset * 2
    val metadata = item?.mediaMetadata
    val tint = cover?.tint ?: 0xFF214E42.toInt()
    views.setInt(R.id.widget_surface, "setColorFilter", tint)
    if (cover != null) {
        views.setImageViewBitmap(R.id.widget_cover, cover.image)
    } else {
        views.setImageViewBitmap(R.id.widget_cover, com.henriquesebastiao.downtify.feature.settings.appMark(context))
    }
    val tiles = if (item == null) emptyList() else albums.take(size.albumCount)
    val railHeight = if (tiles.isEmpty()) 0 else minOf(available / size.albumCount, height - 100, 112)
    if (!size.inline) {
        visible(R.id.widget_albums, tiles.isNotEmpty())
        if (Build.VERSION.SDK_INT >= 31) {
            views.setViewLayoutHeight(R.id.widget_albums, railHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
        albumIds.forEachIndexed { index, id ->
            val album = tiles.getOrNull(index)
            visible(id, album != null)
            if (album == null) views.setImageViewResource(id, 0) else views.setImageViewBitmap(id, album.art)
            views.setContentDescription(id, album?.let { context.getString(R.string.widget_album, it.title, it.artist) })
            val playAlbum = album?.let {
                val intent = Intent(context, CompactWidget::class.java).setAction(WidgetAction.ALBUM.name)
                    .setData(android.net.Uri.Builder().scheme("album").appendPath(it.id).build())
                    .putExtra("owner", track?.owner).putExtra("track", it.id)
                PendingIntent.getBroadcast(context, 0, intent, flags)
            }
            views.setOnClickPendingIntent(id, playAlbum)
        }
    }
    val top = height - if (railHeight > 0) railHeight + 8 else 0
    val large = !size.inline && top >= 118 && width >= 244
    // Reserve a stable five-button row on wide surfaces, even as the cover grows taller.
    val fullControls = !size.inline && (if (size.stacked) available >= 220 else width >= 350)
    val controlsWidth = if (fullControls) 220 else 132
    val art = when {
        size.inline -> (height - 18).coerceIn(32, if (width in 260..285) 46 else 60)
        size.stacked -> (top - if (large) 122 else 104).coerceIn(0, available.coerceAtLeast(0))
        else -> minOf(top - 20, (available * 0.42).toInt(), available - controlsWidth - 12)
    }
    val showArt = when {
        size.inline -> width >= 112
        size.stacked -> art >= 36 && (Build.VERSION.SDK_INT >= 31 || top >= 158) || width < 112
        else -> true
    }
    val showText = when {
        size.inline -> width >= 180
        size.stacked -> width >= 112
        else -> true
    }
    visible(R.id.widget_cover, showArt)
    visible(R.id.widget_metadata, showText)
    square(R.id.widget_cover, if (size.stacked && !showText) minOf(available, height - 60) else art)
    val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
    val maxScale = when {
        size.inline -> ((height - 6) / 34f).coerceIn(1f, 1.5f)
        size.stacked && showArt -> 1.08f
        else -> ((top - 55) / (if (large) 42f else 34f)).coerceIn(1f, 1.5f)
    }
    val scale = minOf(fontScale, maxScale)
    val titleSize = if (large) 18f else if (width >= 300 && !size.inline) 15f else 14f
    views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_DIP, titleSize * scale)
    views.setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_DIP, (if (large) 14f else 12f) * scale)
    views.setTextViewText(R.id.widget_title, metadata?.title ?: context.getString(R.string.app_name))
    views.setTextViewText(R.id.widget_artist, metadata?.artist ?: context.getString(R.string.widget_start))
    if (size.stacked) {
        pad(R.id.widget_metadata, 0, if (showArt) 7 else 3)
        views.setInt(R.id.widget_title, "setGravity", Gravity.CENTER)
        views.setInt(R.id.widget_artist, "setGravity", Gravity.CENTER)
    }
    if (layout == R.layout.widget_expanded) visible(R.id.widget_mark, width >= 284)
    val artWidth = if (Build.VERSION.SDK_INT >= 31) art else if (size.inline) 46 else 80
    val space = when {
        size.inline -> available - artWidth - 74
        size.stacked -> available
        else -> available - artWidth - 12
    }
    val sides = fullControls && item != null && canLike(item.mediaId) && space >= 220
    val skip = item != null && space >= 132
    val button = when {
        width < 60 || height < 48 -> minOf(width, height, 44)
        large && space >= (if (sides) 248 else 156) -> 52
        else -> 44
    }
    square(R.id.widget_play, button)
    if (size.inline) {
        val gap = if (showArt && !showText) ((available - artWidth - button) / 2).coerceIn(0, 10) else 0
        pad(R.id.widget_controls, gap)
    } else {
        val target = (space / (if (sides) 5 else 3)).coerceIn(44, maxOf(44, button))
        for (id in listOf(R.id.widget_mode, R.id.widget_prev, R.id.widget_next, R.id.widget_like)) {
            square(id, target)
            pad(id, (target - 24) / 2, (target - 24) / 2)
        }
    }
    if (track?.playing == true && item != null) {
        control(R.id.widget_play, WidgetAction.TOGGLE, R.string.widget_pause, Icons.drawable.ic_pause_filled)
    } else {
        control(R.id.widget_play, WidgetAction.TOGGLE, R.string.widget_play, Icons.drawable.ic_play_arrow_filled)
    }
    control(R.id.widget_prev, WidgetAction.PREVIOUS, R.string.widget_prev, Icons.drawable.ic_skip_previous_filled)
    control(R.id.widget_next, WidgetAction.NEXT, R.string.widget_next, Icons.drawable.ic_skip_next_filled)
    views.setInt(R.id.widget_play, "setColorFilter", tint)
    visible(R.id.widget_prev, skip)
    visible(R.id.widget_next, skip)
    views.setInt(R.id.widget_next, "setImageAlpha", if (track?.hasNext == true) 255 else 100)
    visible(R.id.widget_like, sides)
    visible(R.id.widget_mode, sides)
    if (sides) {
        val green = 0xFF79FFA8.toInt()
        val repeat = track.repeat != Player.REPEAT_MODE_OFF
        val shuffle = track.shuffle
        val mode = when {
            repeat -> R.string.widget_normal
            shuffle -> R.string.widget_repeat
            else -> R.string.widget_shuffle
        }
        control(
            R.id.widget_mode, WidgetAction.MODE, mode,
            if (repeat) Icons.drawable.ic_repeat_one else Icons.drawable.ic_shuffle,
        )
        views.setInt(R.id.widget_mode, "setColorFilter", if (shuffle || repeat) green else Color.WHITE)
        control(
            R.id.widget_like, WidgetAction.LIKE,
            if (liked) R.string.widget_unlike else R.string.widget_like,
            if (liked) Icons.drawable.ic_favorite_filled else Icons.drawable.ic_favorite,
        )
        views.setInt(R.id.widget_like, "setColorFilter", if (liked) green else Color.WHITE)
    }
    return views
}

private val albumIds = intArrayOf(
    R.id.widget_album_1, R.id.widget_album_2, R.id.widget_album_3,
    R.id.widget_album_4, R.id.widget_album_5, R.id.widget_album_6,
)
