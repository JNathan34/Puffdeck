package com.henriquesebastiao.downtify.core.data.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class Backdrop { Solid, Gradient, Aurora, Waves, Stars, Photo }

@Serializable
data class Look(
    val accent: Int? = null,
    val secondary: Int? = null,
    val canvas: Int? = null,
    val cards: Int? = null,
    val backdrop: Backdrop = Backdrop.Solid,
    val photo: String? = null,
    val strength: Int = 65,
    val speed: Int = 45,
    val rounding: Int = 100,
    val textSize: Int = 100,
    val coverColors: Boolean = true,
) {
    fun safe() = copy(
        strength = strength.coerceIn(0, 100),
        speed = speed.coerceIn(0, 100),
        rounding = rounding.coerceIn(0, 150),
        textSize = textSize.coerceIn(85, 120),
        photo = photo?.takeIf { it.matches(Regex("[a-f0-9-]{36}\\.(jpg|gif|webp)")) },
    )

    // Public share codes never include personal wallpaper references.
    fun shareCode(): String = "SS1:" + Json.encodeToString(copy(
        photo = null, backdrop = if (backdrop == Backdrop.Photo) Backdrop.Solid else backdrop,
    ))

    companion object {
        fun parseCode(text: String): Look? {
            val code = text.trim()
            if (!code.startsWith("SS1:") || code.length > 1024) return null
            return runCatching {
                Json.decodeFromString<Look>(code.substring(4)).safe().takeIf {
                    it.photo == null && it.backdrop != Backdrop.Photo
                }
            }.getOrNull()
        }
    }
}

@Serializable
data class LookBook(
    val active: Look = Look(),
    val saved: Map<String, Look> = emptyMap(),
    val syncedPhotos: Set<String> = emptySet(),
) {
    fun referencedOnly(): LookBook {
        val photos = (saved.values + active).mapNotNull { it.safe().photo }.toSet()
        return copy(syncedPhotos = syncedPhotos.intersect(photos))
    }

    fun encode() = Json.encodeToString(this)

    companion object {
        private val reader = Json { ignoreUnknownKeys = true }

        fun read(value: String?): LookBook {
            if (value == null) return LookBook()
            return runCatching {
                val book = reader.decodeFromString<LookBook>(value)
                LookBook(book.active.safe(), book.saved.mapValues { it.value.safe() }, book.syncedPhotos).referencedOnly()
            }.getOrDefault(LookBook())
        }
    }
}
