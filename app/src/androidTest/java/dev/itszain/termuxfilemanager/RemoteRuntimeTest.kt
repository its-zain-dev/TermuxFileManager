package dev.itszain.termuxfilemanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.ApprovalPolicy
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

/** Explicitly opt in on a disposable emulator. The test never connects to non-loopback addresses. */
@RunWith(AndroidJUnit4::class)
class RemoteRuntimeTest {
    @Test fun switchAndStartOverPinnedTunnel() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("loopback")=="yes")
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TfmApplication
        val input=File(app.filesDir,"loopback.json")
        val config=JSONObject(input.readText())
        input.delete()
        val profile=ServerProfile(host="127.0.0.1",user="tfm",port=config.getInt("port"),fingerprint=config.getString("pin"))
        val store=ServerStore(app)
        val credentials=JSONObject().put("password",config.getString("password"))
        store.save(profile,credentials)
        Assert.assertEquals(credentials.toString(),store.credentials(profile.id).toString())
        app.switch(profile.id)
        val server=app.graph
        val ssh=requireNotNull(server.ssh)
        Assert.assertTrue(ssh.probe().contains("Linux"))
        val client=RemoteAgent(server,"")
        suspend fun call(op:String, data:JSONObject=JSONObject()) = client.request(data.put("op",op))
        Assert.assertEquals(2,call("install").getInt("version"))
        Assert.assertTrue(call("configure",JSONObject().put("workspace","~/project")
            .put("model","loopback").put("endpoint","http://127.0.0.1:"+config.getInt("modelPort")+"/chat")).getBoolean("ready"))
        // Only new alerts from the just-started job count toward this assertion.
        val baseline=call("watch").getLong("cursor")
        app.getSharedPreferences("alerts",0).edit().putLong("cursor:"+profile.id,baseline).commit()
        val result=call("start",JSONObject().put("text","اختبار الاتصال").put("minutes",0).put("browser",false)
            .put("policy",ApprovalPolicy(mode="auto").json()))
        val id=result.getString("agent")
        server.prefs.edit().putString("remote_chat",id).commit()
        app.switch("")
        Assert.assertFalse(app.graph.remote)
        app.switch(profile.id)
        Assert.assertEquals(id,app.graph.selectedRemote.value)
        AiSecureStore.settings(app).edit().putBoolean("remote_progress",true).putBoolean("background_notifications",true).commit()
        TaskNotifications.watch(app,profile.id)
        Assert.assertTrue(app.graph.remote)
        if (InstrumentationRegistry.getArguments().getString("alerts")=="yes") {
            // No activity is opened. Wait for the actual system channel and deep link.
            val manager=app.getSystemService(android.app.NotificationManager::class.java)
            val expected=(profile.id+"/"+id+"/done").hashCode()
            val alert=withTimeout(150000) {
                var delivered:android.app.Notification?=null
                while (delivered==null) {
                    delay(1000)
                    delivered=manager.activeNotifications.firstOrNull { it.id==expected && it.tag=="task" }?.notification
                }
                requireNotNull(delivered)
            }
            Assert.assertEquals("tfm.task.done",alert.channelId)
            Assert.assertNotNull(alert.contentIntent)
            Assert.assertEquals(android.app.Notification.VISIBILITY_PRIVATE,alert.visibility)
        }
    }
}
