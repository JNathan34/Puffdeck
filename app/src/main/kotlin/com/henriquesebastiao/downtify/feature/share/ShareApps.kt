package com.henriquesebastiao.downtify.feature.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ShareApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val acceptsText: Boolean = true,
)

internal fun shareIntent(text: String, packageName: String? = null) =
    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(packageName)

internal fun shortcuts(installed: Set<String>, sms: String?) = listOfNotNull(
    if ("com.whatsapp" in installed) "com.whatsapp" else "com.whatsapp.w4b",
    "com.snapchat.android", sms, "org.telegram.messenger",
    "com.facebook.orca", "com.discord", "com.whatsapp.w4b", "org.thoughtcrime.securesms",
).distinct().filter { it in installed }

@Suppress("DEPRECATION")
internal suspend fun installedApps(context: Context): List<ShareApp> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val available = pm.queryIntentActivities(shareIntent(""), PackageManager.MATCH_DEFAULT_ONLY)
        .filter { it.activityInfo.exported && it.activityInfo.enabled }.map { it.activityInfo.packageName }.toSet()
    val sms = Telephony.Sms.getDefaultSmsPackage(context)
    val snapchat = "com.snapchat.android"
    val targets = if (pm.getLaunchIntentForPackage(snapchat) != null) available + snapchat else available
    shortcuts(targets, sms).mapNotNull { pkg ->
        runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            ShareApp(pkg, if (pkg == sms) "Messages" else info.loadLabel(pm).toString(),
                info.loadIcon(pm).toBitmap(168, 168).asImageBitmap(), pkg in available)
        }.getOrNull()
    }
}

internal fun copyLink(context: Context, link: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Simply Sound", link))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, if (link.startsWith("SS1:")) "Theme code copied" else "Link copied", Toast.LENGTH_SHORT).show()
}

internal fun shareExternally(context: Context, text: String, app: ShareApp?): Boolean {
    fun launch(intent: Intent) = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
    if (app != null) {
        if (app.acceptsText && launch(shareIntent(text, app.packageName))) return true
        // Some Snapchat builds only register media handlers. Keep a pasteable link in that case.
        if (app.packageName == "com.snapchat.android") {
            context.packageManager.getLaunchIntentForPackage(app.packageName)?.let { intent ->
                copyLink(context, text.substringAfterLast('\n'))
                if (launch(intent)) return true
            }
        }
    }
    return launch(Intent.createChooser(shareIntent(text), null))
}
