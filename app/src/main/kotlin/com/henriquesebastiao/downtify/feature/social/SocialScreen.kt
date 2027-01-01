package com.henriquesebastiao.downtify.feature.social

import com.henriquesebastiao.downtify.ui.navigation.coverLink
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.navigation.DrawerDestination
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialScreen(
    page: DrawerDestination,
    model: SocialViewModel,
    back: () -> Unit,
    openProfile: (Int) -> Unit = {},
    openRoom: () -> Unit = {},
    onRecent: (RecentContext) -> Unit = {},
) {
    if (page == DrawerDestination.Friends) {
        FriendsScreen(model, back, openProfile, openRoom)
        return
    }
    val recent by model.recents.collectAsStateWithLifecycle()
    LaunchedEffect(page) {
        snapshotFlow { model.busy }.first { !it }
        model.clearMessage()
    }
    SoundScaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader(stringResource(page.label), onBack = back, backLabel = stringResource(R.string.action_back))
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp).plusBottomBars(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (recent.isEmpty()) item { Text("Albums, playlists and artists you play will appear here.") }
            items(recent, key = { it.key }) { entry ->
                val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                MusicRow(entry.title.ifBlank { entry.type.name }, date.format(Date(entry.playedAt)), entry.coverTrackId, entry.key) {
                    onRecent(entry)
                }
            }
        }
    }
}

@Composable
internal fun MusicRow(title: String, subtitle: String, cover: String?, coverKey: String? = null, click: () -> Unit) {
    val link = coverLink(coverKey, click)
    Surface(onClick = link.open, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(LocalCoverUrls.current.track(cover), null, link.artwork.size(44.dp))
            Column(Modifier.padding(horizontal = 12.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
