package com.henriquesebastiao.downtify.feature.settings

import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.feature.share.LocalShare
import com.henriquesebastiao.downtify.feature.share.MusicShare
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.data.settings.*
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal val presets = linkedMapOf(
    "Original" to Look(),
    "Borealis" to Look(0x53F4BE, 0x9474FA, 0x061819, 0x133033, Backdrop.Aurora, coverColors = false),
    "Supernova" to Look(0xCCAAFF, 0x7658FA, 0x100B20, 0x251E3D, Backdrop.Stars, coverColors = false),
    "Sunset" to Look(0xFFAB76, 0xF64981, 0x210F19, 0x38202A, Backdrop.Waves, coverColors = false),
    "Blue hour" to Look(0x86C9FF, 0x4376FF, 0x061121, 0x152942, Backdrop.Gradient, rounding = 55, coverColors = false),
    "Mono" to Look(0xFFFFFF, 0xBEC1C8, 0, 0x202020, rounding = 25, coverColors = false),
    "Matcha" to Look(0x27542D, 0xA4BD47, 0xF3F8E8, 0xE1EACC, Backdrop.Waves, strength = 42, speed = 0, coverColors = false),
    "Rosewater" to Look(0x96214D, 0xCA57AF, 0xFFF5F6, 0xFBE2ED, Backdrop.Aurora, coverColors = false),
)

private enum class Panel { Looks, Colours, Background, Style }
private enum class Prompt { Save, Import, Delete, Discard }
private val bookSaver = Saver<LookBook, String>(save = { it.encode() }, restore = { LookBook.read(it) })

