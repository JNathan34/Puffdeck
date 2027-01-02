package com.henriquesebastiao.downtify.feature.settings

import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.feature.social.PhotoSource
import com.henriquesebastiao.downtify.feature.social.ProfileCrop
import com.henriquesebastiao.downtify.feature.social.readPhoto
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LauncherStudio(selected: LauncherStyle, onSelected: (LauncherStyle) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val activity = androidx.activity.compose.LocalActivity.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val manager = remember { app.getSystemService(ShortcutManager::class.java) }
    var art by rememberSaveable { mutableStateOf(selected.art.takeIf { it in iconThemes } ?: LauncherArt.Classic) }
    var label by rememberSaveable { mutableStateOf(context.getString(selected.title.label)) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var base by rememberSaveable { mutableIntStateOf(0x1ed760) }
    var ring by rememberSaveable { mutableIntStateOf(0) }
    var play by rememberSaveable { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var source by remember { mutableStateOf<PhotoSource?>(null) }
    var pinned by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val name = label.trim()
    val title = LauncherName.entries.firstOrNull { context.getString(it.label) == name }
    val style = LauncherStyle(art, title ?: LauncherName.Original)
    val picture = remember(custom, photo, base, ring, play) {
        if (custom) customMark(base, ring, play) else photo
    }
    val needsPin = picture != null || title == null
    fun choose(value: LauncherArt) {
        art = value
        val look = presets.getValue(value.themeName)
        base = look.accent ?: 0x1ed760
        ring = look.canvas ?: 0
        play = ring
        photo = null
        custom = false
        message = ""
    }
    BackHandler { if (!busy) close() }
    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { runCatching { PersonalShortcut.read(app) }.getOrNull() }
        pinned = saved != null
        if (photo == null && !custom && saved != null) {
            label = saved.name
            val palette = savedPalette(app)
            if (palette != null && saved.photo != null) {
                base = palette[0]; ring = palette[1]; play = palette[2]
                custom = true
            } else photo = saved.photo
        }
        loaded = true
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = ""
            try {
                source = withContext(Dispatchers.IO) { readPhoto(app.contentResolver, uri, false, 384) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Couldn’t open this picture. Try another image."
            } finally { busy = false }
        }
    }
    source?.let { image ->
        ProfileCrop(image, false, { source = null }, title = "Crop icon") { crop ->
            custom = false
            photo = PersonalShortcut.crop(image, crop)
            source = null
        }
        return
    }
    fun apply() {
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (needsPin && !pinned && manager?.isRequestPinShortcutSupported != true)
                        return@withContext PersonalShortcut.Result.Unsupported
                    style.activate(app)
                    val result = if (needsPin || pinned) {
                        PersonalShortcut.save(app, PersonalShortcut.Saved(name, art, picture))
                    } else null
                    if (result != PersonalShortcut.Result.Failed && result != PersonalShortcut.Result.Unsupported) {
                        savePalette(app, if (custom) listOf(base, ring, play) else null)
                    }
                    runCatching { PersonalShortcut.reassign(app) }
                    runCatching { LauncherShortcut.refresh(app) }
                    result
                }
                onSelected(LauncherStyle.current(app))
                when (result) {
                    PersonalShortcut.Result.Unsupported -> message = context.getString(R.string.launcher_unsupported)
                    PersonalShortcut.Result.Failed -> message = context.getString(R.string.launcher_pin_failed)
                    else -> {
                        activity?.applyTaskIcon(name, style, picture)
                        close()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = context.getString(R.string.launcher_failed)
            } finally { busy = false }
        }
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0)) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).safeDrawingPadding()
            .padding(bottom = LocalBottomBarsInset.current), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp)) {
                    IconButton(close, enabled = !busy) { Icon(painterResource(DowntifyIcons.Back), "Back") }
                    Text(if (custom) "Icon colours" else stringResource(R.string.launcher_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (custom) ArtImage(art, picture, Modifier.size(38.dp))
                    TextButton(enabled = loaded && !busy, onClick = {
                        choose(LauncherArt.Classic)
                        label = context.getString(R.string.app_name)
                    }) { Text("Reset") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconPreview(art, picture, name)
                    Text("Theme Studio", style = MaterialTheme.typography.titleMedium)
                    IconGallery(if (picture == null) art else null, loaded && !busy, ::choose)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({
                            if (custom) choose(art) else {
                                choose(art)
                                custom = true
                            }
                        }, enabled = loaded && !busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                            Text(if (custom) "Use preset" else "Edit colours")
                        }
                        FilledTonalButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                            enabled = loaded && !busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                            Text(if (photo == null) "Import picture" else "Change picture")
                        }
                    }
                    if (custom) {
                        ColourPanel(com.henriquesebastiao.downtify.core.data.settings.Look(base, ring, play),
                            update = { look ->
                                base = look.accent ?: 0x1ed760
                                ring = look.secondary ?: 0
                                play = look.canvas ?: 0
                            }, icon = true)
                    }
                    OutlinedTextField(label, { input ->
                        if (input.length <= PersonalShortcut.MAX_NAME && input.none { it.isISOControl() }) {
                            label = input
                            message = ""
                        }
                    }, label = { Text("App name") }, singleLine = true, enabled = !busy && loaded,
                        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
                    LauncherChoices(LauncherName.entries.map { stringResource(it.label) }, title?.ordinal ?: -1, !busy) {
                        label = context.getString(LauncherName.entries[it].label)
                    }
                    Note(if (needsPin) "Android uses a home screen shortcut for custom designs and names. The launcher keeps the " +
                        art.themeName + " preset with the name " + stringResource(style.label) + "."
                        else "Your launcher may take a moment to show the new icon.")
                    Spacer(Modifier.height(4.dp))
                }
                if (message.isNotEmpty()) Text(message, color = colors.error)
                Button(::apply, enabled = loaded && !busy && name.isNotBlank(),
                    modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (needsPin && !pinned) "Apply and add to home screen" else "Apply icon and name")
                }
            }
        }
    }
}

