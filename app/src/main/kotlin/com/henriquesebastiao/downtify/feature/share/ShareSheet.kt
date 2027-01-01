package com.henriquesebastiao.downtify.feature.share

import android.widget.Toast
import com.henriquesebastiao.downtify.core.data.settings.Look
import com.henriquesebastiao.downtify.feature.settings.opaque
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.feature.social.Avatar
import com.henriquesebastiao.downtify.ui.common.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ShareHost(model: ShareViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val owner by model.session.collectAsStateWithLifecycle()
    var target by remember(owner) { mutableStateOf<MusicShare?>(null) }
    CompositionLocalProvider(
        LocalShare provides { target = it }, LocalShareServer provides owner?.baseUrl.orEmpty(), content = content,
    )
    val item = target ?: return
    val session = owner ?: return
    key(session, item) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var people by remember { mutableStateOf(emptyList<Person>()) }
        var apps by remember { mutableStateOf(emptyList<ShareApp>()) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { apps = installedApps(context) }
        LaunchedEffect(Unit) {
            try {
                people = model.friends(session)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Link sharing remains available offline and on servers without chat.
            }
        }
        PuffSheet({ if (!busy) target = null }) {
            ShareContent(item, people, apps, busy, error,
                close = { target = null },
                copy = { copyLink(context, item.link(session.baseUrl)); target = null },
                external = { app ->
                    if (shareExternally(context, item.text(session.baseUrl), app)) target = null
                    else error = "No sharing app available. Try copying instead."
                },
                send = { friend ->
                    if (!busy) {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                model.send(session, item, friend)
                                Toast.makeText(context, "Sent to " + friend.name, Toast.LENGTH_SHORT).show()
                                target = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (problem: ShareProblem) {
                                error = problem.message
                            } catch (_: Exception) {
                                error = "Couldn’t send. Check your connection and try again."
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
internal fun ShareContent(
    item: MusicShare, people: List<Person>, apps: List<ShareApp>, busy: Boolean, error: String?,
    close: () -> Unit, copy: () -> Unit, external: (ShareApp?) -> Unit, send: (Person) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val friends = remember(people) { recentFriends(people) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selected by remember(friends) { mutableStateOf<Person?>(null) }
    val focus = LocalFocusManager.current
    val inset = PaddingValues(horizontal = 12.dp)
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val shape = RoundedCornerShape(14.dp)
            val covers = LocalCoverUrls.current
            val list = item.collection?.playlist
            if (item.kind == ShareKind.Look) {
                LookArtwork(remember(item.id) { Look.parseCode(item.id) } ?: Look(), Modifier.size(56.dp))
            } else if (list != null) {
                PlaylistArtwork(mosaicIds(list, item.collection.tracks.asSequence()), covers.playlist(list, null),
                    shape, Modifier.size(56.dp), 150)
            } else {
                CollectionArtwork(item.coverUrl ?: covers.track(item.coverId), emptyList(), shape, Modifier.size(56.dp),
                    if (item.kind == ShareKind.Album) DowntifyIcons.Album else DowntifyIcons.Song)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(item.kind.label, item.detail).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = close, enabled = !busy) { Icon(painterResource(DowntifyIcons.Close), "Close sharing") }
        }
        if (friends.isNotEmpty()) {
            ShareDivider()
            if (searching) {
                val requester = remember { FocusRequester() }
                TextField(query, { query = it; selected = null },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).focusRequester(requester),
                    singleLine = true, enabled = !busy, shape = CircleShape,
                    placeholder = { Text("Search friends") },
                    leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
                    trailingIcon = {
                        IconButton(onClick = { searching = false; query = "" }) {
                            Icon(painterResource(DowntifyIcons.Close), "Close search")
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ))
                LaunchedEffect(Unit) { requester.requestFocus() }
                Spacer(Modifier.height(12.dp))
            }
            val results = remember(friends, query) { recentFriends(friends, query) }
            if (results.isEmpty()) Text("No matching friends", Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                color = scheme.onSurfaceVariant)
            key(query, searching) {
                LazyRow(contentPadding = inset) {
                    if (!searching) item {
                        ShareTile("Search", !busy, { searching = true }) { RoundIcon(DowntifyIcons.Search) }
                    }
                    items(results, key = { it.id }) { person ->
                        ShareTile(person.name, !busy, {
                            focus.clearFocus()
                            selected = if (selected == person) null else person
                        }) {
                            Avatar(person.name, person.avatar, 54.dp)
                            if (selected == person) {
                                Icon(painterResource(DowntifyIcons.CheckCircle), "Selected",
                                    Modifier.align(Alignment.BottomEnd).size(22.dp).background(scheme.surfaceContainerLow, CircleShape),
                                    tint = scheme.primary)
                            }
                        }
                    }
                }
            }
            selected?.let { person ->
                if (item.kind == ShareKind.Playlist && item.catalogUrl == null) {
                    Text("Sending gives this friend access to the playlist.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Button(onClick = { send(person) }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 48.dp)) {
                    Text(if (busy) "Sending…" else "Send to " + person.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        error?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = scheme.error) }
        ShareDivider()
        LazyRow(contentPadding = inset) {
            item { ShareTile(if (item.kind == ShareKind.Look) "Copy code" else "Copy link", !busy, copy) { RoundIcon(com.henriquesebastiao.downtify.R.drawable.ic_share_link) } }
            items(apps, key = { it.packageName }) { app ->
                ShareTile(app.label, !busy, { external(app) }) {
                    Image(app.icon, null, Modifier.size(54.dp).clip(CircleShape))
                }
            }
            item { ShareTile("More", !busy, { external(null) }) { RoundIcon(DowntifyIcons.MoreVert) } }
        }
    }
}

@Composable
private fun ShareDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun ShareTile(label: String, enabled: Boolean, click: () -> Unit, icon: @Composable BoxScope.() -> Unit) {
    Column(Modifier.width(78.dp).clip(RoundedCornerShape(18.dp)).clickable(enabled = enabled, onClick = click)
        .padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center, content = icon)
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundIcon(icon: Int) {
    Box(Modifier.size(54.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(25.dp))
    }
}

@Composable
internal fun LookArtwork(look: Look, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val gradient = androidx.compose.ui.graphics.Brush.linearGradient(listOf(
        look.accent?.opaque() ?: colors.primary, look.secondary?.opaque() ?: colors.secondary,
    ))
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(gradient), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = colors.surface) {
            Icon(painterResource(DowntifyIcons.Palette), null, Modifier.padding(5.dp).size(20.dp))
        }
    }
}
