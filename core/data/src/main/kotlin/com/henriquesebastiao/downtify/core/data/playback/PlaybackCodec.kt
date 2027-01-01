package com.henriquesebastiao.downtify.core.data.playback

import com.henriquesebastiao.downtify.core.data.db.PlaybackStateEntity
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.PlaybackSnapshot
import com.henriquesebastiao.downtify.core.model.SavedPlaybackItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal object PlaybackCodec {
    // Large queues share one compressed value so even a long playlist fits a SQLite cursor.
    private fun pack(value: String): String {
        if (value.length < 4096) return value
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(out).use { it.write(value.toByteArray()) }
        return buildJsonObject { put("gzip", android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)) }.toString()
    }

    private fun unpack(data: String): JsonObject {
        val envelope = Json.parseToJsonElement(data).jsonObject
        val bytes = envelope.text("gzip") ?: return envelope
        val input = android.util.Base64.decode(bytes, android.util.Base64.NO_WRAP).inputStream()
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPInputStream(input).use {
            val buffer = ByteArray(8192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                require(out.size() + count <= 32 * 1024 * 1024)
                out.write(buffer, 0, count)
            }
        }
        return Json.parseToJsonElement(out.toString("UTF-8")).jsonObject
    }

    // The account queue stores media identities, never the phone's directory or bearer token.
    fun cloud(state: PlaybackSnapshot?): String {
        if (state == null) return "{}"
        val row = encode("", state)
        return pack(buildJsonObject {
            put("items", Json.parseToJsonElement(row.items))
            put("index", row.currentIndex)
            put("position", row.positionMs)
            put("shuffle", row.shuffle)
            put("order", JsonArray(row.shuffleOrder.map(::JsonPrimitive)))
            put("repeat", row.repeatMode)
            put("speed", row.speed)
            put("type", row.contextType)
            put("id", row.contextId)
            put("title", row.contextTitle)
        }.toString())
    }

    fun restore(owner: String, data: String): PlaybackSnapshot? = runCatching {
        val row = unpack(data)
        decode(PlaybackStateEntity(owner = owner, items = row.getValue("items").toString(),
            currentIndex = row.text("index")!!.toInt(), positionMs = row.text("position")!!.toLong(),
            shuffle = row.text("shuffle").toBoolean(), shuffleOrder = (row.getValue("order") as JsonArray)
                .map { it.jsonPrimitive.content }, repeatMode = row.text("repeat")!!.toInt(),
            speed = row.text("speed")!!.toFloat(), contextType = row.text("type"), contextId = row.text("id"),
            contextTitle = row.text("title")))
    }.getOrNull()


    fun encode(owner: String, state: PlaybackSnapshot): PlaybackStateEntity = PlaybackStateEntity(
        owner = owner,
        items = JsonArray(state.items.map(::encodeItem)).toString(),
        currentIndex = state.index,
        positionMs = state.positionMs,
        shuffle = state.shuffle,
        shuffleOrder = state.shuffleOrder.map(Int::toString),
        repeatMode = state.repeatMode,
        speed = state.speed,
        contextType = state.context?.type?.name,
        contextId = state.context?.refId,
        contextTitle = state.context?.title,
    )

    fun decode(row: PlaybackStateEntity): PlaybackSnapshot? = try {
        val items = (Json.parseToJsonElement(row.items) as? JsonArray)?.map { decodeItem(it.jsonObject) }
        items?.let {
            PlaybackSnapshot(
                items = it,
                index = row.currentIndex,
                positionMs = row.positionMs,
                shuffle = row.shuffle,
                shuffleOrder = row.shuffleOrder.mapNotNull(String::toIntOrNull),
                repeatMode = row.repeatMode,
                speed = row.speed,
                context = PlaybackContextType.entries.firstOrNull { type ->
                    type.name == row.contextType
                }?.let { type ->
                    PlaybackContext(type, row.contextId.orEmpty(), row.contextTitle.orEmpty())
                },
            ).validated()
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IllegalStateException) {
        null
    }

    private fun encodeItem(item: SavedPlaybackItem): JsonObject = buildJsonObject {
        put("id", item.mediaId)
        put("title", item.title)
        put("artist", item.artist)
        put("album", item.album)
        put("duration", item.durationMs)
        put("cover", item.hasCover)
        put("queued", item.queued)
        item.videoId?.let { put("video", it) }
        item.rawSong?.let { put("raw", it) }
        item.episodeId?.let { put("episode", it) }
        item.showId?.let { put("show", it) }
        item.episodeFile?.let { put("file", it) }
        item.artworkUrl?.let { put("art", it) }
    }

    private fun decodeItem(json: JsonObject): SavedPlaybackItem = SavedPlaybackItem(
        mediaId = json.text("id").orEmpty(),
        title = json.text("title").orEmpty(),
        artist = json.text("artist").orEmpty(),
        album = json.text("album").orEmpty(),
        durationMs = json["duration"]?.jsonPrimitive?.longOrNull ?: 0,
        hasCover = json["cover"]?.jsonPrimitive?.booleanOrNull ?: false,
        queued = json["queued"]?.jsonPrimitive?.booleanOrNull ?: false,
        videoId = json.text("video"),
        rawSong = json.text("raw"),
        episodeId = json["episode"]?.jsonPrimitive?.longOrNull,
        showId = json["show"]?.jsonPrimitive?.longOrNull,
        episodeFile = json.text("file"),
        artworkUrl = json.text("art"),
    )

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}
