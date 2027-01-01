package com.henriquesebastiao.downtify.feature.connect

import android.Manifest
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.R as DesignR
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.PairingPayload
import com.henriquesebastiao.downtify.core.model.ServerAddress
import com.henriquesebastiao.downtify.core.network.discovery.DiscoveredServer
import com.henriquesebastiao.downtify.ui.common.chooseClientCertificate

@Composable
fun ConnectRoute(
    pairingRequest: PairingPayload?,
    onPairingRequestHandled: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectViewModel = hiltViewModel(),
) {
    val flowState by viewModel.uiState.collectAsStateWithLifecycle()
    val state = flowState.copy(
        address = viewModel.address,
        code = viewModel.code,
        username = viewModel.username,
        password = viewModel.password,
        email = viewModel.email,
    )
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("connection", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(state.step) {
        val url = (state.step as? ConnectStep.SignIn)?.baseUrl
        if (url != null && url.startsWith("https://")) prefs.edit().putString("server", url).apply()
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var localNetworkDenied by remember { mutableStateOf(false) }
    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNetworkDenied = !granted
        viewModel.startDiscovery()
    }
    LaunchedEffect(Unit) {
        if (pairingRequest == null && state.step == ConnectStep.Address && !state.busy && state.address.isBlank()) {
            prefs.getString("server", null)?.let {
                viewModel.onAddressChange(it)
                viewModel.connect()
                return@LaunchedEffect
            }
        }
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.step, state.busy) {
        if (state.step != ConnectStep.Address || state.busy || pairingRequest != null) return@LaunchedEffect
        // Android 17+ keeps apps off the home network without this; a typed
        // 192.168.x.x address, the stream and the WebSocket all need it.
        val needed = Build.VERSION.SDK_INT >= LOCAL_NETWORK_SDK &&
            ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        if (needed && !asked) {
            asked = true
            localNetwork.launch(ACCESS_LOCAL_NETWORK)
        } else viewModel.startDiscovery()
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) viewModel.startScan()
    }

    LaunchedEffect(pairingRequest) {
        if (pairingRequest != null) {
            viewModel.onPairingPayload(pairingRequest)
            onPairingRequestHandled()
        }
    }

    if (state.scanning) {
        BackHandler { viewModel.stopScan() }
        QrScanner(onResult = viewModel::onScannedText, onClose = viewModel::stopScan, modifier = modifier)
        return
    }

    ConnectScreen(
        state = state,
        onPage = viewModel::changePage,
        onRequest = viewModel::request,
        onEmail = viewModel::onEmailChange,
        permissionDenied = permissionDenied,
        localNetworkDenied = localNetworkDenied,
        onAddressChange = viewModel::onAddressChange,
        onPickDiscovered = viewModel::onPickDiscovered,
        onConnect = viewModel::connect,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSignIn = viewModel::signIn,
        onUsePairingCode = viewModel::usePairingCode,
        onUsePassword = viewModel::usePassword,
        onCodeChange = viewModel::onCodeChange,
        onPair = viewModel::pair,
        onBackToAddress = {
            prefs.edit().remove("server").apply()
            viewModel.backToAddress()
        },
        onScan = {
            permissionDenied = false
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            if (granted == PackageManager.PERMISSION_GRANTED) {
                viewModel.startScan()
            } else {
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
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
    onUsePairingCode: () -> Unit,
    onUsePassword: () -> Unit,
    onCodeChange: (String) -> Unit,
    onPair: () -> Unit,
    onBackToAddress: () -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
    permissionDenied: Boolean = false,
    localNetworkDenied: Boolean = false,
    onSelectClientCertificate: () -> Unit = {},
    onClearClientCertificate: () -> Unit = {},
    onPage: (AccountPage) -> Unit = {},
    onEmail: (String) -> Unit = {},
    onRequest: () -> Unit = {},
) {
    val page = state.page
    val step = state.step
    val sign = step as? ConnectStep.SignIn
    val welcome = sign != null && page == AccountPage.Welcome
    val address = step == ConnectStep.Address
    val busy = state.busy
    val scheme = MaterialTheme.colorScheme
    val back = when {
        sign != null && !welcome -> { { onPage(AccountPage.Welcome) } }
        step is ConnectStep.Pair && step.info.capabilities.passwordSignIn -> onUsePassword
        else -> onBackToAddress
    }
    BackHandler(enabled = !address) { if (!busy) back() }
    Surface(modifier.fillMaxSize(), color = scheme.background) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                scheme.primary.copy(alpha = if (welcome) 0.14f else 0.07f),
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
                    if (!address && !welcome) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = back, enabled = !busy) {
                                Icon(painterResource(DowntifyIcons.Back), "Back")
                            }
                            Text("Simply Sound", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (address || welcome) SoundMark(welcome)
                    if (state.revoked && (address || welcome)) Hint(stringResource(R.string.connect_revoked))
                    if (state.cleartextWarning) Hint(stringResource(if (address) R.string.connect_cleartext_warning else R.string.sign_in_cleartext_warning), true)
                    if (permissionDenied) Hint(stringResource(R.string.scan_permission_denied), true)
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
                            ScanAction(stringResource(R.string.connect_scan), !busy, onScan)
                            var advanced by rememberSaveable { mutableStateOf(false) }
                            if (advanced || state.clientCertificate != null) {
                                ClientCertificateOption(state.clientCertificate, onSelectClientCertificate, onClearClientCertificate)
                            } else TextButton({ advanced = true }) { Text("Advanced settings") }
                        }
                        is ConnectStep.Pair -> {
                            Headline(stringResource(R.string.pair_title, step.info.name))
                            Hint(stringResource(R.string.pair_body))
                            Entry(state.code, onCodeChange, stringResource(R.string.pair_code_label), KeyboardType.Ascii,
                                !busy, code = true, submit = { if (state.canPair) onPair() })
                            Feedback(state)
                            MainAction(stringResource(R.string.pair_action), state.canPair, busy, onPair)
                            ScanAction(stringResource(R.string.pair_scan), !busy, onScan)
                            if (step.info.capabilities.passwordSignIn) TextButton({ onUsePassword(); onPage(AccountPage.Login) }, enabled = !busy) {
                                Text(stringResource(R.string.sign_in_use_password), textAlign = TextAlign.Center)
                            }
                        }
                        is ConnectStep.SignIn -> {
                            val capabilities = step.info.capabilities
                            val signup = page == AccountPage.Signup
                            val canRequest = capabilities.accountRequests && !state.cleartextWarning
                            when (page) {
                                AccountPage.Welcome -> {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Headline("Your music.")
                                        Headline("All in one place.", scheme.primary)
                                    }
                                    Hint(step.info.name + "  \u00b7  " + step.baseUrl.substringAfter("://").substringBefore("/"))
                                    Spacer(Modifier.height(24.dp))
                                    Feedback(state)
                                    if (canRequest) MainAction("Sign up", !busy, false) { onPage(AccountPage.Signup) }
                                    if (canRequest) OutlinedButton({ onPage(AccountPage.Login) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy) {
                                        Text("Log in", color = scheme.onSurface, fontWeight = FontWeight.Bold)
                                    } else MainAction("Log in", !busy, busy) { onPage(AccountPage.Login) }
                                    if (busy && canRequest) CircularProgressIndicator(Modifier.size(24.dp))
                                    TextButton(onUsePairingCode, enabled = !busy) { Text(stringResource(R.string.sign_in_use_code)) }
                                }
                                AccountPage.Pending -> {
                                    Icon(painterResource(DowntifyIcons.CheckCircle), null, Modifier.size(56.dp), tint = scheme.primary)
                                    Headline("Request sent")
                                    Hint("The server owner needs to approve your account. Once approved, come back here to log in.")
                                    MainAction("Back to login", true, false) { onPage(AccountPage.Welcome) }
                                }
                                AccountPage.Login, AccountPage.Signup -> {
                                    Headline(if (signup) "Sign up" else "Log in")
                                    Hint(when {
                                        signup -> "Your account needs approval from the server owner."
                                        else -> step.baseUrl.substringAfter("://")
                                    })
                                    if (signup) Entry(state.email, onEmail, "Email address", KeyboardType.Email,
                                        !busy, autofill = ContentType.EmailAddress)
                                    Entry(state.username, onUsernameChange,
                                        if (signup || !capabilities.accountRequests) stringResource(R.string.sign_in_username) else "Email or username",
                                        KeyboardType.Email, !busy, autofill = if (signup) ContentType.NewUsername else ContentType.Username)
                                    val valid = state.canSignIn && (!signup || (state.username.matches(Regex("[A-Za-z0-9._-]{3,32}")) &&
                                        state.password.length in 8..256 && android.util.Patterns.EMAIL_ADDRESS.matcher(state.email.trim()).matches()))
                                    val submit = if (signup) onRequest else onSignIn
                                    Entry(state.password, onPasswordChange, stringResource(R.string.sign_in_password),
                                        KeyboardType.Password, !busy, autofill = if (signup) ContentType.NewPassword else ContentType.Password,
                                        submit = { if (valid) submit() })
                                    if (signup) Hint(when {
                                        state.username.isNotEmpty() && !state.username.matches(Regex("[A-Za-z0-9._-]{3,32}")) ->
                                            "Use 3 to 32 letters, numbers, dots, underscores or dashes."
                                        state.password.length > 256 -> "Use up to 256 characters for your password."
                                        else -> "Use at least 8 characters for your password."
                                    })
                                    Feedback(state)
                                    MainAction(if (signup) "Request approval" else "Log in",
                                        valid, busy, submit, if (signup) "Request approval" else stringResource(R.string.sign_in_action))
                                    if (!signup) TextButton(onUsePairingCode, enabled = !busy) {
                                        Text(stringResource(R.string.sign_in_use_code))
                                    }
                                }
                            }
                        }
                    }
                    if (!address && (welcome || step is ConnectStep.Pair || page == AccountPage.Login)) {
                        TextButton(onBackToAddress, enabled = !busy) {
                            Text(stringResource(R.string.pair_other_server), color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundMark(large: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (large) 168.dp else 116.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0..3) drawCircle(accent.copy(alpha = 0.16f - i * .04f),
                    radius = size.minDimension * (.31f + .06f * i), style = Stroke(1.dp.toPx()))
            }
            Surface(Modifier.size(if (large) 88.dp else 64.dp), shape = RoundedCornerShape(27),
                color = colorResource(DesignR.color.brand_green)) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
        }
        Text("Simply Sound", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(if (large) 16.dp else 8.dp))
    }
}

@Composable
private fun Entry(
    value: String, change: (String) -> Unit, label: String, type: KeyboardType, enabled: Boolean,
    autofill: ContentType? = null, code: Boolean = false, submit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    val password = type == KeyboardType.Password
    TextField(
        value, change, Modifier.fillMaxWidth().semantics { if (autofill != null) contentType = autofill },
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
        visualTransformation = when {
            password && !visible -> PasswordVisualTransformation()
            code -> UppercaseTransformation
            else -> VisualTransformation.None
        },
        trailingIcon = if (!password) null else ({
            IconButton({ visible = !visible }) {
                Icon(painterResource(if (visible) DowntifyIcons.VisibilityOff else DowntifyIcons.Visibility),
                    stringResource(if (visible) R.string.sign_in_hide_password else R.string.sign_in_show_password))
            }
        }),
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
private fun ScanAction(label: String, enabled: Boolean, action: () -> Unit) {
    OutlinedButton(action, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) {
        Icon(painterResource(DowntifyIcons.QrCode), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun errorText(error: ConnectError?): String? = when (error) {
    null -> null
    ConnectError.InvalidAddress -> stringResource(R.string.connect_error_invalid)
    ConnectError.Unreachable -> stringResource(R.string.connect_error_unreachable)
    ConnectError.NotDowntify -> stringResource(R.string.connect_error_not_downtify)
    is ConnectError.TooNew -> stringResource(R.string.connect_error_too_new, error.version)
    ConnectError.WrongCode -> stringResource(R.string.pair_error_wrong_code)
    ConnectError.WrongPassword -> stringResource(R.string.sign_in_error_wrong)
    ConnectError.SignInOff -> stringResource(R.string.sign_in_error_off)
    is ConnectError.SignInFailed -> stringResource(R.string.sign_in_error_failed, error.status)
    is ConnectError.TooManyAttempts -> stringResource(R.string.pair_error_too_many, error.secondsLeft)
    is ConnectError.PairFailed -> stringResource(R.string.pair_error_failed, error.status)
    ConnectError.OtherServer -> stringResource(R.string.pair_error_other_server)
    ConnectError.NotAPairingCode -> stringResource(R.string.scan_not_downtify)
}

private const val LOCAL_NETWORK_SDK = 37
private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** Shows the pairing code uppercase without changing what the keyboard is composing. */
private val UppercaseTransformation = VisualTransformation { text ->
    // Identity offsets need the same length; a few letters (ß → SS) grow when uppercased.
    val upper = text.text.uppercase().takeIf { it.length == text.text.length } ?: text.text
    TransformedText(AnnotatedString(upper), OffsetMapping.Identity)
}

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
