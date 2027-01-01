package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.PlaylistImport
import com.henriquesebastiao.downtify.core.network.dto.PlaylistBatchDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto

// The web client compares source titles with the names used for exported M3U files.
private val invalid = Regex("""[\\/:*?"<>|\x00-\x1f]""")
private val spaces = Regex("""[\s\p{Z}]+""")
private fun key(name: String) = name.replace(invalid, "").replace(spaces, " ")
    .trim().trim('.').trim().lowercase()

internal fun playlistImports(
    lists: List<PlaylistDto>,
    reports: List<PlaylistBatchDto>,
): Map<String, PlaylistImport> {
    val byName = reports.filter { it.expected > 0 && it.name.isNotBlank() }.groupBy { key(it.name) }
    return buildMap {
        for (list in lists) {
            if (list.liked || list.manual || !list.mine) continue
            val matches = byName[key(list.name)] ?: continue
            val batch = matches.singleOrNull() ?: matches.singleOrNull { it.name == list.name } ?: continue
            put(list.name, PlaylistImport(batch.downloaded.coerceIn(0, batch.expected), batch.expected, batch.active > 0))
        }
    }
}
