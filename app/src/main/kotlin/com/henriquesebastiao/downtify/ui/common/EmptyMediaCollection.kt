package com.henriquesebastiao.downtify.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.henriquesebastiao.downtify.core.designsystem.component.EmptyState

/** Centre in the space above the player, allowing long translations to scroll. */
@Composable
internal fun EmptyMediaCollection(icon: Int, title: String, body: String) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues().plusBottomBars(),
        verticalArrangement = Arrangement.Center,
    ) {
        item {
            EmptyState(
                icon = icon,
                title = title,
                body = body,
                hero = true,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