@Composable
private fun LauncherChoices(items: List<String>, selected: Int, enabled: Boolean, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { index, text ->
            val checked = index == selected
            Box(Modifier.weight(if (items.size == 3 && index == 0) 1.52f else 1f).clip(CircleShape)
                .background(if (checked) colors.primary else colors.surfaceContainerHigh)
                .selectable(checked, enabled, Role.RadioButton) { choose(index) }
                .heightIn(min = 44.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (checked) colors.onPrimary else colors.onSurface)
            }
        }
    }
}

@Composable
private fun ArtImage(art: LauncherArt, photo: Bitmap?, modifier: Modifier) {
    val context = LocalContext.current
    val image = remember(context, art, photo) {
        (photo ?: requireNotNull(context.getDrawable(art.icon)).toBitmap(240, 240)).asImageBitmap()
    }
    Image(image, null, modifier.clip(CircleShape))
}

@Composable
private fun IconPreview(art: LauncherArt, photo: Bitmap?, name: String) {
    val tint = presets[art.themeName]?.accent?.opaque() ?: Color(0xff1ed760)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(colors.surfaceContainer)
        .drawBehind {
            val center = this.center.copy(y = this.center.y - 14.dp.toPx())
            drawRect(Brush.radialGradient(listOf(tint.copy(alpha = .40f), tint.copy(alpha = .03f)),
                center = center, radius = 160.dp.toPx()))
            for (radius in listOf(68, 96, 128, 164)) {
                drawCircle(tint.copy(alpha = .16f), radius.dp.toPx(), center, style = Stroke(1.dp.toPx()))
            }
        }
        .padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (photo != null) ArtImage(art, photo, Modifier.size(96.dp))
        else Crossfade(art to photo, label = "Icon preview") { (icon, image) -> ArtImage(icon, image, Modifier.size(96.dp)) }
        Text(name.ifBlank { "App name" }, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.background(colors.surface.copy(alpha = .78f), CircleShape).padding(horizontal = 12.dp, vertical = 3.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun IconGallery(selected: LauncherArt?, enabled: Boolean, choose: (LauncherArt) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        iconThemes.keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { art ->
                    val checked = art == selected
                    val shape = RoundedCornerShape(19.dp)
                    Column(Modifier.weight(1f).clip(shape)
                        .background(if (checked) colors.primaryContainer else colors.surfaceContainer)
                        .then(if (checked) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                        .selectable(checked, enabled, Role.RadioButton) { choose(art) }
                        .padding(horizontal = 1.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArtImage(art, null, Modifier.widthIn(max = 56.dp).fillMaxWidth().aspectRatio(1f))
                        Text(art.themeName, style = MaterialTheme.typography.labelSmall,
                            color = if (checked) colors.onPrimaryContainer else colors.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
