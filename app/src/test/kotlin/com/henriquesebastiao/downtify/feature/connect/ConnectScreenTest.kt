package com.henriquesebastiao.downtify.feature.connect

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A short phone: every step must fit it without scrolling. Native graphics, so text is measured
// as on a device and the fit checks mean something.
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConnectScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val resetServer = ConnectStep.SignIn("https://music.example.com", ServerInfo(
        "example", "example", "Simply Sound", "3.16.1", 1, true,
        Capabilities(passwordSignIn = true, passwordReset = true, accountRequests = true),
    ))

    @Test fun forgotPasswordOpensFromLogin() {
        var next: AccountPage? = null
        show(ConnectUiState(step = resetServer), onPage = { next = it })
        compose.onNodeWithText("Forgot password?").assertIsDisplayed().performClick()
        assertEquals(AccountPage.Forgot, next)
    }

    @Test fun newPasswordsMustMatchAndCodePreservesLeadingZeros() {
        val fields = ConnectUiState(step = resetServer, page = AccountPage.Verify, email = "lee@example.com",
            resetCode = "001234", password = "a password", confirmPassword = "a password", resendSeconds = 53)
        assertTrue(fields.canReset)
        assertTrue(!fields.copy(confirmPassword = "wrong password").canReset)
        assertTrue(!fields.copy(resetCode = "1234").canReset)
        show(fields)
        compose.onNodeWithText("Reset password").assertIsEnabled().assertIsDisplayed()
        compose.onNodeWithText("Resend code in 53s").assertIsNotEnabled()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "reset-code.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private val base = "http://192.168.1.20:8000"

    /** A server from before app sign-in: it only pairs. */
    private val info = ServerInfo("cf12", "nas.local", "Downtify", "3.2.0", 1, true, Capabilities())
    private val signInInfo = info.copy(capabilities = Capabilities(pairing = true, passwordSignIn = true))

    @Suppress("LongParameterList")
    private fun show(
        state: ConnectUiState,
        onAddressChange: (String) -> Unit = {},
        onSelectClientCertificate: () -> Unit = {},
        onClearClientCertificate: () -> Unit = {},
        onConnect: () -> Unit = {},
        onEmail: (String) -> Unit = {},
        onSignIn: () -> Unit = {},
        onRequest: () -> Unit = {},
        onResendSignup: () -> Unit = {},
        onPage: (AccountPage) -> Unit = {},
        onBackToAddress: () -> Unit = {},
    ) = compose.setContent {
        DowntifyTheme {
            ConnectScreen(
                state = state,
                onAddressChange = onAddressChange,
                onSelectClientCertificate = onSelectClientCertificate,
                onClearClientCertificate = onClearClientCertificate,
                onPickDiscovered = {},
                onConnect = onConnect,
                onUsernameChange = {},
                onEmail = onEmail,
                onPasswordChange = {},
                onSignIn = onSignIn,
                onRequest = onRequest,
                onResendSignup = onResendSignup,
                onPage = onPage,
                onBackToAddress = onBackToAddress,
            )
        }
    }

    @Test
    fun connectIsDisabledUntilAnAddressIsTyped() {
        var typed = ""
        var connected = false
        show(ConnectUiState(searching = false), onAddressChange = { typed = it }, onConnect = { connected = true })
        compose.onNodeWithContentDescription("Connect").assertIsNotEnabled()
        compose.onNodeWithText("Scan a pairing QR code").assertDoesNotExist()
        compose.onNodeWithText("Server address").performTextInput("192.168.1.20")
        assertEquals("192.168.1.20", typed)
        assertTrue(!connected)
    }

    @Test
    fun connectCallsBackWhenAnAddressIsPresent() {
        var connected = false
        show(ConnectUiState(address = base, searching = false), onConnect = { connected = true })
        compose.onNodeWithContentDescription("Connect").assertIsEnabled().performClick()
        assertTrue(connected)
    }

    @Test
    fun signInNeedsAnEmailAndAPassword() {
        var typed = ""
        show(ConnectUiState(page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo)), onEmail = { typed = it })
        compose.onNodeWithText("Step 2 of 2").assertDoesNotExist()
        compose.onNodeWithText("Password").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sign in").assertIsNotEnabled()
        compose.onNodeWithText("Username").assertDoesNotExist()
        compose.onNodeWithText("Email address").performTextInput("maria@example.com")
        assertEquals("maria@example.com", typed)
    }

    @Test
    fun aFilledFormSignsInFromTheForm() {
        var signedIn = false
        show(
            ConnectUiState(page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo), email = "maria@example.com", password = "correct horse"),
            onSignIn = { signedIn = true },
        )
        compose.onNodeWithContentDescription("Sign in").assertIsEnabled().performClick()
        assertTrue(signedIn)
    }

    @Test
    fun aWrongPasswordIsShownAndThePasswordCanBeShown() {
        show(
            ConnectUiState(
                page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo),
                email = "maria@example.com",
                password = "nope",
                error = ConnectError.WrongPassword,
            ),
        )
        compose.onNodeWithText("Wrong email or password.").assertExists()
        // Hidden behind dots until asked.
        compose.onNodeWithText("••••").assertExists()
        compose.onNodeWithContentDescription("Show password").performClick()
        compose.onNodeWithText("••••").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hide password").assertExists()
    }

    @Test
    fun onlyEmailAndPasswordAreOfferedForLogin() {
        show(ConnectUiState(page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo)))
        compose.onNodeWithText("Email address").assertIsDisplayed()
        compose.onNodeWithText("Pair with a code").assertDoesNotExist()
        compose.onNodeWithText("Use another server").assertIsDisplayed()
    }

    @Test
    fun usernamesCannotBeSubmittedAsEmailAddresses() {
        show(ConnectUiState(page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo),
            email = "maria", password = "correct horse"))
        compose.onNodeWithContentDescription("Sign in").assertIsNotEnabled()
    }

    @Test
    fun olderAccountsCanExplicitlyChooseUsername() {
        val state = ConnectUiState(page = AccountPage.Login, step = ConnectStep.SignIn(base, signInInfo),
            email = "maria", password = "correct horse", legacyLogin = true)
        show(state)
        compose.onNodeWithContentDescription("Sign in").assertIsEnabled()
        compose.onNodeWithText("Log in with email").assertExists()
        check(!state.copy(page = AccountPage.Signup).canRequest)
    }

    @Test
    fun disabledLoginOffersNoPairingFallback() {
        show(ConnectUiState(address = base, error = ConnectError.SignInOff))
        compose.onNodeWithText("Email and password login is unavailable", substring = true).assertExists()
        compose.onNodeWithText("Pairing code").assertDoesNotExist()
        compose.onNodeWithText("Scan a pairing QR code").assertDoesNotExist()
        compose.onNodeWithText("Server address").assertExists()
    }

    @Test
    fun whileConnectingTheButtonWaitsInsteadOfConnectingAgain() {
        var connected = 0
        show(ConnectUiState(address = base, searching = false, busy = true), onConnect = { connected++ })
        compose.onNodeWithContentDescription("Connect").assertIsNotEnabled().performClick()
        assertEquals(0, connected)
    }

    @Test
    fun offersOnlySupportedMethods() {
        show(ConnectUiState(step = ConnectStep.SignIn(base, signInInfo)))
        compose.onNodeWithText("Log in").assertIsDisplayed()
        compose.onNodeWithText("Sign up").assertDoesNotExist()
    }

    private val accounts = ConnectStep.SignIn("https://music.example.com",
        info.copy(capabilities = Capabilities(passwordSignIn = true, accountRequests = true)))

    @Test
    fun connectingOpensLoginImmediatelyWithoutExposingTheServer() {
        var next: AccountPage? = null
        var changeServer = false
        show(ConnectUiState(step = accounts), onPage = { next = it }, onBackToAddress = { changeServer = true })
        compose.onNodeWithText("Pair with a code").assertDoesNotExist()
        compose.onNodeWithText("Your music.").assertDoesNotExist()
        compose.onNodeWithText("music.example.com", substring = true).assertDoesNotExist()
        compose.onNodeWithText(accounts.info.name, substring = true).assertDoesNotExist()
        listOf("Email address", "Password", "Log in").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Sign up").assertIsDisplayed().performClick()
        assertEquals(AccountPage.Signup, next)
        compose.onNodeWithText("Use another server").assertIsDisplayed().performClick()
        assertTrue(changeServer)
    }

    @Test
    fun loginAcceptsAPastedHandleWithoutSendingThePrefix() {
        var submitted = ""
        show(ConnectUiState(step = accounts, legacyLogin = true, email = "listener"),
            onEmail = { submitted = it })
        compose.onNodeWithText("listener").assertIsDisplayed()
        compose.onNodeWithText("@listener").assertDoesNotExist()
        compose.onNodeWithText("Username").performTextReplacement("@lee")
        assertEquals("lee", submitted)
    }

    private val details = ConnectUiState(step = accounts, page = AccountPage.Signup, username = "Lee",
        email = "lee@example.com", usernameCheck = UsernameCheck.Available)

    private fun preview(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun signupStartsWithOnlyEmailAndBareUsername() {
        var next: AccountPage? = null
        show(details, onPage = { next = it }, onRequest = { error("no email before confirmation") })
        compose.onNodeWithText("Lee").assertIsDisplayed()
        compose.onNodeWithText("@Lee").assertDoesNotExist()
        compose.onNodeWithText("Email address").assertIsDisplayed()
        compose.onNodeWithContentDescription("Username available").assertIsDisplayed()
        compose.onNodeWithText("Password").assertDoesNotExist()
        compose.onNodeWithText("Send code").assertDoesNotExist()
        preview("signup-details")
        compose.onNodeWithText("Next").assertIsEnabled().performClick()
        assertEquals(AccountPage.SignupPassword, next)
    }

    @Test fun unavailableNamesAndInvalidEmailsCannotAdvance() {
        assertTrue(!details.copy(email = "not an email").canContinueSignup)
        assertTrue(!details.copy(username = "ab").canContinueSignup)
        assertTrue(!details.copy(usernameCheck = UsernameCheck.Checking).canContinueSignup)
        assertTrue(!details.copy(cleartextWarning = true).canContinueSignup)
        show(details.copy(usernameCheck = UsernameCheck.Taken))
        compose.onNodeWithText("Next").assertIsNotEnabled()
        compose.onNodeWithText("That username is taken.").assertIsDisplayed()
    }

    private val passwords = details.copy(page = AccountPage.SignupPassword, password = "long enough",
        confirmPassword = "long enough")

    @Test fun matchingPasswordsAreRequiredForBothSubmitPaths() {
        assertTrue(!passwords.copy(password = "short", confirmPassword = "short").canRequest)
        assertTrue(!passwords.copy(confirmPassword = "").canRequest)
        assertTrue(!passwords.copy(password = "x".repeat(257), confirmPassword = "x".repeat(257)).canRequest)
        assertTrue(!passwords.copy(busy = true).canRequest)
        var requests = 0
        var next: AccountPage? = null
        show(passwords.copy(confirmPassword = "does not match"), onRequest = { requests++ }, onPage = { next = it })
        compose.onNodeWithText("Passwords do not match.").assertIsDisplayed()
        compose.onNodeWithText("Confirm password").performImeAction()
        compose.onNodeWithText("Send code").assertIsNotEnabled().performClick()
        assertEquals(0, requests)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(AccountPage.Signup, next)
    }

    @Test fun passwordsAreSeparateFromIdentityFieldsAndCodeEntry() {
        var requests = 0
        show(passwords, onRequest = { requests++ }, onSignIn = { error("must not sign in") })
        compose.onNodeWithText("Email address").assertDoesNotExist()
        compose.onNodeWithText("Username").assertDoesNotExist()
        compose.onNodeWithText("Password").assertIsDisplayed()
        compose.onNodeWithText("Confirm password").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)).assertCountEquals(2)
        compose.onNodeWithText("Six-digit code").assertDoesNotExist()
        preview("signup-password")
        compose.onNodeWithText("Send code").assertIsEnabled().performClick()
        assertEquals(1, requests)
    }

    @Test fun signupRequiresSixDigitsAndKeepsResendSeparateFromApproval() {
        val state = ConnectUiState(step = accounts, page = AccountPage.VerifySignup, username = "Lee",
            email = "lee@example.com", password = "long enough", confirmPassword = "long enough", resetCode = "001234", resendSeconds = 42)
        assertTrue(state.canVerifySignup)
        assertTrue(!state.copy(resetCode = "01234").canVerifySignup)
        assertTrue(!state.copy(resetCode = "00123a").canVerifySignup)
        var submitted = 0
        var next: AccountPage? = null
        show(state, onPage = { next = it }, onRequest = { submitted++ })
        compose.onNodeWithText("Verify your email").assertIsDisplayed()
        compose.onNodeWithText("001234").assertIsDisplayed()
        compose.onNodeWithText("Resend code in 42s").assertIsNotEnabled()
        compose.onNodeWithText("Verify and request approval").assertIsEnabled().performClick()
        assertEquals(1, submitted)
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "signup-code.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(AccountPage.SignupPassword, next)
        compose.onNodeWithText("Change email").performClick()
        assertEquals(AccountPage.Signup, next)
    }

    @Test fun signupCanResendWithAnEmptyCode() {
        var sent = 0
        show(ConnectUiState(step = accounts, page = AccountPage.VerifySignup, username = "Lee",
            email = "lee@example.com", password = "long enough", confirmPassword = "long enough"), onResendSignup = { sent++ })
        compose.onNodeWithText("Verify and request approval").assertIsNotEnabled()
        compose.onNodeWithText("Resend code").assertIsEnabled().performClick()
        assertEquals(1, sent)
    }

    @Test
    fun pendingAccountHasNoLibraryAccess() {
        var next: AccountPage? = null
        show(ConnectUiState(step = accounts, page = AccountPage.Pending), onPage = { next = it })
        compose.onNodeWithText("Pending approval").assertIsDisplayed()
        compose.onNodeWithText("Back to login").assertIsDisplayed().performClick()
        assertEquals(AccountPage.Login, next)
        compose.onNodeWithText("Password").assertDoesNotExist()
    }

    @Test
    fun clientCertificateCanBeSelectedAndClearedFromTheAddressField() {
        var selected = false
        var cleared = false
        show(
            ConnectUiState(address = base, clientCertificate = "cloudflare-mtls", searching = false),
            onSelectClientCertificate = { selected = true },
            onClearClientCertificate = { cleared = true },
        )
        compose.onNodeWithText("Client certificate").assertExists()
        compose.onNodeWithText("cloudflare-mtls").assertExists()
        compose.onNodeWithContentDescription("Remove client certificate").performClick()
        assertTrue(cleared)
        assertTrue(!selected)
    }

}
