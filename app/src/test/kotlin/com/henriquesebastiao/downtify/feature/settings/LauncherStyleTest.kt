package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [32, 34])
class LauncherStyleTest {
    @Test
    fun switchingKeepsMediaSearchWithoutRegisteringPairingLinks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        fun verify(expected: LauncherStyle) {
            assertEquals(expected, LauncherStyle.current(context))
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
            val launcher = pm.queryIntentActivities(intent, 0).single().activityInfo
            assertEquals(expected.component(context).className, launcher.name)
            assertEquals(MainActivity::class.java.name, launcher.targetActivity)
            assertEquals(context.getString(expected.label), launcher.loadLabel(pm).toString())
            assertEquals(expected.icon, launcher.iconResource)
            val pair = Intent(Intent.ACTION_VIEW, Uri.parse("downtify://pair")).setPackage(context.packageName)
            val media = Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").setPackage(context.packageName)
            assertEquals(0, pm.queryIntentActivities(pair, 0).size)
            assertEquals(MainActivity::class.java.name, pm.queryIntentActivities(media, 0).single().activityInfo.name)
        }
        verify(LauncherStyle.SimplySound)
        LauncherStyle.entries.forEach { style ->
            style.activate(context)
            verify(style)
        }
        LauncherStyle.SimplySound.activate(context)
        verify(LauncherStyle.SimplySound)
    }
}
