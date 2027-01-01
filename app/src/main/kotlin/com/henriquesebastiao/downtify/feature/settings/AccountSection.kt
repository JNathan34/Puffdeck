package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.network.AccountDetails
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.feature.social.SocialViewModel
import com.henriquesebastiao.downtify.ui.common.UsernameTransformation
import com.henriquesebastiao.downtify.ui.common.bareUsername
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

private val LocalAccount = staticCompositionLocalOf<AccountModel?> { null }

@HiltViewModel
class AccountModel @Inject constructor(
    private val server: ServerRepository,
    private val factory: ApiFactory,
) : ViewModel() {
    var details by mutableStateOf<AccountDetails?>(null)
        private set
    var later by mutableStateOf(false)
    var error by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
        private set
    var generation by mutableIntStateOf(0)
        private set
    internal var changed: ((String, String) -> Unit)? = null

    init {
        viewModelScope.launch {
            var previous = server.session.value?.token
            var first = true
            server.session.collect { session ->
                if (first || previous != session?.token) {
                    first = false
                    previous = session?.token
                    generation++
                    busy = false
                    later = false
                    details = null
                    error = ""
                    notice = ""
                    if (session != null) request()
                }
            }
        }
    }

    fun request(fields: Map<String, String>? = null) {
        val session = server.session.value ?: return
        if (busy) return
        val version = generation
        busy = true
        error = ""
        notice = ""
        viewModelScope.launch {
            try {
                val api = factory.puffdeck(session.baseUrl)
                val updated = if (fields == null) api.account() else api.saveAccount(fields)
                if (version != generation || session.token != server.session.value?.token) return@launch
                details = updated
                if (fields != null) {
                    notice = "Account saved"
                    changed?.invoke(updated.name, updated.username)
                }
                if (session.username != updated.username) server.accountRenamed(session, updated.username)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (version == generation) error = when ((failure as? HttpException)?.code()) {
                    400 -> "Check the date and try a different username or email. It may already be taken."
                    403 -> if (fields?.containsKey("email") == true) "Check your current password." else "Account editing is unavailable on this server."
                    404, 405 -> "This server needs an update to support account details."
                    429 -> "Too many attempts. Try again later."
                    else -> "Couldn’t reach your account. Check your connection and try again."
                }
            } finally {
                if (version == generation) busy = false
            }
        }
    }
}

@Composable
internal fun AccountHost(
    social: SocialViewModel,
    model: AccountModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
    content: @Composable () -> Unit,
) {
    DisposableEffect(model, social) {
        model.changed = social::accountChanged
        onDispose { model.changed = null }
    }
    CompositionLocalProvider(LocalAccount provides model, content = content)
    val data = model.details
    if (data != null && data.email.isEmpty() && !model.later) {
        val later = { if (!model.busy) model.later = true }
        androidx.compose.ui.window.Dialog(onDismissRequest = later) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Text("Add your email", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))
                    key(model.generation) {
                        AccountForm(data, model.busy, model.error, "", later, model::request)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccountSection() {
    val model = LocalAccount.current ?: return
    LaunchedEffect(model.generation) { model.request() }
    Surface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(18.dp).imePadding()) {
            val data = model.details
            if (data != null) key(model.generation, data) {
                AccountForm(data, model.busy, model.error, model.notice, null, model::request)
            } else if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                Text(model.error)
                TextButton(onClick = { model.request() }) { Text("Retry") }
            }
        }
    }
}

// Only digits are editable. Compose maps the cursor and selection around both separators.
private val birthdayInput = InputTransformation {
    if (length > 10) {
        revertAllChanges()
        return@InputTransformation
    }
    for (i in length - 1 downTo 0) {
        when (charAt(i)) {
            in '0'..'9' -> Unit
            '/', ' ', '-', '.' -> delete(i, i + 1)
            else -> {
                revertAllChanges()
                return@InputTransformation
            }
        }
    }
    if (length > 8) revertAllChanges()
}

