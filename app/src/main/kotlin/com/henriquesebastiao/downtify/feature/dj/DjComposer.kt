package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons

private const val ComposerMotionMillis = 180

@Composable
internal fun DjComposer(
    input: String, onChange: (String) -> Unit, name: String, linked: Boolean,
    voice: DjVoice, micEnabled: Boolean, canSend: Boolean,
    attach: () -> Unit, start: () -> Unit, submit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val active = voice.active
    val sendDraft by androidx.compose.runtime.rememberUpdatedState(submit)
    val background by animateColorAsState(
        if (active) colors.surfaceContainerHigh else colors.surfaceContainerHighest,
        tween(ComposerMotionMillis), label = "Composer background",
    )
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(background)
        .padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Only change content when dictation starts or stops. A keystroke must never
        // replace the editor, change the available line width or restart the IME.
        AnimatedContent(active, Modifier.weight(1f).animateContentSize(tween(ComposerMotionMillis), Alignment.BottomStart),
            transitionSpec = {
                // Fade out the transcript before the editable draft appears.
                (fadeIn(tween(105, delayMillis = 75)) togetherWith fadeOut(tween(75))).using(null)
            }, label = "Dictation") { speaking ->
            if (speaking) VoiceBar(voice)
            else TextField(
                input, onChange, Modifier.fillMaxWidth(), maxLines = 4, enabled = linked && !active,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                placeholder = { Text("Ask $name…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    IconButton(attach, enabled = linked && !active) {
                        Icon(painterResource(DowntifyIcons.Song), "Attach songs", tint = colors.primary)
                    }
                },
            )
        }
        // The hit targets never scale or move. Only their artwork transitions.
        Row(Modifier.align(Alignment.Bottom).padding(bottom = 4.dp)) {
            val micPhase = when (voice.phase) {
                VoicePhase.Starting -> VoicePhase.Listening
                else -> voice.phase
            }
            ActionButton(
                if (active) "Stop voice typing" else "Voice typing",
                enabled = if (active) micPhase != VoicePhase.Finishing else micEnabled,
                prominent = active,
                onClick = if (active) voice::stop else start,
            ) {
                Crossfade(micPhase,
                    animationSpec = tween(ComposerMotionMillis), label = "Microphone") { phase ->
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        when (phase) {
                            VoicePhase.Idle -> Icon(painterResource(R.drawable.ic_dj_mic), null)
                            VoicePhase.Finishing -> CircularProgressIndicator(Modifier.size(18.dp),
                                color = LocalContentColor.current, strokeWidth = 2.dp)
                            else -> Box(Modifier.size(16.dp).background(LocalContentColor.current, RoundedCornerShape(4.dp)))
                        }
                    }
                }
            }
            ActionButton(
                if (active) "Cancel voice typing" else "Send",
                enabled = active || canSend, prominent = !active,
                onClick = if (active) ({ voice.cancel() }) else submit,
            ) {
                Crossfade(active, animationSpec = tween(ComposerMotionMillis), label = "Send or cancel") { cancel ->
                    Icon(painterResource(if (cancel) DowntifyIcons.Close else DowntifyIcons.ArrowUpward),
                        null, Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    description: String, enabled: Boolean, prominent: Boolean,
    onClick: () -> Unit, icon: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(when {
        !prominent -> Color.Transparent
        enabled -> colors.primary
        else -> colors.onSurface.copy(alpha = .08f)
    }, tween(ComposerMotionMillis), label = "Action fill")
    val ink by animateColorAsState(when {
        !enabled -> colors.onSurface.copy(alpha = .42f)
        prominent -> colors.onPrimary
        else -> colors.onSurfaceVariant
    }, tween(ComposerMotionMillis), label = "Action tint")
    val scale by animateFloatAsState(if (enabled) 1f else .84f, tween(ComposerMotionMillis), label = "Action size")
    IconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = description }, enabled = enabled) {
        Box(Modifier.size(40.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(fill, CircleShape),
            contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides ink) { icon() }
        }
    }
}
