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
import android.view.View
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

internal fun widgetCover(source: Bitmap): WidgetCover {
    val size = 192
    val image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val scale = size.toFloat() / minOf(source.width, source.height)
    val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply {
        setScale(scale, scale)
        postTranslate((size - source.width * scale) / 2, (size - source.height * scale) / 2)
    })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = shader
    Canvas(image).drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), 44f, 44f, paint)
    // Sample across the sleeve so a bright spot in the middle cannot dominate the whole widget.
    var red = 0
    var green = 0
    var blue = 0
    for (x in 0..7) {
        for (y in 0..7) {
            val pixel = image.getPixel(12 + x * 24, 12 + y * 24)
            red += Color.red(pixel)
            green += Color.green(pixel)
            blue += Color.blue(pixel)
        }
    }
    val tint = Color.rgb(11 + red / 256, 13 + green / 256, 16 + blue / 256)
    return WidgetCover(image, tint)
}

internal fun canLike(id: String) = !EpisodeIds.isEpisode(id) && !StreamIds.isStream(id)

internal fun widgetViews(
    context: Context,
    expanded: Boolean,
    width: Int,
    track: WidgetTrack?,
    liked: Boolean,
    cover: WidgetCover?,
): RemoteViews {
    val layout = if (expanded) R.layout.widget_expanded else R.layout.widget_compact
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
    val metadata = item?.mediaMetadata
    views.setTextViewText(R.id.widget_title, metadata?.title ?: context.getString(R.string.app_name))
    views.setTextViewText(R.id.widget_artist, metadata?.artist ?: context.getString(R.string.widget_start))
    views.setInt(R.id.widget_surface, "setColorFilter", cover?.tint ?: 0xFF182621.toInt())
    if (cover != null) {
        views.setImageViewBitmap(R.id.widget_cover, cover.image)
    } else {
        views.setImageViewResource(R.id.widget_cover, Icons.drawable.ic_music_note)
    }
    if (track?.playing == true && item != null) {
        control(R.id.widget_play, WidgetAction.TOGGLE, R.string.widget_pause, Icons.drawable.ic_pause_filled)
    } else {
        control(R.id.widget_play, WidgetAction.TOGGLE, R.string.widget_play, Icons.drawable.ic_play_arrow_filled)
    }
    control(R.id.widget_prev, WidgetAction.PREVIOUS, R.string.widget_prev, Icons.drawable.ic_skip_previous_filled)
    control(R.id.widget_next, WidgetAction.NEXT, R.string.widget_next, Icons.drawable.ic_skip_next_filled)
    visible(R.id.widget_prev, item != null && (expanded || width !in 1..259))
    visible(R.id.widget_next, item != null && (expanded || width !in 1..213))
    views.setInt(R.id.widget_next, "setImageAlpha", if (track?.hasNext == true) 255 else 85)
    if (expanded) {
        val green = 0xFF1ED760.toInt()
        val repeat = track != null && track.repeat != Player.REPEAT_MODE_OFF
        val shuffle = track?.shuffle == true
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
        val sides = item != null && canLike(item.mediaId) && width !in 1..215
        visible(R.id.widget_like, sides)
        visible(R.id.widget_mode, sides)
        if (item == null) {
            // Keep the launch button centered between two empty spaces.
            views.setViewVisibility(R.id.widget_prev, View.INVISIBLE)
            views.setViewVisibility(R.id.widget_next, View.INVISIBLE)
        }
    }
    return views
}