@Composable
internal fun ThemeStudio(settings: UserSettings, save: (LookBook) -> Unit, close: () -> Unit) {
    var book by rememberSaveable(stateSaver = bookSaver) { mutableStateOf(settings.looks) }
    var panel by rememberSaveable { mutableStateOf(Panel.Looks) }
    var prompt by rememberSaveable { mutableStateOf<Prompt?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val share = LocalShare.current
    val images = LocalThemeImages.current
    val scope = rememberCoroutineScope()
    var uploading by remember { mutableStateOf(false) }
    var uploadFailed by remember { mutableStateOf(false) }
    val look = book.active
    val update: (Look) -> Unit = { book = book.copy(active = it) }
    val back: () -> Unit = { if (book == settings.looks) close() else prompt = Prompt.Discard }
    BackHandler { if (!uploading) back() }
    LaunchedEffect(Unit) {
        val all = settings.looks.saved.values + book.saved.values + listOf(look, settings.looks.active)
        cleanWallpapers(context, all.mapNotNull { it.photo }.toSet())
    }
    if (prompt == Prompt.Save || prompt == Prompt.Import) {
        val saving = prompt == Prompt.Save
        val name = input.trim()
        val imported = if (saving) null else Look.parseCode(input)
        val error = when {
            saving && name in book.saved -> "Choose a different name."
            saving && book.saved.size >= 24 -> "Delete a saved look to make space."
            !saving && name.isNotEmpty() && imported == null -> "Enter a Simply Sound theme code."
            else -> null
        }
        BackHandler { prompt = null }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(if (saving) "Save look" else "Import look", style = MaterialTheme.typography.headlineSmall)
                    LookPreview(settings, imported ?: look)
                    OutlinedTextField(
                        value = input, onValueChange = { input = it.take(if (saving) 36 else 2048) },
                        label = { Text(if (saving) "Look name" else "Theme code") },
                        singleLine = true, isError = error != null, modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text(error ?: if (saving) "Tap Apply to keep your changes." else "Paste a code to preview the colours.") },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { prompt = null }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(enabled = name.isNotEmpty() && error == null, modifier = Modifier.weight(1f), onClick = {
                            if (saving) {
                                book = book.copy(saved = book.saved + (name to look))
                                panel = Panel.Looks
                            } else imported?.let { update(it) }
                            prompt = null
                        }) { Text(if (saving) "Save" else "Use look") }
                    }
                }
            }
        }
        return
    }
    val compact = LocalConfiguration.current.screenHeightDp < 540
    val narrow = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale < 358
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(painterResource(DowntifyIcons.Back), "Back") }
                    Text("Theme studio", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { update(Look()) }) { Text("Reset") }
                }
                if (!compact) LookPreview(settings, look)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Panel.entries.forEach { tab ->
                        val selected = panel == tab
                        Box(Modifier.heightIn(min = 52.dp).clip(CircleShape)
                            .selectable(selected, role = Role.Tab) { panel = tab }, contentAlignment = Alignment.Center) {
                            Text(if (narrow && tab == Panel.Background) "Scene" else tab.name,
                                style = if (narrow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                modifier = Modifier.background(if (selected) colors.primaryContainer else Color.Transparent, CircleShape)
                                    .padding(horizontal = if (narrow) 7.dp else 10.dp, vertical = 9.dp))
                        }
                    }
                }
                key(panel) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (compact) LookPreview(settings, look)
                        when (panel) {
                            Panel.Looks -> {
                                if (book.saved.isNotEmpty()) {
                                    Heading("My looks")
                                    book.saved.forEach { (name, item) ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            LookTile(name, item, item == look, Modifier.weight(1f)) { update(item) }
                                            IconButton(onClick = { input = name; prompt = Prompt.Delete }) {
                                                Icon(painterResource(DowntifyIcons.Delete), "Delete $name")
                                            }
                                        }
                                    }
                                    Heading("Presets")
                                }
                                presets.entries.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { (name, item) ->
                                            LookTile(name, item, item == look, Modifier.weight(1f)) { update(item) }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton(
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(8.dp),
                                        onClick = {
                                            val name = book.saved.entries.firstOrNull { it.value == look }?.key
                                                ?: presets.entries.firstOrNull { it.value == look }?.key ?: "Custom look"
                                            share(MusicShare.look(look, name))
                                        },
                                    ) {
                                        Icon(painterResource(R.drawable.ic_player_share), null, Modifier.size(19.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Share look")
                                    }
                                    OutlinedButton(modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(8.dp), onClick = { input = ""; prompt = Prompt.Import }) {
                                        Text("Import code")
                                    }
                                }
                                if (look.backdrop == Backdrop.Photo) Note("Shared looks never include your image.")
                            }
                            Panel.Colours -> ColourPanel(look, update)
                            Panel.Background -> {
                                BackgroundPanel(look, update)
                                val image = look.photo
                                if (images != null && look.backdrop == Backdrop.Photo && image != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(end = 14.dp)) {
                                            Heading("Sync this image")
                                            Note("Save a private copy on your server for your other Android devices.")
                                        }
                                        Switch(image in book.syncedPhotos, { enabled ->
                                            uploadFailed = false
                                            book = book.copy(syncedPhotos = if (enabled) book.syncedPhotos + image
                                                else book.syncedPhotos - image)
                                        }, modifier = Modifier.semantics { contentDescription = "Sync this image" })
                                    }
                                }
                            }
                            Panel.Style -> {
                                Range("Text size", look.textSize, 85..120) { update(look.copy(textSize = it)) }
                                Range("Rounded corners", look.rounding, 0..150) { update(look.copy(rounding = it)) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 14.dp)) {
                                        Heading("Album colours")
                                        Note("Match the player and album pages to the cover art. Menus always use your theme.")
                                    }
                                    Switch(checked = look.coverColors, onCheckedChange = { update(look.copy(coverColors = it)) },
                                        modifier = Modifier.semantics { contentDescription = "Album colours" })
                                }
                            }
                        }
                    }
                }
                Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { input = ""; prompt = Prompt.Save }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("Save look")
                    }
                    Button(
                        enabled = !uploading,
                        onClick = {
                            val applied = book.referencedOnly()
                            val added = applied.syncedPhotos - settings.looks.syncedPhotos
                            if (added.isEmpty()) {
                                save(applied)
                                close()
                            } else {
                                uploading = true
                                uploadFailed = false
                                scope.launch {
                                    try {
                                        requireNotNull(images).upload(added)
                                        save(applied)
                                        close()
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        uploadFailed = true
                                    } finally {
                                        uploading = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(if (uploading) "Syncing…" else "Apply") }
                }
            }
        }
    }
    if (uploading) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Syncing background") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    if (uploadFailed) {
        AlertDialog(
            onDismissRequest = { uploadFailed = false },
            title = { Text("Couldn’t sync your image") },
            text = { Text("Check your server connection and try again, or turn off Sync this image to keep it on this device.") },
            confirmButton = { TextButton(onClick = { uploadFailed = false }) { Text("OK") } },
        )
    }
    if (prompt == Prompt.Delete || prompt == Prompt.Discard) {
        val deleting = prompt == Prompt.Delete
        AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text(if (deleting) "Delete $input?" else "Discard changes?") },
            text = { Note(if (deleting) "You can still keep this look active." else "Your current theme will stay in place.") },
            dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    if (deleting) book = book.copy(saved = book.saved - input) else close()
                    prompt = null
                }) { Text(if (deleting) "Delete" else "Discard") }
            },
        )
    }
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun Note(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun LookTile(name: String, item: Look, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val original = LocalBaseColors.current ?: colors
    val bg = item.canvas?.opaque() ?: original.surfaceContainer
    val a = item.accent?.opaque() ?: original.primary
    val b = item.secondary?.opaque() ?: original.secondary
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(bg)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
            .selectable(selected, onClick = choose).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            listOf(a, b, item.cards?.opaque() ?: original.surfaceContainerHighest).forEach {
                Box(Modifier.padding(end = 4.dp).size(19.dp).background(it, CircleShape).border(1.dp, bg.ink().copy(.17f), CircleShape))
            }
            Spacer(Modifier.weight(1f))
            if (selected) Icon(painterResource(DowntifyIcons.CheckCircle), null, Modifier.size(19.dp), tint = bg.ink())
        }
        Text(name, color = bg.ink(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun RowScope.ExampleSong(compact: Boolean = false) {
    Image(painterResource(R.drawable.espresso_preview), null,
        Modifier.size(if (compact) 46.dp else 62.dp).clip(MaterialTheme.shapes.medium))
    Column(Modifier.weight(1f)) {
        Text("Espresso", style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Sabrina Carpenter", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LookPreview(settings: UserSettings, look: Look) {
    Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))) {
        SoundTheme(settings.copy(looks = LookBook(look))) {
            val colors = MaterialTheme.colorScheme
            SoundBackdrop(look, Modifier.matchParentSize())
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExampleSong()
                    Box(Modifier.size(46.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(painterResource(DowntifyIcons.Play), null, tint = colors.onPrimary)
                    }
                }
                Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(DowntifyIcons.Graphic), null, Modifier.size(18.dp), tint = colors.primary)
                    Text("Up next", Modifier.weight(1f).padding(horizontal = 8.dp), color = colors.onSurface, style = MaterialTheme.typography.labelLarge)
                    Icon(painterResource(DowntifyIcons.FavoriteFilled), null, Modifier.size(18.dp), tint = colors.secondary)
                }
            }
        }
    }
}

