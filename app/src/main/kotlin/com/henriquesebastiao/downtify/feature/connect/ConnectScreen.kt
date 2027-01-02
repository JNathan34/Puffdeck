package com.henriquesebastiao.downtify.feature.connect

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.LocalAutofillHighlightBrush
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.ServerAddress
import com.henriquesebastiao.downtify.core.network.discovery.DiscoveredServer
import com.henriquesebastiao.downtify.ui.common.chooseClientCertificate
import com.henriquesebastiao.downtify.ui.common.bareUsername

@Composable
fun ConnectRoute(
    modifier: Modifier = Modifier,
    viewModel: ConnectViewModel = hiltViewModel(),
) {
    val flowState by viewModel.uiState.collectAsStateWithLifecycle()
    val state = flowState.copy(
        address = viewModel.address,
        username = viewModel.username,
        password = viewModel.password,
        email = viewModel.email,
        resetCode = viewModel.resetCode,
        confirmPassword = viewModel.confirmPassword,
    )
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("connection", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(state.step) {
        val url = (state.step as? ConnectStep.SignIn)?.baseUrl
        if (url != null && url.startsWith("https://")) prefs.edit().putString("server", url).apply()
    }
    var localNetworkDenied by remember { mutableStateOf(false) }
    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNetworkDenied = !granted
        viewModel.startDiscovery()
    }
    LaunchedEffect(Unit) {
        if (state.step == ConnectStep.Address && !state.busy && state.address.isBlank()) {
            prefs.getString("server", null)?.let {
                viewModel.onAddressChange(it)
                viewModel.connect()
                return@LaunchedEffect
            }
        }
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.step, state.busy) {
        if (state.step != ConnectStep.Address || state.busy) return@LaunchedEffect
        // Android 17+ keeps apps off the home network without this; a typed
        // 192.168.x.x address, the stream and the WebSocket all need it.
        val needed = Build.VERSION.SDK_INT >= LOCAL_NETWORK_SDK &&
            ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        if (needed && !asked) {
            asked = true
            localNetwork.launch(ACCESS_LOCAL_NETWORK)
        } else viewModel.startDiscovery()
    }
    ConnectScreen(
        state = state,
        onPage = viewModel::changePage,
        onToggleLegacy = viewModel::toggleLegacyLogin,
        onRequest = { viewModel.request() },
        onResendSignup = { viewModel.request(resend = true) },
        onReset = viewModel::resetPassword,
        onResetCode = viewModel::onResetCode,
        onConfirmPassword = viewModel::onConfirmPassword,
        onEmail = viewModel::onEmailChange,
        localNetworkDenied = localNetworkDenied,
        onAddressChange = viewModel::onAddressChange,
        onPickDiscovered = viewModel::onPickDiscovered,
        onConnect = viewModel::connect,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSignIn = viewModel::signIn,
        onBackToAddress = {
            prefs.edit().remove("server").apply()
            viewModel.backToAddress()
        },
        onSelectClientCertificate = {
            chooseClientCertificate(
                context = context,
                currentAlias = state.clientCertificate,
                addressOrUrl = state.address,
                onSelected = viewModel::onClientCertificateChange,
            )
        },
        onClearClientCertificate = { viewModel.onClientCertificateChange(null) },
        modifier = modifier,
    )
}

