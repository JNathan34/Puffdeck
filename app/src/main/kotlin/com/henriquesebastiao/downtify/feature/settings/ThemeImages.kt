package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.compositionLocalOf
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.RequestBody.Companion.asRequestBody

internal val LocalThemeImages = compositionLocalOf<ThemeImages?> { null }
internal val LocalSyncedPhotos = compositionLocalOf { emptySet<String>() }

private const val MAX_BYTES = 16L * 1024 * 1024

@Singleton
class ThemeImages @Inject constructor(
    @ApplicationContext context: Context,
    private val sessions: SessionStore,
    private val factory: ApiFactory,
) {
    private val dir = context.photoDirectory()
    private val downloads = Mutex()

    private fun file(name: String): File {
        require(name.matches(Regex("[a-f0-9-]{36}\\.(jpg|gif|webp)")))
        return File(dir, name)
    }

    // Explicit Apply only. Never infer upload consent from a server document.
    suspend fun upload(names: Set<String>) = withContext(Dispatchers.IO) {
        val session = requireNotNull(sessions.current)
        require(session.accountId > 0)
        for (name in names) {
            val source = file(name)
            require(source.length() in 1..MAX_BYTES)
            check(sessions.current?.token == session.token)
            factory.account(session.baseUrl).uploadWallpaper(session, session.accountId, name, source.asRequestBody())
        }
        check(sessions.current?.token == session.token)
    }

    // Only fetch a saved background when it is actually displayed. The original
    // animation and a still for battery saver are both cached on this phone.
    suspend fun restore(name: String) = withContext(Dispatchers.IO) {
        downloads.withLock {
            val target = file(name)
            val poster = file(name.posterName())
            if (target.isFile && poster.isFile) return@withLock
            val session = requireNotNull(sessions.current)
            val api = factory.account(session.baseUrl)
            dir.mkdirs()
            val temp = File.createTempFile("theme", ".tmp", dir)
            try {
                api.wallpaper(session, session.accountId, name).use { response ->
                    val length = response.contentLength()
                    require(length == -1L || length in 1..MAX_BYTES)
                    temp.outputStream().use { output ->
                        val input = response.byteStream()
                        var total = 0L
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_BYTES)
                            output.write(buffer, 0, count)
                        }
                        check(total > 0 && (length == -1L || total == length))
                    }
                }
                check(sessions.current?.token == session.token)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(temp.path, options)
                require(options.outWidth > 0 && options.outHeight > 0)
                require(options.outWidth.toLong() * options.outHeight <= 6_000_000)
                require(options.outMimeType == when (target.extension) {
                    "gif" -> "image/gif"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                })
                if (poster != target) {
                    options.inJustDecodeBounds = false
                    options.inSampleSize = if (maxOf(options.outWidth, options.outHeight) > 1600) 2 else 1
                    val still = requireNotNull(BitmapFactory.decodeFile(temp.path, options))
                    try {
                        poster.outputStream().use { check(still.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
                    } finally {
                        still.recycle()
                    }
                }
                check(temp.renameTo(target))
            } finally {
                temp.delete()
            }
        }
    }
}
