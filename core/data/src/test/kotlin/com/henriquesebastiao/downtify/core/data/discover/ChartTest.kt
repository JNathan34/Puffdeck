package com.henriquesebastiao.downtify.core.data.discover

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartTest {
    @Test fun chartKeepsProviderOrderAndFiltersLocalOrDuplicateRows() {
        val chart = parseChart(Json.parseToJsonElement("""
            {"tracks":[
                {"song_id":"deezer-9","name":"First","artists":["Artist"]},
                {"song_id":"local-2","name":"Local","artist":"Server"},
                {"song_id":"deezer-9","name":"Duplicate","artist":"Artist"},
                {"song_id":"deezer-4","name":"Second","artist":"Artist"},
                {"song_id":"deezer-6","artist":"Incomplete"}
            ],"artists":[{"artist_id":"12","name":"Artist","cover_url":"cover"}]}
        """).jsonObject)
        assertEquals(listOf("First", "Second"), chart.tracks.map { it.title })
        assertEquals("cover", chart.artists.single().coverUrl)
        assertEquals(Chart(), parseChart(Json.parseToJsonElement("{}").jsonObject))
    }
}
