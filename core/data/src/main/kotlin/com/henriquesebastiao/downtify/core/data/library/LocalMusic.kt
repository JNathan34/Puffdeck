package com.henriquesebastiao.downtify.core.data.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.henriquesebastiao.downtify.core.data.offline.OfflineAudio
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal fun ByteArray.localHex() = joinToString("") { "%02x".format(it) }

internal fun Session.musicOwner(): String {
    return MessageDigest.getInstance("SHA-256").digest(accountOwner.toByteArray()).localHex()
}

@Singleton
class LocalMusic @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessions: SessionStore,
    private val apis: ApiFactory,
) {
    private val changes = MutableStateFlow(0)
    private val lock = Mutex()
    private fun directory(session: Session) = File(context.noBackupFilesDir, "music/" + session.musicOwner())
    private val validId = Regex("device-[a-f0-9]{64}")
    val tracks = sessions.session.combine(changes) { session, _ ->
        if (session == null) emptyList() else lock.withLock {
            val dir = directory(session)
            dir.listFiles().orEmpty().filter { it.extension == "json" && validId.matches(it.nameWithoutExtension) }
                .mapNotNull { runCatching { read(dir, it.nameWithoutExtension) }.getOrNull() }
                .sortedByDescending { it.added }
        }
    }.flowOn(Dispatchers.IO)

    fun audio(id: String): OfflineAudio? {
        if (!validId.matches(id)) return null
        val dir = directory(sessions.current ?: return null)
        val file = File(dir, id)
        if (!file.isFile) return null
        return OfflineAudio(Uri.fromFile(file), file.path, file.length(), file.lastModified())
    }

    private fun metadata(dir: File, id: String): JSONObject {
        require(validId.matches(id))
        return JSONObject(File(dir, "$id.json").readText())
    }

    private fun save(dir: File, id: String, data: JSONObject) {
        val temp = File.createTempFile("index", ".part", dir)
        try {
            temp.writeText(data.toString())
            Files.move(temp.toPath(), File(dir, "$id.json").toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        changes.update { it + 1 }
    }

    private fun read(dir: File, id: String): Track {
        val data = metadata(dir, id)
        val file = File(dir, id)
        check(file.isFile)
        val artist = data.getString("artist")
        val lists = data.optJSONArray("lists") ?: JSONArray()
        return Track(id, data.getString("name"), data.getString("title"), artist, listOf(artist),
            "Local Files", "On this device", "local-files", "local-" + artist, 0, "",
            data.getDouble("duration"), data.getString("codec"), 0, 0, 0, file.length(),
            file.lastModified() / 1000, false, (0 until lists.length()).map { lists.getString(it) })
    }

    fun owner() = checkNotNull(sessions.current)

    suspend fun add(uri: Uri, session: Session = checkNotNull(sessions.current)): Track = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && uri.authority != null)
        require(context.packageManager.resolveContentProvider(checkNotNull(uri.authority), 0)?.packageName != context.packageName)
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.substringAfterLast('/')?.take(250).orEmpty().ifBlank { "Audio" }
        val dir = directory(session).apply { mkdirs() }
        val temp = File.createTempFile("incoming", ".part", dir)
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            checkNotNull(resolver.openInputStream(uri)).use { input ->
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 1024L * 1024 * 1024)
                        hash.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            val id = "device-" + hash.digest().localHex()
            val media = MediaMetadataRetriever()
            val data = try {
                media.setDataSource(temp.path)
                fun tag(key: Int) = media.extractMetadata(key)?.trim().orEmpty()
                val duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLong()
                require(duration > 0 && tag(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" &&
                    tag(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes")
                JSONObject().put("name", name).put("duration", duration / 1000.0)
                    .put("codec", tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).substringAfter('/'))
                    .put("title", tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { name.substringBeforeLast('.') })
                    .put("artist", tag(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifBlank { "Unknown artist" })
            } finally {
                media.release()
            }
            lock.withLock {
                check(session == sessions.current)
                val file = File(dir, id)
                if (!file.exists()) check(temp.renameTo(file))
                if (!File(dir, "$id.json").exists()) save(dir, id, data)
                read(dir, id)
            }
        } finally {
            temp.delete()
        }
    }

    suspend fun remove(track: Track) = withContext(Dispatchers.IO) {
        lock.withLock {
            val dir = directory(owner())
            require(validId.matches(track.id))
            check(File(dir, track.id).delete())
            File(dir, track.id + ".json").delete()
            changes.update { it + 1 }
        }
    }

    suspend fun attach(session: Session, ids: List<String>, name: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(session == sessions.current)
            val dir = directory(session)
            for (id in ids) {
                val track = read(dir, id)
                if (name !in track.playlists) {
                    save(dir, id, metadata(dir, id).put("lists", JSONArray(track.playlists + name)))
                }
            }
        }
    }

    suspend fun upload(track: Track) = withContext(Dispatchers.IO) {
        val session = checkNotNull(sessions.current)
        val file = File(checkNotNull(audio(track.id)).path)
        check(file.length() <= 96L * 1024 * 1024)
        check(session == sessions.current)
        val result = apis.createWebPatient(session.baseUrl).importAudio(session, "device", "local",
            "device", null, track.file, file.asRequestBody("application/octet-stream".toMediaType()))
        check(session == sessions.current)
        result.getValue("title").jsonPrimitive.content
    }
}
