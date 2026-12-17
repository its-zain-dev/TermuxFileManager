package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.data.AppDatabase
import dev.itszain.termuxfilemanager.data.OpenCodeManager
import dev.itszain.termuxfilemanager.data.TermuxGateway
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class OpenCodeRemoteTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var manager: OpenCodeManager

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        AiSecureStore.settings(context).edit().clear().commit()
        context.getSharedPreferences(AiSecureStore.PREF, 0).edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer()
        server.start()
        manager = OpenCodeManager(context, TermuxGateway(context, database.dao()))
    }

    @After fun close() {
        server.shutdown()
        database.close()
    }

    private fun invalidUrl(raw: String) {
        val error = assertThrows(IllegalArgumentException::class.java) { OpenCodeManager.normalizeRemoteUrl(raw) }
        assertEquals("opencode_remote_invalid_url", error.message)
    }

    @Test fun normalizeRemoteUrlAcceptsHttpsAndLoopbackHttpOnly() {
        assertEquals("https://example.com", OpenCodeManager.normalizeRemoteUrl("  https://example.com/  "))
        assertEquals("https://example.com:8443/opencode", OpenCodeManager.normalizeRemoteUrl("HTTPS://Example.COM:8443/opencode/"))
        assertEquals("http://127.0.0.1:4096", OpenCodeManager.normalizeRemoteUrl("http://127.0.0.1:4096/"))
        assertEquals("http://localhost:4096", OpenCodeManager.normalizeRemoteUrl("http://localhost:4096"))
        assertEquals("http://[::1]:4096", OpenCodeManager.normalizeRemoteUrl("http://[::1]:4096"))

        val insecure = assertThrows(IllegalArgumentException::class.java) {
            OpenCodeManager.normalizeRemoteUrl("http://example.com")
        }
        assertEquals("opencode_remote_insecure", insecure.message)
        val loopbackLookalike = assertThrows(IllegalArgumentException::class.java) {
            OpenCodeManager.normalizeRemoteUrl("http://127.0.0.1.example.com")
        }
        assertEquals("opencode_remote_insecure", loopbackLookalike.message)

        invalidUrl("")
        invalidUrl("   ")
        invalidUrl("example.com")
        invalidUrl("ftp://example.com")
        invalidUrl("https://user:pass@example.com")
        invalidUrl("https://example.com/?token=1")
        invalidUrl("https://example.com/#frag")
        invalidUrl("https://example.com:99999")
    }

    @Test fun configureRemoteConnectsListsModelsAndSurvivesRestart() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"location\":{\"directory\":\"/srv\"},\"data\":null}"))
        val configured = manager.configureRemote("  http://localhost:${server.port}/  ", " ")
        val base = "http://localhost:${server.port}"
        assertTrue(configured.remote)
        assertTrue(configured.running)
        assertTrue(configured.checked)
        assertTrue(configured.supported && configured.installed && configured.compatible)
        assertEquals(base, configured.url)

        val probeRequest = server.takeRequest()
        assertEquals("/api/model/default", probeRequest.path)
        assertNull(probeRequest.getHeader("Authorization"))

        val prefs = AiSecureStore.settings(context)
        assertTrue(prefs.getBoolean("opencode_remote_enabled", false))
        assertEquals(base, prefs.getString("opencode_remote_url", ""))
        assertTrue(manager.isRemoteActive())
        val connection = manager.remoteConnection()
        assertNotNull(connection)
        assertTrue(connection!!.remote)
        assertEquals(base, connection.url)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                "{\"location\":{},\"data\":[" +
                    "{\"providerID\":\"openai\",\"modelID\":\"gpt-5\"}," +
                    "{\"providerID\":\"acme\",\"id\":\"m1\"}," +
                    "{\"providerID\":\"openai\",\"modelID\":\"gpt-5\"}," +
                    "{\"providerID\":\"missing-id\"}]}"
            )
        )
        assertEquals(listOf("openai/gpt-5", "acme/m1"), manager.models(force = true))
        val modelsRequest = server.takeRequest()
        assertEquals("/api/model", modelsRequest.path)
        assertNull(modelsRequest.getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"location\":{},\"data\":null}"))
        val restarted = OpenCodeManager(context, TermuxGateway(context, database.dao()))
        assertTrue(restarted.isRemoteActive())
        assertTrue(restarted.status.value.remote)
        assertFalse(restarted.status.value.checked)
        val refreshed = restarted.refresh(force = true)
        assertTrue(refreshed.running)
        assertEquals(base, refreshed.url)
        assertEquals("/api/model/default", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(503).setBody("down"))
        val offline = manager.refresh(force = true)
        assertFalse(offline.running)
        assertTrue(offline.remote)
        assertEquals("opencode_remote_unreachable", offline.message)

        manager.disableRemote()
        assertFalse(manager.isRemoteActive())
        assertFalse(manager.status.value.remote)
        assertFalse(prefs.getBoolean("opencode_remote_enabled", true))
        assertEquals("", context.getSharedPreferences(AiSecureStore.PREF, 0).getString("key_opencode_remote_pw", ""))
    }

    @Test fun configureRemoteRejectsUnauthorizedOrUnreachableServers() {
        runBlocking {
            server.enqueue(MockResponse().setResponseCode(401).setBody("no"))
            try {
                manager.configureRemote("http://localhost:${server.port}", "")
                org.junit.Assert.fail("Expected authentication failure")
            } catch (error: IllegalStateException) {
                assertEquals("opencode_auth_failed", error.message)
            }
            assertFalse(manager.isRemoteActive())

            server.enqueue(MockResponse().setResponseCode(503).setBody("down"))
            try {
                manager.configureRemote("http://localhost:${server.port}", "")
                org.junit.Assert.fail("Expected unreachable failure")
            } catch (error: IllegalStateException) {
                assertEquals("opencode_remote_unreachable", error.message)
            }
            assertFalse(manager.isRemoteActive())

            val requestsBefore = server.requestCount
            try {
                manager.configureRemote("https://example.com/?x=1", "")
                org.junit.Assert.fail("Expected invalid URL failure")
            } catch (error: IllegalArgumentException) {
                assertEquals("opencode_remote_invalid_url", error.message)
            }
            assertEquals(requestsBefore, server.requestCount)
        }
    }
}
