package com.henriquesebastiao.downtify.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons

internal data class Profile(val username: String = "", val photo: String? = null, val choosePhoto: () -> Unit = {})

internal val LocalProfile = compositionLocalOf { Profile() }

@Composable
internal fun rememberProfile(username: String, account: String): Profile {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("profile_photos", Context.MODE_PRIVATE) }
    var photo by remember(account) { mutableStateOf(prefs.getString(account, null)) }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null && account.isNotEmpty()) {
            val resolver = context.contentResolver
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            val previous = photo
            runCatching { resolver.takePersistableUriPermission(uri, read) }.onSuccess {
                photo = uri.toString()
                prefs.edit().putString(account, photo).apply()
                if (previous != null && previous !in prefs.all.values) {
                    runCatching { resolver.releasePersistableUriPermission(Uri.parse(previous), read) }
                }
            }
        }
    }
    return Profile(username, photo) { picker.launch(arrayOf("image/*")) }
}

@Composable
internal fun ProfileButton(onClick: () -> Unit, modifier: Modifier = Modifier, editing: Boolean = false) {
    val profile = LocalProfile.current
    val label = stringResource(if (editing) R.string.profile_photo else R.string.action_open_menu)
    var failed by remember(profile.photo) { mutableStateOf(false) }
    FilledTonalIconButton(onClick = onClick, modifier = modifier.semantics { contentDescription = label }) {
        when {
            profile.photo != null && !failed -> AsyncImage(
                model = profile.photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(CircleShape),
                onError = { failed = true },
            )
            profile.username.isNotBlank() -> Text(profile.username.take(1).uppercase())
            else -> Icon(painterResource(DowntifyIcons.Person), null)
        }
    }
}
