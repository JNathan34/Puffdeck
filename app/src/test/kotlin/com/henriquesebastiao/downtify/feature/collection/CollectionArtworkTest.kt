package com.henriquesebastiao.downtify.feature.collection

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.CollectionArtwork
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
class CollectionArtworkTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun originalWinsAndMissingOrBrokenImagesUseFourDistinctTiles() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val files = (colors + Color.MAGENTA).map { color ->
            val file = File.createTempFile("swatch", ".png", context.cacheDir)
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            file
        }
        val urls = files.map { it.absolutePath }
        val cover = mutableStateOf<String?>(urls.last())
        try {
            compose.setContent {
                DowntifyTheme {
                    CollectionArtwork(
                        cover.value, listOf("", urls.first()) + urls, RectangleShape,
                        Modifier.size(96.dp).testTag("art"), DowntifyIcons.Playlist,
                    )
                }
            }
            fun expect(expected: List<Int>) {
                compose.waitUntil(timeoutMillis = 5000) {
                    val bitmap = compose.onNodeWithTag("art").captureToImage().asAndroidBitmap()
                    listOf(24 to 24, 72 to 24, 24 to 72, 72 to 72).map { (x, y) ->
                        bitmap.getPixel(x, y)
                    } == expected
                }
            }
            expect(List(4) { Color.MAGENTA })
            cover.value = null
            expect(colors)
            cover.value = urls.last()
            expect(List(4) { Color.MAGENTA })
            cover.value = File(context.cacheDir, "missing-cover.png").absolutePath
            expect(colors)
        } finally {
            files.forEach { it.delete() }
        }
    }
}