private val birthdayOutput = OutputTransformation {
    if (length >= 4) insert(4, "/")
    if (length >= 2) insert(2, "/")
}

/** Empty clears the optional date. Null prevents saving an incomplete or invalid date. */
private fun birthdayForServer(digits: String): String? {
    if (digits.isEmpty()) return ""
    if (digits.length != 8) return null
    val iso = digits.substring(4) + "-" + digits.substring(2, 4) + "-" + digits.take(2)
    val parsed = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return null
    return iso.takeIf { parsed.year > 0 && !parsed.isAfter(LocalDate.now()) }
}

@Composable
internal fun AccountForm(
    original: AccountDetails, busy: Boolean, error: String, notice: String,
    later: (() -> Unit)?, save: (Map<String, String>) -> Unit,
) {
    var name by remember { mutableStateOf(original.name) }
    var username by remember { mutableStateOf(original.username.bareUsername()) }
    val birthday = remember(original.birthday) {
        TextFieldState(original.birthday.split("-").reversed().joinToString(""))
    }
    var email by remember { mutableStateOf(original.email) }
    var password by remember { mutableStateOf("") }
    val emailChanged = email.trim().lowercase() != original.email
    val validMail = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val validUser = username.matches(Regex("[A-Za-z0-9._-]{3,32}"))
    val date = birthdayForServer(birthday.text.toString())
    val changes = buildMap {
        if (name.trim() != original.name) put("name", name.trim())
        if (username != original.username.bareUsername()) put("username", username)
        if (date != null && date != original.birthday) put("birthday", date)
        if (emailChanged) {
            put("email", email.trim())
            put("password", password)
        }
    }
    val enabled = changes.isNotEmpty() && (!emailChanged || (validMail && password.isNotEmpty())) &&
        validUser && date != null && !busy
    val shape = RoundedCornerShape(16.dp)
    val width = Modifier.fillMaxWidth()
    Column(width, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (later != null) "Use your email to sign in and recover your password. It stays private."
            else "Your display name and username are public. Your email and date of birth stay private.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (later == null) {
            OutlinedTextField(name, { if (it.length <= 40) name = it }, width, enabled = !busy,
                label = { Text("Display name") }, shape = shape, singleLine = true)
            OutlinedTextField(username, { value ->
                val bare = value.bareUsername()
                if (bare.length <= 32) username = bare
            }, width, enabled = !busy, visualTransformation = UsernameTransformation,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                label = { Text("Username") }, isError = !validUser, singleLine = true, shape = shape)
            if (!validUser) Text("Use 3–32 letters, digits, dots, dashes or underscores.", color = MaterialTheme.colorScheme.error)
            OutlinedTextField(state = birthday, modifier = width, enabled = !busy,
                inputTransformation = birthdayInput, outputTransformation = birthdayOutput,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text("Date of birth (optional)") }, placeholder = { Text("DD/MM/YYYY") },
                shape = shape, lineLimits = TextFieldLineLimits.SingleLine, isError = birthday.text.length == 8 && date == null)
            if (date == null) {
                if (birthday.text.length == 8) Text("Enter a valid date of birth.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
                else Text("Enter 8 digits in day, month, year order.", style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(email, { if (it.length <= 254) email = it }, width, enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            label = { Text("Email address") }, singleLine = true, shape = shape)
        if (later != null || emailChanged) {
            OutlinedTextField(password, { password = it }, width, enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("Current password") }, singleLine = true, shape = shape)
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        else if (notice.isNotEmpty() && changes.isEmpty()) Text(notice, color = MaterialTheme.colorScheme.primary)
        Row(width, horizontalArrangement = Arrangement.End) {
            if (later != null) TextButton(onClick = later, enabled = !busy) { Text("Later") }
            Button(onClick = { save(changes); password = "" }, enabled = enabled) {
                Text(if (busy) "Please wait…" else if (later == null) "Save details" else "Add email")
            }
        }
    }
}
