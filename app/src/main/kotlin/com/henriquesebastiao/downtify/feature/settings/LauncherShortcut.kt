package com.henriquesebastiao.downtify.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.PersistableBundle
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import kotlin.math.roundToInt

/** A separate, explicitly pinned shortcut. The app drawer always uses a packaged resource. */
internal object LauncherShortcut {
    const val ID = "simply-sound.follow-icon"
    private const val SOURCE = "com.spotify.music"
    private const val ART = "artVersion"

    fun source(pm: PackageManager): Drawable? {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(SOURCE)
        val active = pm.queryIntentActivities(query, 0).firstOrNull { it.activityInfo.packageName == SOURCE }
            ?.activityInfo ?: return null
        val entry = ComponentName(active.packageName, active.name)
        return try {
            pm.getActivityIcon(entry)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    // Preserve the adaptive layers' full bleed. Drawing the already masked drawable would
    // apply the launcher mask a second time and shrink the green disc.
    internal fun render(drawable: Drawable, visibleSize: Int): Bitmap {
        val adaptive = drawable as? AdaptiveIconDrawable
        val side = if (adaptive == null) visibleSize else
            (visibleSize * (1f + 2f * AdaptiveIconDrawable.getExtraInsetFraction())).roundToInt()
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val layers = if (adaptive != null) listOfNotNull(adaptive.background, adaptive.foreground) else listOf(drawable)
        for (layer in layers) {
            val original = Rect(layer.bounds)
            try {
                layer.setBounds(0, 0, side, side)
                layer.draw(canvas)
            } finally {
                layer.bounds = original
            }
        }
        return bitmap
    }

    internal fun build(context: Context, style: LauncherStyle, artwork: Drawable?, size: Int): ShortcutInfo {
        val component = style.component(context)
        val extras = PersistableBundle()
        val icon = if (style == LauncherStyle.Spotify && artwork != null) {
            val pixels = render(artwork, size)
            val bytes = ByteBuffer.allocate(pixels.byteCount)
            pixels.copyPixelsToBuffer(bytes)
            val checksum = CRC32().apply { update(bytes.array()) }.value
            extras.putString(ART, "local-" + pixels.width + "-" + checksum)
            if (artwork is AdaptiveIconDrawable) Icon.createWithAdaptiveBitmap(pixels) else Icon.createWithBitmap(pixels)
        } else {
            extras.putString(ART, style.name + "-bundled")
            Icon.createWithResource(context, style.icon)
        }
        return ShortcutInfo.Builder(context, ID)
            .setShortLabel(context.getString(style.label))
            .setIcon(icon)
            .setActivity(component)
            .setIntent(Intent.makeMainActivity(component))
            .setExtras(extras)
            .build()
    }

    private fun ShortcutManager.size() = minOf(iconMaxWidth, iconMaxHeight).coerceIn(48, 288)

    fun pin(context: Context): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported || LauncherStyle.current(context) != LauncherStyle.Spotify) return false
        val artwork = source(context.packageManager) ?: return false
        val shortcut = build(context, LauncherStyle.Spotify, artwork, manager.size())
        val requested = manager.requestPinShortcut(shortcut, null)
        if (requested) schedule(context)
        return requested
    }

    private fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<LauncherIconWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(ID, ExistingPeriodicWorkPolicy.KEEP, work)
    }

    internal fun changed(previous: ShortcutInfo, next: ShortcutInfo) =
        previous.activity != next.activity || previous.extras?.getString(ART) != next.extras?.getString(ART)

    /** Never pin silently. An unpinned shortcut or switching back to Simply Sound stops polling. */
    @Synchronized
    fun refresh(context: Context, fromWorker: Boolean = false): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        val previous = manager.pinnedShortcuts.firstOrNull { it.id == ID }
        if (previous == null) {
            if (fromWorker) WorkManager.getInstance(context).cancelUniqueWork(ID)
            return false
        }
        val style = LauncherStyle.current(context)
        val follow = style == LauncherStyle.Spotify
        val next = build(context, style, if (follow) source(context.packageManager) else null, manager.size())
        if (changed(previous, next) && !manager.updateShortcuts(listOf(next))) return false
        if (!follow) WorkManager.getInstance(context).cancelUniqueWork(ID)
        else if (!fromWorker) schedule(context)
        return true
    }
}

class LauncherIconWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Launchers can be temporarily unavailable while the user profile is locked.
        runCatching { LauncherShortcut.refresh(applicationContext, fromWorker = true) }
        return Result.success()
    }
}
