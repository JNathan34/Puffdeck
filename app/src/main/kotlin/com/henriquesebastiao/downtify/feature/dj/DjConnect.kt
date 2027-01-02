package com.henriquesebastiao.downtify.feature.dj

import android.content.ClipData
import android.content.ClipboardManager
import androidx.browser.customtabs.CustomTabsIntent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.henriquesebastiao.downtify.R

internal const val deviceLogin = "https://auth.openai.com/codex/device"
private const val label = "Simply Sound sign-in code"

internal fun copyCode(manager: ClipboardManager, code: String) = runCatching {
    val clip = ClipData.newPlainText(label, code)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    manager.setPrimaryClip(clip)
}.isSuccess

internal fun clearCode(manager: ClipboardManager, code: String) {
    runCatching {
        if (manager.primaryClipDescription?.label == label &&
            manager.primaryClip?.getItemAt(0)?.text?.toString() == code) {
            if (Build.VERSION.SDK_INT >= 28) manager.clearPrimaryClip()
            else manager.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}

internal class LoginActions(val copied: Boolean, val failed: Boolean, val copy: () -> Boolean, val open: () -> Unit)

@Composable
internal fun rememberHandoff(code: String, takeHandoff: () -> Boolean): LoginActions {
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val uri = LocalUriHandler.current
    var copied by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val compact = code.filter { it.isLetterOrDigit() }
    fun copy(): Boolean {
        if (compact.isBlank()) return false
        val ok = clipboard != null && copyCode(clipboard, compact)
        copied = if (ok) compact else ""
        return ok
    }
    fun open() {
        failed = runCatching {
            val height = context.resources.displayMetrics.heightPixels
            CustomTabsIntent.Builder()
                .setInitialActivityHeightPx((height * .58f).toInt())
                .build().launchUrl(context, android.net.Uri.parse(deviceLogin))
        }.recoverCatching { uri.openUri(deviceLogin) }.isFailure
    }
    // One explicit Connect gesture. Never launch on a status poll, rotation or return from Chrome.
    LifecycleResumeEffect(code) {
        if (code.isNotEmpty() && takeHandoff() && copy()) open()
        if (code.isEmpty() && copied.isNotEmpty()) {
            clipboard?.let { clearCode(it, copied) }
            copied = ""
        }
        onPauseOrDispose { }
    }
    return LoginActions(copied == compact, failed, ::copy, ::open)
}

@Composable
internal fun DjLogin(state: DjState, login: LoginActions, action: (String) -> Unit) {
    val code = state.code
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(c.primaryContainer,
                c.surfaceContainerHigh)), RoundedCornerShape(32.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (code.isEmpty()) Box(Modifier.size(74.dp).background(c.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_chatgpt), "ChatGPT", Modifier.size(46.dp), tint = c.surface)
            }
            if (code.isEmpty()) {
                Text("Your personal DJ", style = type.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text("Start with a song or a mood. Shape a playlist together in chat.", style = type.bodyLarge,
                    textAlign = TextAlign.Center, color = c.onSurfaceVariant)
                if (state.busy.isEmpty()) {
                    Button({ action("connect") }, Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                        Text("Connect ChatGPT", style = type.titleMedium)
                    }
                }
            } else {
                Text(if (login.copied) "Code copied" else "Your sign-in code", style = type.headlineSmall, fontWeight = FontWeight.Bold)
                SelectionContainer {
                    Text(code, style = type.headlineMedium, color = c.primary, fontWeight = FontWeight.Bold)
                }
                Text("Press and hold the first box on OpenAI’s page and choose Paste. If only one letter appears, type the code shown above.",
                    style = type.bodyMedium, textAlign = TextAlign.Center)
                Button({ login.copy(); login.open() }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Copy and open OpenAI") }
                TextButton({ login.copy() }) { Text("Copy code") }
                if (login.failed) Text("Open auth.openai.com/codex/device in your browser.", color = c.error)
            }
        }
        if (code.isEmpty()) {
            Text("How sign-in works", Modifier.fillMaxWidth().padding(start = 6.dp, top = 24.dp), style = type.titleMedium)
            Text("Enable device code login in ChatGPT security settings. We’ll copy a one-time code and open OpenAI. Paste it there to finish.",
                Modifier.padding(6.dp, 10.dp), style = type.bodyMedium, color = c.onSurfaceVariant)
            Text("Use a trusted server. It stores your chats and connects ChatGPT across all devices signed in to this account. Messages use your Codex allowance.",
                Modifier.padding(6.dp, 4.dp), style = type.bodySmall, color = c.onSurfaceVariant)
        } else Text("Never share this code. Only approve your own sign-in.", Modifier.padding(12.dp),
            style = type.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