@Composable
internal fun Range(label: String, number: Int, range: IntRange, set: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Heading(label) }
            Note(if (label == "Motion" && number == 0) "Still" else "$number%")
        }
        Slider(number.toFloat(), { set(it.roundToInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
internal fun BackgroundPanel(look: Look, update: (Look) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(look)
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            failed = false
            try {
                val file = saveWallpaper(context, uri)
                update(latest.copy(photo = file, backdrop = Backdrop.Photo))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                loading = false
            }
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    Backdrop.entries.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { choice ->
                val selected = look.backdrop == choice
                val colors = MaterialTheme.colorScheme
                Column(
                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .background(if (selected) colors.primaryContainer else colors.surfaceContainer)
                        .selectable(selected, enabled = !loading) {
                            if (choice == Backdrop.Photo && look.photo == null) pick() else update(look.copy(backdrop = choice))
                        }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(34.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))) {
                        SoundBackdrop(look.copy(backdrop = choice, speed = 0, strength = 100), Modifier.matchParentSize())
                        if (selected) Icon(painterResource(DowntifyIcons.CheckCircle), null, Modifier.align(Alignment.Center), tint = colors.onSurface)
                        else if (choice == Backdrop.Photo && look.photo == null) Icon(painterResource(DowntifyIcons.Add), null, Modifier.align(Alignment.Center))
                    }
                    Text(if (choice == Backdrop.Photo) "Import" else choice.name, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.labelLarge,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurface)
                }
            }
        }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    Note("Import a photo or GIF. Animated images can be up to 16 MB and 6 megapixels.")
    if (failed) Text("Couldn’t open this image. Try a smaller photo or GIF.", color = MaterialTheme.colorScheme.error)
    if (look.backdrop == Backdrop.Photo) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::pick, enabled = !loading) { Text("Change image") }
            TextButton(onClick = { update(look.copy(photo = null, backdrop = Backdrop.Solid)) }) { Text("Remove") }
        }
    }
    if (look.backdrop != Backdrop.Solid) Range("Intensity", look.strength, 0..100) { update(look.copy(strength = it)) }
    if (look.animatedImage) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Play animation", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(look.speed > 0, { update(look.copy(speed = if (it) 50 else 0)) },
                modifier = Modifier.semantics { contentDescription = "Play animation" })
        }
        Note("Animation pauses in battery saver.")
    } else if (look.backdrop != Backdrop.Solid && look.backdrop != Backdrop.Gradient) {
        Range("Motion", look.speed, 0..100) { update(look.copy(speed = it)) }
        Note("Set motion to zero for a still background. Motion pauses in battery saver.")
    }
}
