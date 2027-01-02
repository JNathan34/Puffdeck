package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Icon
import android.os.PersistableBundle
import android.util.AtomicFile
import com.henriquesebastiao.downtify.MainActivity
import com.henriquesebastiao.downtify.feature.social.Crop
import com.henriquesebastiao.downtify.feature.social.PhotoSource
import java.io.File
import kotlin.math.roundToInt

/** Separate from the seasonal and resume shortcuts. Android owns the name and pinned state. */
internal object PersonalShortcut {
    const val ID = "simply-sound.personal"
    const val MAX_NAME = 32
    private const val ART = "art"
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "personal-icon.png"))

    data class Saved(val name: String, val art: LauncherArt, val photo: Bitmap?)

    fun read(context: Context): Saved? {
        val pin = context.getSystemService(ShortcutManager::class.java)?.pinnedShortcuts
            ?.firstOrNull { it.id == ID } ?: return null
        val art = pin.extras?.getString(ART)
        val photo = if (art == "photo") runCatching {
            file(context).openRead().use { BitmapFactory.decodeStream(it) }
        }.getOrNull() else null
        return Saved(pin.shortLabel.toString(), LauncherArt.entries.find { it.name == art } ?: LauncherArt.Classic, photo)
    }

    // Only store the visible crop. The source URI, pixels outside it and EXIF stay out of the shortcut.
    fun crop(source: PhotoSource, crop: Crop): Bitmap {
        val bitmap = Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.BLACK)
            drawBitmap(source.bitmap, source.region(crop), android.graphics.Rect(0, 0, 288, 288),
                Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return bitmap
    }

    // Adaptive icons reserve extra pixels for motion outside the visible launcher mask.
    internal fun padded(photo: Bitmap, size: Int): Bitmap {
        val inset = (size * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
        val bitmap = Bitmap.createBitmap(size + 2 * inset, size + 2 * inset, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(size.toFloat() / photo.width, size.toFloat() / photo.height)
                postTranslate(inset.toFloat(), inset.toFloat())
            })
        }
        Canvas(bitmap).drawPaint(paint)
        return bitmap
    }

    internal fun build(context: Context, value: Saved, size: Int): ShortcutInfo {
        val label = value.name.trim()
        require(label.isNotBlank() && label.length <= MAX_NAME && label.none { it.isISOControl() })
        val icon = value.photo?.let { Icon.createWithAdaptiveBitmap(padded(it, size)) }
            ?: Icon.createWithResource(context, value.art.icon)
        return ShortcutInfo.Builder(context, ID)
            .setShortLabel(label)
            .setLongLabel(label)
            .setActivity(LauncherStyle.current(context).component(context))
            .setIntent(Intent.makeMainActivity(android.content.ComponentName(context, MainActivity::class.java)))
            .setIcon(icon)
            .setExtras(PersistableBundle().apply { putString(ART, if (value.photo == null) value.art.name else "photo") })
            .build()
    }

    enum class Result { Requested, Updated, Unsupported, Failed }

    @Synchronized
    fun save(context: Context, value: Saved): Result {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return Result.Unsupported
        val pinned = manager.pinnedShortcuts.any { it.id == ID }
        if (!pinned && !manager.isRequestPinShortcutSupported) return Result.Unsupported
        val pin = build(context, value, manager.size())
        val accepted = if (pinned) manager.updateShortcuts(listOf(pin)) else manager.requestPinShortcut(pin, null)
        if (!accepted) return Result.Failed
        val target = file(context)
        if (value.photo == null) target.delete() else {
            val out = target.startWrite()
            try {
                check(value.photo.compress(Bitmap.CompressFormat.PNG, 100, out))
                target.finishWrite(out)
            } catch (e: Exception) {
                target.failWrite(out)
                throw e
            }
        }
        return if (pinned) Result.Updated else Result.Requested
    }

    @Synchronized
    fun reassign(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val pins = manager.pinnedShortcuts.filter { it.id == ID || it.id == "simply-sound.resume" }
        if (pins.isEmpty()) return
        val active = LauncherStyle.current(context).component(context)
        // Resubmit complete records. Some launchers drop fields omitted from a partial update.
        val moves = pins.filter { it.activity != active }.mapNotNull { pin ->
            if (pin.id == ID) read(context)?.let { build(context, it, manager.size()) }
            else resumeShortcut(context)
        }
        if (moves.isNotEmpty()) manager.updateShortcuts(moves)
    }

    private fun ShortcutManager.size() = minOf(iconMaxWidth, iconMaxHeight).coerceIn(48, 288)
}
