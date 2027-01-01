package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * A destination's label: one line that steps down from labelMedium to 10 sp to fit a long word
 * ("Bibliothèque") on a narrow phone; past that it ends in an ellipsis, never in a cut letter.
 */
@Composable
fun NavLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = 10.sp,
            maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
            stepSize = 0.5.sp,
        ),
    )
}
