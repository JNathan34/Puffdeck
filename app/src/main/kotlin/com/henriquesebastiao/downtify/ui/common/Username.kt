package com.henriquesebastiao.downtify.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** The server stores a bare username. The @ belongs to its presentation. */
internal fun String.bareUsername(): String = trim().trimStart('@').trimStart()

internal fun String.asHandle(): String = bareUsername().let { if (it.isEmpty()) "" else "@$it" }

// Keep the prefix out of the editable value and put the first cursor position after it.
internal object UsernameTransformation : VisualTransformation, OffsetMapping {
    override fun filter(text: AnnotatedString) = TransformedText(AnnotatedString("@") + text, this)
    override fun originalToTransformed(offset: Int) = offset + 1
    override fun transformedToOriginal(offset: Int) = (offset - 1).coerceAtLeast(0)
}
