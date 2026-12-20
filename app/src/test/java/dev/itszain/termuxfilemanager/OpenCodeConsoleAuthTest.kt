package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.data.OpenCodeConsoleAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class OpenCodeConsoleAuthTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        AiSecureStore.saveKey(context, "opencode_console_oauth", "")
    }

    @After fun tearDown() {
        scope.cancel()
        AiSecureStore.saveKey(context, "opencode_console_oauth", "")
        server.shutdown()
    }

    private fun auth(opened: (String) -> Unit = {}) = OpenCodeConsoleAuth(
        context = context,
        scope = scope,
        client = OkHttpClient(),
        server = server.url("/console").toString().trimEnd('/'),
        openVerification = opened,
        wait = { delay(1) }
    )

    @Test fun deviceOAuthOpensVerificationUrlPollsValidatesAndStoresOrganization() = runBlocking {
        val opened = mutableListOf<String>()
        val auth = auth { opened += it }
        server.enqueue(
            MockResponse().setBody(
                """{"device_code":"device-123","user_code":"ABCD-EFGH","verification_uri_complete":"https://opencode.ai/console/device?code=ABCD-EFGH","expires_in":120,"interval":1}"""
            )
        )
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"authorization_pending"}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"access_token":"access-live","refresh_token":"refresh-live","expires_in":3600,"org_id":"org-2"}"""
            )
        )
        server.enqueue(MockResponse().setBody("""{"id":"user-1","email":"zain@example.com"}"""))
        server.enqueue(
            MockResponse().setBody(
                """[{"id":"org-1","name":"A Workspace"},{"id":"org-2","name":"Z Workspace"}]"""
            )
        )

        auth.login()
        withTimeout(10_000) {
            while (!auth.state.value.connected) delay(10)
        }

        assertEquals("zain@example.com", auth.state.value.email)
        assertEquals("Z Workspace", auth.state.value.organization)
        assertEquals("org-2", auth.state.value.organizationId)
        assertEquals(
            listOf("https://opencode.ai/console/device?code=ABCD-EFGH"),
            opened
        )
        assertEquals("access-live", auth.accessToken())

        val deviceRequest = server.takeRequest()
        assertEquals("/console/auth/device/code", deviceRequest.path)
        val deviceBody = JSONObject(deviceRequest.body.readUtf8())
        assertEquals("opencode-cli", deviceBody.getString("client_id"))
        assertTrue(deviceBody.getBoolean("supports_org_scope"))

        val pendingRequest = server.takeRequest()
        assertEquals("/console/auth/device/token", pendingRequest.path)
        assertEquals(
            "urn:ietf:params:oauth:grant-type:device_code",
            JSONObject(pendingRequest.body.readUtf8()).getString("grant_type")
        )
        val completedRequest = server.takeRequest()
        assertEquals("/console/auth/device/token", completedRequest.path)
        assertEquals("device-123", JSONObject(completedRequest.body.readUtf8()).getString("device_code"))
        assertEquals("Bearer access-live", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer access-live", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun expiredAccessTokenRefreshesAndPersistsRotatedRefreshToken() = runBlocking {
        val saved = JSONObject()
            .put("type", "oauth")
            .put("access", "old-access")
            .put("refresh", "old-refresh")
            .put("expiresAt", System.currentTimeMillis() - 1000)
            .put("server", server.url("/console").toString().trimEnd('/'))
            .put("email", "zain@example.com")
            .put("orgID", "org-1")
            .put("orgName", "Workspace")
        AiSecureStore.saveKey(context, "opencode_console_oauth", saved.toString())
        server.enqueue(
            MockResponse().setBody(
                """{"access_token":"new-access","refresh_token":"new-refresh","expires_in":3600}"""
            )
        )
        val auth = auth()
        auth.load()

        assertEquals("new-access", auth.accessToken())
        val request = server.takeRequest()
        assertEquals("/console/auth/device/token", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("refresh_token", body.getString("grant_type"))
        assertEquals("old-refresh", body.getString("refresh_token"))
        val stored = JSONObject(AiSecureStore.getKey(context, "opencode_console_oauth"))
        assertEquals("new-access", stored.getString("access"))
        assertEquals("new-refresh", stored.getString("refresh"))
        assertTrue(stored.getLong("expiresAt") > System.currentTimeMillis())
    }

    @Test fun logoutRevokesRefreshTokenAndClearsLocalSession() = runBlocking {
        val saved = JSONObject()
            .put("type", "oauth")
            .put("access", "access-live")
            .put("refresh", "refresh-live")
            .put("expiresAt", System.currentTimeMillis() + 3_600_000)
            .put("server", server.url("/console").toString().trimEnd('/'))
            .put("email", "zain@example.com")
        AiSecureStore.saveKey(context, "opencode_console_oauth", saved.toString())
        val auth = auth()
        auth.load()
        server.enqueue(MockResponse().setResponseCode(204))

        auth.logout()

        assertFalse(auth.state.value.connected)
        val request = server.takeRequest()
        assertEquals("/console/auth/oauth/revoke", request.path)
        assertTrue(request.body.readUtf8().contains("refresh-live"))
        assertTrue(AiSecureStore.getKey(context, "opencode_console_oauth").isNotBlank())
        assertFalse(JSONObject(AiSecureStore.getKey(context, "opencode_console_oauth")).has("access"))
    }
}
