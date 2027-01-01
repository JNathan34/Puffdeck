package com.henriquesebastiao.downtify

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.core.network.dto.BrowserLoginReply
import com.henriquesebastiao.downtify.ui.common.asHandle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val scanPattern = Regex("""(?:https://spotify\.plexpoint\.uk/sign-in/phone\.html#|simplysound://sign-in/)([a-zA-Z0-9_-]{43})""")

internal fun browserScanId(link: String?): String? =
    link?.let { scanPattern.matchEntire(it)?.groupValues?.get(1) }

@Composable
internal fun BrowserLoginHost(viewModel: MainViewModel) {
    val pending by viewModel.browserScan.collectAsStateWithLifecycle()
    val scan = pending ?: return
    val state by viewModel.appState.collectAsStateWithLifecycle()
    val account by viewModel.signedInSession.collectAsStateWithLifecycle()
    if (state == AppState.Loading) return
    val session = account
    key(scan, session) {
        var details by remember { mutableStateOf<BrowserLoginReply?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun close() { viewModel.browserScan.compareAndSet(scan, null) }
        LaunchedEffect(Unit) {
            if (session == null) {
                error = "Log in on your phone first, then scan the QR code again."
                return@LaunchedEffect
            }
            try {
                val reply = viewModel.browserLogin(session, scan, "preview")
                check(reply.number.matches(Regex("[0-9]{4}")) && reply.seconds in 1..120)
                details = reply
                delay(reply.seconds * 1000L)
                error = "This code expired. Get a new code in the browser."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Check that both devices use the same server, then scan a fresh code."
            }
        }
        fun respond(approve: Boolean) {
            if (busy || session == null || details == null || error != null) return
            busy = true
            scope.launch {
                try {
                    val reply = viewModel.browserLogin(session, scan, if (approve) "approve" else "deny")
                    check(reply.state == if (approve) "approved" else "denied")
                    close()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = "Couldn’t confirm the request. Check your browser and try again."
                } finally {
                    busy = false
                }
            }
        }
        Dialog(onDismissRequest = {
            if (!busy) {
                if (details == null || error != null) close() else respond(false)
            }
        }) {
            val view = LocalView.current
            DisposableEffect(view) {
                val previous = view.filterTouchesWhenObscured
                view.filterTouchesWhenObscured = true
                onDispose { view.filterTouchesWhenObscured = previous }
            }
            BrowserLoginCard(details, session?.username.orEmpty(), error, busy, ::respond, ::close)
        }
    }
}

@Composable
internal fun BrowserLoginCard(
    details: BrowserLoginReply?,
    username: String,
    error: String?,
    busy: Boolean,
    respond: (Boolean) -> Unit,
    close: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = palette.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (error == null) "Log in to this browser?" else "Browser sign-in",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            when {
                error != null -> {
                    Text(error, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
                    Button(close, Modifier.fillMaxWidth()) { Text("Close") }
                }
                details == null -> CircularProgressIndicator(Modifier.size(32.dp))
                else -> {
                    val country = details.country.takeIf { it.matches(Regex("[A-Z]{2}")) }
                        ?.let { Locale.Builder().setRegion(it).build().displayCountry }
                    Surface(shape = RoundedCornerShape(18.dp), color = palette.surfaceContainerHighest) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(details.device, fontWeight = FontWeight.SemiBold)
                            val secondary = MaterialTheme.typography.bodyMedium
                            if (!country.isNullOrBlank()) Text("Approx. location · $country", style = secondary, color = palette.onSurfaceVariant)
                            if (details.zone.isNotBlank()) Text("Time zone · " + details.zone.replace('_', ' '),
                                style = secondary, color = palette.onSurfaceVariant)
                            if (country.isNullOrBlank() && details.zone.isBlank()) Text("Location unavailable", style = secondary)
                            if (username.isNotBlank()) Text("Account · ${username.asHandle()}", style = secondary)
                        }
                    }
                    Text(details.number, fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = 5.sp, fontWeight = FontWeight.Bold)
                    Text("Only approve if you started this login and the numbers match.",
                        style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
                    Button({ respond(true) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) {
                        Text("Approve login", fontWeight = FontWeight.Bold)
                    }
                    TextButton({ respond(false) }, Modifier.fillMaxWidth(), enabled = !busy) {
                        Text("Deny", color = palette.onSurface)
                    }
                }
            }
        }
    }
}
