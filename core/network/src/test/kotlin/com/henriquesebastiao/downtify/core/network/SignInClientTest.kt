package com.henriquesebastiao.downtify.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SignInClientTest {
    private val server = MockWebServer()
    private val client = SignInClient(ApiFactory(OkHttpClient()))

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun base() = server.url("/").toString()

    @Test
    fun `signing in trades the password for a device token`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """
                {"token":"dtfy_8uz4_s3cret","device":{"id":"8uz4","name":"Pixel 8"},
                 "server":{"server_id":"cf12","name":"nas"},"user":{"username":"maria","role":"user"}}
                """.trimIndent(),
            ).build(),
        )

        val result = client.signIn(base(), " maria@example.com ", "correct horse", "Pixel 8")

        assertTrue(result is SignInClient.Result.SignedIn)
        val session = (result as SignInClient.Result.SignedIn).session
        assertEquals("dtfy_8uz4_s3cret", session.token)
        assertEquals("8uz4", session.deviceId)
        assertEquals("cf12", session.serverId)
        assertEquals("maria", session.username)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/auth/token", request.url.encodedPath)
        assertEquals(
            """{"username":"maria@example.com","password":"correct horse","device_name":"Pixel 8","platform":"android"}""",
            request.body?.utf8(),
        )
    }

    @Test
    fun resetUsesEmailThenCodeAndNewPassword() = runTest {
        val api = ApiFactory(OkHttpClient()).create(base())
        server.enqueue(MockResponse.Builder().code(202).body("""{"accepted":true}""").build())
        assertTrue(api.requestReset(com.henriquesebastiao.downtify.core.network.dto.ResetRequest("lee@example.com")).accepted)
        assertEquals("/api/auth/password-reset/request", server.takeRequest().url.encodedPath)
        server.enqueue(MockResponse.Builder().body("""{"reset":true}""").build())
        assertTrue(api.confirmReset(com.henriquesebastiao.downtify.core.network.dto.ResetConfirmation(
            "lee@example.com", "001234", "example password",
        )).reset)
        val request = server.takeRequest()
        assertEquals("/api/auth/password-reset/confirm", request.url.encodedPath)
        assertEquals("""{"email":"lee@example.com","code":"001234","password":"example password"}""", request.body?.utf8())
    }

    @Test
    fun `availability checks only send the username`() = runTest {
        val api = ApiFactory(OkHttpClient()).create(base())
        for (available in listOf(false, true)) {
            server.enqueue(MockResponse.Builder().body("""{"available":$available}""").build())
            val result = api.checkSignupUsername(com.henriquesebastiao.downtify.core.network.dto.SignupUsername("lee"))
            assertEquals(available, result.available)
            val check = server.takeRequest()
            assertEquals("/api/auth/signup/username", check.url.encodedPath)
            assertEquals("""{"username":"lee"}""", check.body?.utf8())
        }
    }

    @Test
    fun `an access request returns only pending status`() = runTest {
        server.enqueue(MockResponse.Builder().code(202).body("""{"accepted":true}""").build())
        server.enqueue(MockResponse.Builder().code(202).body("""{"pending":true}""").build())
        val api = ApiFactory(OkHttpClient()).create(base())
        assertTrue(api.sendSignupCode(com.henriquesebastiao.downtify.core.network.dto.SignupEmail(
            "lee", "lee@example.com",
        )).accepted)
        val send = server.takeRequest()
        assertEquals("/api/auth/signup/code", send.url.encodedPath)
        assertEquals("""{"username":"lee","email":"lee@example.com"}""", send.body?.utf8())
        assertTrue(api.signup(com.henriquesebastiao.downtify.core.network.dto.AccountRequest(
            "lee", "lee@example.com", "example password", "001234",
        )).pending)
        val confirm = server.takeRequest()
        assertEquals("/api/auth/signup", confirm.url.encodedPath)
        assertTrue(confirm.body!!.utf8().contains(""""code":"001234""""))
    }

    @Test
    fun `a wrong password is not a wrong code`() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("""{"detail":"Wrong username or password"}""").build())

        assertEquals(SignInClient.Result.WrongPassword, client.signIn(base(), "maria@example.com", "nope", "Pixel 8"))
    }

    @Test
    fun `only a verified pending response opens the approval screen`() = runTest {
        server.enqueue(MockResponse.Builder().code(403).body("""{"detail":"pending_approval"}""").build())
        server.enqueue(MockResponse.Builder().code(403).body("Forbidden").build())

        assertEquals(SignInClient.Result.PendingApproval, client.signIn(base(), "lee@example.com", "password", "Phone"))
        assertEquals(SignInClient.Result.Failed(403), client.signIn(base(), "lee@example.com", "password", "Phone"))
    }

    @Test
    fun `too many attempts waits as long as the server says`() = runTest {
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "42").build())

        assertEquals(
            SignInClient.Result.TooManyAttempts(42),
            client.signIn(base(), "maria@example.com", "nope", "Pixel 8"),
        )
    }

    @Test
    fun `disabled password login returns SignInOff`() = runTest {
        server.enqueue(MockResponse.Builder().code(409).build())

        assertEquals(SignInClient.Result.SignInOff, client.signIn(base(), "maria@example.com", "x", "Pixel 8"))
    }
}
