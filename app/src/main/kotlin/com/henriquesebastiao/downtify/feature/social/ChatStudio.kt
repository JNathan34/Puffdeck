package com.henriquesebastiao.downtify.feature.social

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.henriquesebastiao.downtify.core.data.settings.*
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.ChatMessage
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import com.henriquesebastiao.downtify.feature.settings.*
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class ChatDesign(val look: Look = Look(), val opacity: Int = 100, val image: String = "") {
    // A random reference ties the portable style to a local image. Never send the file or path.
    fun portable(): String {
        val photo = look.backdrop == Backdrop.Photo && look.photo != null
        return "CS1:" + Json.encodeToString(copy(
            look = look.copy(photo = null, backdrop = if (photo) Backdrop.Solid else look.backdrop),
            image = if (photo) UUID.randomUUID().toString() else "",
        ))
    }
}

internal class ChatWallpaper(context: Context, owner: String, peer: Int) {
    private val prefs = context.getSharedPreferences("chat-wallpapers", Context.MODE_PRIVATE)
    private val slot = UUID.nameUUIDFromBytes((owner + "/" + peer).toByteArray()).toString()

    fun read(key: String): ChatDesign? {
        if (!key.startsWith("CS1:") || key.length > 1024) return null
        val design = runCatching { Json.decodeFromString<ChatDesign>(key.drop(4)) }.getOrNull() ?: return null
        val entry = prefs.getString(slot, null)
        val photo = entry?.takeIf { design.image.isNotBlank() && it.substringBefore('|') == design.image }
            ?.substringAfter('|')
        val look = design.look.copy(photo = photo).safe()
        return design.copy(look = if (look.photo != null) look.copy(backdrop = Backdrop.Photo) else look,
            opacity = design.opacity.coerceIn(80, 100))
    }

    fun save(key: String, picture: String?) {
        val image = if (picture != null) read(key)?.image.orEmpty() else ""
        prefs.edit().apply {
            if (image.isEmpty()) remove(slot) else putString(slot, image + "|" + picture)
        }.apply()
    }
}

internal val LocalChatDesign = compositionLocalOf<ChatDesign?> { null }

@Composable
internal fun ChatTheme(design: ChatDesign?, content: @Composable () -> Unit) {
    if (design == null) content()
    else CompositionLocalProvider(LocalChatDesign provides design) {
        SoundTheme(LocalStudioSettings.current.copy(looks = LookBook(design.look)), content = content)
    }
}

private enum class Tab { Looks, Wallpaper, Colours, Bubbles }

@Composable
internal fun ChatStudio(
    name: String, api: PuffdeckApi, current: ChatDesign?, quick: ChatColour, busy: Boolean, error: String,
    close: () -> Unit, apply: (String, String?) -> Unit,
) {
    val settings = LocalStudioSettings.current
    val app = settings.looks.active
    val start = current ?: ChatDesign(if (quick == ChatColour.Default) app else
        app.copy(secondary = quick.bubble.toArgb() and 0xffffff))
    var raw by rememberSaveable { mutableStateOf(Json.encodeToString(start)) }
    var follow by rememberSaveable { mutableStateOf(current == null && quick == ChatColour.Default) }
    var tab by rememberSaveable { mutableStateOf(Tab.Looks) }
    val draft = remember(raw) { Json.decodeFromString<ChatDesign>(raw) }
    val look = draft.look
    fun change(value: ChatDesign) {
        raw = Json.encodeToString(value)
        follow = false
    }
    val update: (Look) -> Unit = { change(draft.copy(look = it)) }
    fun reset() {
        change(ChatDesign(app))
        follow = true
    }
    Dialog(onDismissRequest = { if (!busy) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                val compact = maxHeight < 550.dp
                val preview = @Composable {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
                        ChatTheme(if (follow) null else draft) {
                            SoundBackdrop(look, Modifier.matchParentSize())
                            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Bubble(ChatMessage(1, false, "text", "What’s on repeat?", 0), api, null, {}, {}, {})
                                Bubble(ChatMessage(2, true, "text", "Espresso ☕", 0, "seen"), api, null, {}, {}, {})
                            }
                        }
                        Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
                    }
                }
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(close, enabled = !busy) { Icon(painterResource(DowntifyIcons.Back), "Back") }
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text("Chat studio", style = MaterialTheme.typography.titleLarge)
                            Text(name + " · Only you", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(::reset, enabled = !busy) { Text("Reset") }
                    }
                    if (!compact) preview()
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                        Tab.entries.forEach { item ->
                            val selected = tab == item
                            val colors = MaterialTheme.colorScheme
                            Text(item.name, style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                modifier = Modifier.clip(CircleShape)
                                    .background(if (selected) colors.primaryContainer else colors.background)
                                    .selectable(selected, role = Role.Tab) { tab = item }
                                    .padding(horizontal = 10.dp, vertical = 12.dp))
                        }
                    }
                    key(tab) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (compact) preview()
                            when (tab) {
                                Tab.Looks -> {
                                    LookTile("Follow app theme", app, follow, Modifier.fillMaxWidth(), ::reset)
                                    val choices = settings.looks.saved.toList() + presets.toList()
                                    choices.chunked(2).forEach { pair ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            pair.forEach { (title, item) ->
                                                LookTile(title, item, !follow && item == look, Modifier.weight(1f)) {
                                                    change(ChatDesign(item))
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                                Tab.Wallpaper -> {
                                    BackgroundPanel(look, update)
                                    Note("Imported images stay on this device.")
                                }
                                Tab.Colours -> ColourPanel(look, update, chat = true)
                                Tab.Bubbles -> {
                                    Range("Rounded corners", look.rounding, 0..150) { update(look.copy(rounding = it)) }
                                    Range("Text size", look.textSize, 85..120) { update(look.copy(textSize = it)) }
                                    Range("Bubble opacity", draft.opacity, 80..100) { change(draft.copy(opacity = it)) }
                                }
                            }
                        }
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = {
                        if (follow) apply("default", null) else apply(draft.portable(), look.photo)
                    }, enabled = !busy, modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth().heightIn(min = 50.dp)) {
                        Text(if (busy) "Saving…" else "Apply to this chat")
                    }
                }
            }
        }
    }
}