@Composable
fun ConnectScreen(
    state: ConnectUiState,
    onAddressChange: (String) -> Unit,
    onPickDiscovered: (DiscoveredServer) -> Unit,
    onConnect: () -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
    onBackToAddress: () -> Unit,
    modifier: Modifier = Modifier,
    localNetworkDenied: Boolean = false,
    onToggleLegacy: () -> Unit = {},
    onSelectClientCertificate: () -> Unit = {},
    onClearClientCertificate: () -> Unit = {},
    onPage: (AccountPage) -> Unit = {},
    onEmail: (String) -> Unit = {},
    onRequest: () -> Unit = {},
    onResendSignup: () -> Unit = {},
    onReset: (Boolean) -> Unit = {},
    onResetCode: (String) -> Unit = {},
    onConfirmPassword: (String) -> Unit = {},
) {
    val page = state.page
    val step = state.step
    val login = step is ConnectStep.SignIn && page == AccountPage.Login
    val address = step == ConnectStep.Address
    val busy = state.busy
    val scheme = MaterialTheme.colorScheme
    val back: () -> Unit = {
        if (login) onBackToAddress()
        else onPage(when (page) {
            AccountPage.VerifySignup -> AccountPage.SignupPassword
            AccountPage.SignupPassword -> AccountPage.Signup
            else -> AccountPage.Login
        })
    }
    BackHandler(enabled = !address) { if (!busy) back() }
    Surface(modifier.fillMaxSize(), color = scheme.background) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                scheme.primary.copy(alpha = if (login) 0.14f else 0.07f),
                Color.Transparent, Color.Transparent,
            ))).safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            key(step, page) {
                Column(
                    Modifier.widthIn(max = 456.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!address && !login) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = back, enabled = !busy) {
                                Icon(painterResource(DowntifyIcons.Back), "Back")
                            }
                            Text("Simply Sound", fontWeight = FontWeight.Bold)
                            val number = when (page) {
                                AccountPage.Signup -> 1
                                AccountPage.SignupPassword -> 2
                                AccountPage.VerifySignup -> 3
                                else -> null
                            }
                            if (number != null) {
                                Spacer(Modifier.weight(1f))
                                Text("Step $number of 3", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (address || login) SoundMark(login)
                    if (state.revoked && (address || login)) Hint(stringResource(R.string.connect_revoked))
                    if (state.cleartextWarning) Hint(stringResource(if (address) R.string.connect_cleartext_warning else R.string.sign_in_cleartext_warning), true)
                    when (step) {
                        ConnectStep.Address -> {
                            Headline("Connect your server")
                            Hint("Enter the address you use to open your music library.")
                            if (localNetworkDenied) Hint(stringResource(R.string.connect_local_network_denied))
                            state.discovered.forEach { found ->
                                TextButton({ onPickDiscovered(found) }, enabled = !busy) {
                                    Icon(painterResource(DowntifyIcons.Wifi), null)
                                    Text(found.name + "  " + found.address, Modifier.padding(start = 8.dp))
                                }
                            }
                            Entry(state.address, onAddressChange, stringResource(R.string.connect_address_label),
                                KeyboardType.Uri, !busy, submit = { if (state.canConnect) onConnect() })
                            Feedback(state)
                            MainAction(stringResource(R.string.connect_action), state.canConnect, busy, onConnect)
                            var advanced by rememberSaveable { mutableStateOf(false) }
                            if (advanced || state.clientCertificate != null) {
                                ClientCertificateOption(state.clientCertificate, onSelectClientCertificate, onClearClientCertificate)
                            } else TextButton({ advanced = true }) { Text("Advanced settings") }
                        }
                        is ConnectStep.SignIn -> {
                            val capabilities = step.info.capabilities
                            val canRequest = capabilities.accountRequests && !state.cleartextWarning
                            when (page) {
                                AccountPage.Forgot -> {
                                    Headline("Reset password")
                                    Hint("Enter the email linked to your Simply Sound account.")
                                    Entry(state.email, onEmail, "Email address", KeyboardType.Email, !busy,
                                        autofill = ContentType.EmailAddress,
                                        submit = { if (state.validEmail) onReset(false) })
                                    Feedback(state)
                                    MainAction("Send code", state.validEmail && !busy, busy) { onReset(false) }
                                }
                                AccountPage.Verify -> {
                                    Headline("Check your email")
                                    Hint("If ${state.email.trim()} is linked to an account, a code is on its way. It expires in 10 minutes.")
                                    CompositionLocalProvider(LocalAutofillHighlightBrush provides SolidColor(Color.Transparent)) {
                                        Entry(state.resetCode, onResetCode, "Six-digit code", KeyboardType.Number, !busy,
                                            autofill = ContentType.SmsOtpCode)
                                        Entry(state.password, onPasswordChange, "New password", KeyboardType.Password, !busy,
                                            autofill = ContentType.NewPassword)
                                        Entry(state.confirmPassword, onConfirmPassword, "Confirm password", KeyboardType.Password,
                                            !busy, autofill = ContentType.NewPassword, submit = { if (state.canReset) onReset(false) })
                                    }
                                    if (state.password.codePointCount(0, state.password.length) !in 8..256) Hint("Use 8 to 256 characters.")
                                    else if (state.confirmPassword.isNotEmpty() && state.confirmPassword != state.password) {
                                        Hint("Passwords do not match.", true)
                                    }
                                    Feedback(state)
                                    MainAction("Reset password", state.canReset, busy) { onReset(false) }
                                    TextButton({ onReset(true) }, enabled = !busy && state.resendSeconds == 0) {
                                        Text(if (state.resendSeconds > 0) "Resend code in ${state.resendSeconds}s" else "Resend code")
                                    }
                                    TextButton({ onPage(AccountPage.Forgot) }, enabled = !busy) { Text("Change email") }
                                }
                                AccountPage.Changed -> {
                                    Icon(painterResource(DowntifyIcons.CheckCircle), null, Modifier.size(56.dp), tint = scheme.primary)
                                    Headline("Password updated")
                                    Hint("Log in with your new password on each of your devices.")
                                    MainAction("Back to login", true, false) { onPage(AccountPage.Login) }
                                }
                                AccountPage.VerifySignup -> {
                                    Headline("Verify your email")
                                    Hint("We sent a six-digit code to ${state.email.trim()}. It expires in 10 minutes.")
                                    Entry(state.resetCode, onResetCode, "Six-digit code", KeyboardType.Number, !busy,
                                        autofill = ContentType.SmsOtpCode, submit = { if (state.canVerifySignup) onRequest() })
                                    Feedback(state)
                                    MainAction("Verify and request approval", state.canVerifySignup, busy, onRequest)
                                    TextButton(onResendSignup, enabled = !busy && state.resendSeconds == 0) {
                                        Text(if (state.resendSeconds > 0) "Resend code in ${state.resendSeconds}s" else "Resend code")
                                    }
                                    TextButton({ onPage(AccountPage.Signup) }, enabled = !busy) { Text("Change email") }
                                }
                                AccountPage.Pending -> {
                                    Icon(painterResource(DowntifyIcons.History), null, Modifier.size(56.dp), tint = scheme.primary)
                                    Headline("Pending approval")
                                    Hint("Your request is waiting for the server owner’s approval. Once approved, log in again to start listening.")
                                    MainAction("Back to login", true, false) { onPage(AccountPage.Login) }
                                }
                                AccountPage.Signup -> {
                                    Headline("Sign up")
                                    Hint("Enter your email and choose a username.")
                                    val next = { if (state.canContinueSignup) onPage(AccountPage.SignupPassword) }
                                    CompositionLocalProvider(LocalAutofillHighlightBrush provides SolidColor(Color.Transparent)) {
                                        Entry(state.email, onEmail, stringResource(R.string.sign_in_email),
                                            KeyboardType.Email, !busy, autofill = ContentType.EmailAddress)
                                        Entry(state.username, onUsernameChange, stringResource(R.string.sign_in_username),
                                            KeyboardType.Text, !busy, autofill = ContentType.NewUsername,
                                            nameCheck = state.usernameCheck, submit = next)
                                    }
                                    when {
                                        state.username.isNotEmpty() && !state.validUsername ->
                                            Hint("Use 3 to 32 letters, numbers, dots, underscores or dashes.")
                                        state.usernameCheck == UsernameCheck.Taken -> Hint("That username is taken.", true)
                                        state.usernameCheck == UsernameCheck.Unavailable -> Hint("We’ll check your username when you request the code.")
                                    }
                                    Feedback(state)
                                    MainAction("Next", state.canContinueSignup, busy, next)
                                }
                                AccountPage.SignupPassword -> {
                                    Headline("Create a password")
                                    Hint("Use 8 to 256 characters. We’ll send a code to ${state.email.trim()}.")
                                    CompositionLocalProvider(LocalAutofillHighlightBrush provides SolidColor(Color.Transparent)) {
                                        Entry(state.password, onPasswordChange, stringResource(R.string.sign_in_password),
                                            KeyboardType.Password, !busy, autofill = ContentType.NewPassword)
                                        Entry(state.confirmPassword, onConfirmPassword, "Confirm password",
                                            KeyboardType.Password, !busy, autofill = ContentType.NewPassword,
                                            submit = { if (state.canRequest) onRequest() })
                                    }
                                    if (state.confirmPassword.isNotEmpty() && state.confirmPassword != state.password) {
                                        Hint("Passwords do not match.", true)
                                    }
                                    Feedback(state)
                                    MainAction("Send code", state.canRequest, busy, onRequest)
                                }
                                AccountPage.Login -> {
                                    // Keep password manager support without Compose's yellow fill.
                                    CompositionLocalProvider(LocalAutofillHighlightBrush provides SolidColor(Color.Transparent)) {
                                        if (state.legacyLogin) {
                                            Entry(state.email, onEmail, stringResource(R.string.sign_in_username),
                                                KeyboardType.Text, !busy, autofill = ContentType.Username)
                                        } else Entry(state.email, onEmail, stringResource(R.string.sign_in_email),
                                            KeyboardType.Email, !busy, autofill = ContentType.EmailAddress)
                                        Entry(state.password, onPasswordChange, stringResource(R.string.sign_in_password),
                                            KeyboardType.Password, !busy, autofill = ContentType.Password,
                                            submit = { if (state.canSignIn) onSignIn() })
                                    }
                                    Feedback(state)
                                    MainAction("Log in", state.canSignIn, busy, onSignIn, stringResource(R.string.sign_in_action))
                                    TextButton(onToggleLegacy, enabled = !busy) {
                                        Text(if (state.legacyLogin) "Log in with email" else "No email yet? Use username")
                                    }
                                    if (capabilities.passwordReset && !state.cleartextWarning) {
                                        TextButton({ onPage(AccountPage.Forgot) }, enabled = !busy) { Text("Forgot password?") }
                                    }
                                    if (canRequest) {
                                        OutlinedButton(
                                            onClick = { onPage(AccountPage.Signup) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                            enabled = !busy,
                                        ) {
                                            Text("Sign up", color = scheme.onSurface, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (login) {
                        TextButton(onBackToAddress, enabled = !busy) {
                            Text(stringResource(R.string.connect_other_server), color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundMark(large: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            com.henriquesebastiao.downtify.feature.settings.markPainter(),
            contentDescription = null,
            modifier = Modifier.size(if (large) 132.dp else 108.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Simply Sound", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(if (large) 16.dp else 8.dp))
    }
}

@Composable
private fun Entry(
    value: String, change: (String) -> Unit, label: String, type: KeyboardType, enabled: Boolean,
    autofill: ContentType? = null, nameCheck: UsernameCheck? = null, submit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    val password = type == KeyboardType.Password
    val username = autofill == ContentType.Username || autofill == ContentType.NewUsername
    TextField(
        value, { change(if (username) it.bareUsername() else it) },
        Modifier.fillMaxWidth().semantics { if (autofill != null) contentType = autofill },
        enabled = enabled, singleLine = true, label = { Text(label) },
        shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false,
            imeAction = if (submit == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit?.invoke() }),
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = when {
            password -> ({
                IconButton({ visible = !visible }) {
                    Icon(painterResource(if (visible) DowntifyIcons.VisibilityOff else DowntifyIcons.Visibility),
                        stringResource(if (visible) R.string.sign_in_hide_password else R.string.sign_in_show_password))
                }
            })
            nameCheck == UsernameCheck.Checking -> ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
            nameCheck == UsernameCheck.Available -> ({
                Icon(painterResource(DowntifyIcons.CheckCircle), "Username available", tint = MaterialTheme.colorScheme.primary)
            })
            else -> null
        },
    )
}

@Composable
private fun Headline(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center, color = color, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Hint(text: String, error: Boolean = false) {
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Feedback(state: ConnectUiState) {
    (state.message ?: errorText(state.error))?.let { Hint(it, true) }
}

@Composable
private fun MainAction(label: String, enabled: Boolean, busy: Boolean, action: () -> Unit, description: String) {
    Button(onClick = action, enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = description }) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MainAction(label: String, enabled: Boolean, busy: Boolean, action: () -> Unit) =
    MainAction(label, enabled, busy, action, label)

@Composable
private fun errorText(error: ConnectError?): String? = when (error) {
    null -> null
    ConnectError.InvalidAddress -> stringResource(R.string.connect_error_invalid)
    ConnectError.Unreachable -> stringResource(R.string.connect_error_unreachable)
    ConnectError.NotDowntify -> stringResource(R.string.connect_error_not_downtify)
    is ConnectError.TooNew -> stringResource(R.string.connect_error_too_new, error.version)
    ConnectError.WrongPassword -> stringResource(R.string.sign_in_error_wrong)
    ConnectError.SignInOff -> stringResource(R.string.sign_in_error_off)
    is ConnectError.SignInFailed -> stringResource(R.string.sign_in_error_failed, error.status)
    is ConnectError.TooManyAttempts -> stringResource(R.string.sign_in_error_too_many, error.secondsLeft)
}

private const val LOCAL_NETWORK_SDK = 37
private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
private fun ClientCertificateOption(
    certificateAlias: String?,
    onSelect: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isSelected = certificateAlias != null
    Surface(
        onClick = onSelect,
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) scheme.secondaryContainer.copy(alpha = 0.4f) else scheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) scheme.primary.copy(alpha = 0.6f) else scheme.outlineVariant.copy(alpha = 0.5f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Icon(
                painter = painterResource(if (isSelected) DowntifyIcons.LockOpen else DowntifyIcons.Terms),
                contentDescription = null,
                tint = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.connect_client_certificate),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = certificateAlias ?: stringResource(R.string.settings_client_certificate_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSelected) scheme.onSecondaryContainer else scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(DowntifyIcons.Close),
                        contentDescription = stringResource(R.string.connect_client_certificate_clear),
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Icon(
                    painter = painterResource(DowntifyIcons.ChevronRight),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
