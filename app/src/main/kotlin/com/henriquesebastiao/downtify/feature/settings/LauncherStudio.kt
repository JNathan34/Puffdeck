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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val manager = remember { app.getSystemService(ShortcutManager::class.java) }
    var shortcut by rememberSaveable { mutableStateOf(false) }
    var art by rememberSaveable { mutableStateOf(selected.art) }
    var title by rememberSaveable { mutableStateOf(selected.title) }
    var customArt by rememberSaveable { mutableStateOf(selected.art) }
    var label by rememberSaveable { mutableStateOf(context.getString(selected.label)) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var source by remember { mutableStateOf<PhotoSource?>(null) }
    var pinned by remember { mutableStateOf(false) }
    var supported by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val style = if (art == LauncherArt.Spotify) LauncherStyle.Spotify else LauncherStyle(art, title)
    val preview = if (shortcut) customArt else art
    val picture = if (shortcut) photo else null
    val name = if (shortcut) label.trim() else stringResource(style.label)
    BackHandler { if (!busy) close() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            supported = runCatching { manager?.isRequestPinShortcutSupported == true }.getOrDefault(false)
            val saved = withContext(Dispatchers.IO) { runCatching { PersonalShortcut.read(app) }.getOrNull() }
            if (!pinned && loaded && saved != null) message = "Home screen shortcut added."
            pinned = saved != null
            if (!loaded && saved != null) {
                customArt = saved.art
                label = saved.name
                photo = saved.photo
            }
            loaded = true
        }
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
            photo = PersonalShortcut.crop(image, crop)
            source = null
        }
        return
    }
    fun apply() {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                if (shortcut) {
                    val value = PersonalShortcut.Saved(name, customArt, photo)
                    val result = withContext(Dispatchers.IO) { PersonalShortcut.save(app, value) }
                    message = when (result) {
                        PersonalShortcut.Result.Requested -> "Confirm the shortcut on your home screen."
                        PersonalShortcut.Result.Updated -> "Home screen shortcut updated."
                        PersonalShortcut.Result.Unsupported -> context.getString(R.string.launcher_unsupported)
                        PersonalShortcut.Result.Failed -> context.getString(R.string.launcher_pin_failed)
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        style.activate(app)
                        runCatching { PersonalShortcut.reassign(app) }
                        runCatching { LauncherShortcut.refresh(app) }
                    }
                    onSelected(style)
                    close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = context.getString(if (shortcut) R.string.launcher_pin_failed else R.string.launcher_failed)
            } finally { busy = false }
        }
    }

    SoundScaffold(contentWindowInsets = WindowInsets(0)) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).safeDrawingPadding()
            .padding(bottom = LocalBottomBarsInset.current), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp)) {
                    IconButton(close, enabled = !busy) { Icon(painterResource(DowntifyIcons.Back), "Back") }
                    Text(stringResource(R.string.launcher_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = !busy, onClick = {
                        message = ""
                        if (shortcut) {
                            photo = null
                            customArt = LauncherArt.Classic
                            label = context.getString(R.string.app_name)
                        } else {
                            art = LauncherArt.Classic
                            title = LauncherName.Original
                        }
                    }) { Text("Reset") }
                }
                LauncherChoices(listOf("App drawer", "Home shortcut"), if (shortcut) 1 else 0, !busy) {
                    shortcut = it == 1
                    message = ""
                }
                key(shortcut) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconPreview(preview, picture, name)
                        if (shortcut) {
                            OutlinedTextField(
                                value = label, onValueChange = { input ->
                                    if (input.length <= PersonalShortcut.MAX_NAME && input.none { it.isISOControl() }) {
                                        label = input
                                        message = ""
                                    }
                                }, label = { Text("Shortcut name") }, singleLine = true, enabled = !busy && loaded,
                                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
                            )
                            FilledTonalButton(onClick = {
                                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                            }, enabled = !busy && loaded, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (photo != null) "Change picture" else "Import picture")
                            }
                        } else if (art != LauncherArt.Spotify) {
                            LauncherChoices(LauncherName.entries.map { stringResource(it.label) }, title.ordinal, !busy) {
                                title = LauncherName.entries[it]
                                message = ""
                            }
                        }
                        IconGallery(if (picture == null) preview else null, !busy && (!shortcut || loaded)) {
                            message = ""
                            if (shortcut) { customArt = it; photo = null } else art = it
                        }
                        if (shortcut && photo != null) TextButton(onClick = {
                            photo = null
                            message = ""
                        }) { Text("Remove picture") }
                        Note(when {
                            shortcut && loaded && !supported && !pinned -> stringResource(R.string.launcher_unsupported)
                            shortcut -> "Your picture stays on this device. A shortcut opens Simply Sound with your own name and icon. The app drawer stays unchanged."
                            else -> stringResource(R.string.launcher_hint)
                        })
                        if (!shortcut && selected == LauncherStyle.Spotify && style == selected) FollowIcon()
                    }
                }
                if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                Button(onClick = ::apply, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 50.dp),
                    enabled = !busy && if (shortcut) loaded && (supported || pinned) && name.isNotBlank() else style != selected) {
                    Text(when {
                        busy -> "Please wait…"
                        !shortcut -> "Apply icon and name"
                        pinned -> "Update shortcut"
                        else -> "Add to home screen"
                    })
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
    Image(image, null, if (photo == null) modifier else modifier.clip(CircleShape))
}

@Composable
private fun IconPreview(art: LauncherArt, photo: Bitmap?, name: String) {
    val tint = when (art) {
        LauncherArt.Frost -> Color(0xFF75C9FF)
        LauncherArt.Night -> Color(0xFF59EAD0)
        LauncherArt.Pulse -> Color(0xFFFF4A96)
        LauncherArt.Sunset -> Color(0xFFFF775D)
        LauncherArt.Orbit -> Color(0xFFBA8AFF)
        LauncherArt.Vinyl -> Color(0xFFFFBB42)
        else -> MaterialTheme.colorScheme.primary
    }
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
        Crossfade(art to photo, label = "Icon preview") { (icon, image) -> ArtImage(icon, image, Modifier.size(96.dp)) }
        Text(name.ifBlank { "Shortcut name" }, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.background(colors.surface.copy(alpha = .78f), CircleShape).padding(horizontal = 12.dp, vertical = 3.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun IconGallery(selected: LauncherArt?, enabled: Boolean, choose: (LauncherArt) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LauncherArt.entries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { art ->
                    val checked = art == selected
                    val shape = RoundedCornerShape(19.dp)
                    Column(Modifier.weight(1f).clip(shape)
                        .background(if (checked) colors.primaryContainer else colors.surfaceContainer)
                        .then(if (checked) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                        .selectable(checked, enabled, Role.RadioButton) { choose(art) }
                        .padding(horizontal = 5.dp, vertical = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArtImage(art, null, Modifier.widthIn(max = 56.dp).fillMaxWidth().aspectRatio(1f))
                        Text(art.name, style = MaterialTheme.typography.labelMedium,
                            color = if (checked) colors.onPrimaryContainer else colors.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
