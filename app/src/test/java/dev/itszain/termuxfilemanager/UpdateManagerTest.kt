package dev.itszain.termuxfilemanager

import dev.itszain.termuxfilemanager.data.AppUpdate
import dev.itszain.termuxfilemanager.data.UpdateManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UpdateManagerTest {
    private val sha = "a".repeat(64)

    private fun release(
        tag: String = "v1.1.0-build.38",
        versionLine: String = "- **Version:** 1.1.0 · **VersionCode:** 10 · **Build:** #38",
        body: String = "",
        includeApk: Boolean = true,
        draft: Boolean = false,
        prerelease: Boolean = false
    ): JSONObject {
        val assets = JSONArray()
        if (includeApk) {
            assets.put(JSONObject().put("name", "Termux-File-Manager-v1.1.0-Android-signed.apk")
                .put("browser_download_url", "https://github.com/its-zain-dev/TermuxFileManager/releases/download/$tag/Termux-File-Manager-v1.1.0-Android-signed.apk")
                .put("size", 2_400_000))
            assets.put(JSONObject().put("name", "Termux-File-Manager-v1.1.0-Android-signed.apk.sha256")
                .put("browser_download_url", "https://github.com/its-zain-dev/TermuxFileManager/releases/download/$tag/Termux-File-Manager-v1.1.0-Android-signed.apk.sha256"))
        }
        val text = body.ifBlank {
            "# Termux File Manager v1.1.0 — Android APK download\n\n" +
                "$versionLine\n" +
                "- **SHA-256:** `$sha`\n\n" +
                "## What's new in v1.1.0\n\n- Remote OpenCode server support\n- In-app GitHub updates\n\n" +
                "## Key features\n\n- File manager"
        }
        return JSONObject()
            .put("tag_name", tag)
            .put("name", "Termux File Manager v1.1.0 | Android APK | Build #38")
            .put("draft", draft)
            .put("prerelease", prerelease)
            .put("html_url", "https://github.com/its-zain-dev/TermuxFileManager/releases/tag/$tag")
            .put("body", text)
            .put("assets", assets)
    }

    @Test fun comparesVersionsAndVersionCodes() {
        assertTrue(UpdateManager.compareVersions("1.1.0", "1.0.0") > 0)
        assertTrue(UpdateManager.compareVersions("1.0.0", "1.1.0") < 0)
        assertEquals(0, UpdateManager.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(UpdateManager.compareVersions("1.0.10", "1.0.9") > 0)
        assertTrue(UpdateManager.compareVersions("1.0.0", "1.0.0-beta") > 0)
        assertTrue(UpdateManager.compareVersions("1.0.0-beta.2", "1.0.0-beta.1") > 0)
    }

    @Test fun parsesSignedReleaseWithChecksumAndVersionCode() {
        val update = UpdateManager.parseRelease(release())
        assertNotNull(update)
        assertEquals("v1.1.0-build.38", update!!.tag)
        assertEquals("1.1.0", update.versionName)
        assertEquals(10, update.versionCode)
        assertEquals(38, update.buildNumber)
        assertEquals(sha, update.sha256)
        assertEquals(2_400_000L, update.apkSize)
        assertTrue(update.apkUrl.endsWith("-signed.apk"))
        assertTrue(update.checksumUrl!!.endsWith(".apk.sha256"))
        assertEquals("- Remote OpenCode server support\n- In-app GitHub updates", update.notes)
        assertTrue(UpdateManager.isNewer(update, "1.0.0", 9))
        assertFalse(UpdateManager.isNewer(update, "1.1.0", 10))
    }

    @Test fun acceptsCodeSkiffApkOnTheOriginalReleaseChannel() {
        val payload = JSONObject(release().toString()
            .replace("Termux-File-Manager-", "CodeSkiff-")
            .replace("Termux File Manager", "CodeSkiff"))
        val update = requireNotNull(UpdateManager.parseRelease(payload))
        assertEquals("CodeSkiff-v1.1.0-Android-signed.apk", update.apkName)
        assertEquals("its-zain-dev/TermuxFileManager", UpdateManager.REPO)
        assertEquals(update.apkUrl + ".sha256", update.checksumUrl)
        assertEquals(sha, update.sha256)
    }

    @Test fun parsesLegacyReleaseWithoutVersionCodeUsingBuildTagFallback() {
        val payload = release(
            tag = "v1.0.0-build.37",
            versionLine = "- **Version:** 1.0.0 · **Build:** #37"
        )
        val update = UpdateManager.parseRelease(payload)
        assertNotNull(update)
        assertEquals("1.0.0", update!!.versionName)
        assertNull(update.versionCode)
        assertEquals(37, update.buildNumber)
        assertFalse(UpdateManager.isNewer(update, "1.0.0", 9))
        assertTrue(UpdateManager.isNewer(update, "0.6.1", 8))
    }

    @Test fun rejectsDraftPrereleaseAndReleasesWithoutApk() {
        assertNull(UpdateManager.parseRelease(release(draft = true)))
        assertNull(UpdateManager.parseRelease(release(prerelease = true)))
        assertNull(UpdateManager.parseRelease(release(includeApk = false)))
        assertNull(UpdateManager.parseRelease(JSONObject().put("tag_name", "v1.1.0")))
    }

    @Test fun acceptsOfficialRenameAndRejectsLookalikesOrMixedChecksumOrigins() {
        val payload = release()
        val assets = payload.getJSONArray("assets")
        val url = "https://github.com/its-zain-dev/CodeSkiff/releases/download/v3.0.0/CodeSkiff.apk"
        assets.getJSONObject(0).put("browser_download_url", url)
        assertNull(UpdateManager.parseRelease(payload)!!.checksumUrl)
        assets.getJSONObject(1).put("browser_download_url", "$url.sha256")
        val update = UpdateManager.parseRelease(payload)!!
        assertEquals(url, update.apkUrl)
        assertEquals("$url.sha256", update.checksumUrl)
        for (other in listOf(url.replace("CodeSkiff/", "CodeSkiff-copy/"), url.replace("its-zain-dev", "another-account"))) {
            assets.getJSONObject(0).put("browser_download_url", other)
            assertNull(UpdateManager.parseRelease(payload))
        }
    }

    @Test fun rejectsApkDownloadUrlsOutsideThisRepository() {
        val payload = release()
        payload.getJSONArray("assets").getJSONObject(0)
            .put("browser_download_url", "https://evil.example/Termux-File-Manager-v1.1.0-Android-signed.apk")
        assertNull(UpdateManager.parseRelease(payload))
    }

    @Test fun fallsBackToChecksumAssetWhenBodyHasNoSha256() {
        val payload = release(body = "# Termux File Manager v1.1.0\n\n- **Version:** 1.1.0 · **VersionCode:** 10 · **Build:** #38")
        val update = UpdateManager.parseRelease(payload)
        assertNotNull(update)
        assertNull(update!!.sha256)
        assertEquals(
            "https://github.com/its-zain-dev/TermuxFileManager/releases/download/v1.1.0-build.38/Termux-File-Manager-v1.1.0-Android-signed.apk.sha256",
            update.checksumUrl
        )
    }

    @Test fun comparesVersionCodeWhenVersionNamesMatch() {
        val update = AppUpdate(
            tag = "v1.0.0-build.38", versionName = "1.0.0", versionCode = 10, buildNumber = 38,
            notes = "", apkUrl = "https://example.com/app.apk", apkName = "app.apk",
            apkSize = 1, sha256 = null, checksumUrl = null, releaseUrl = "https://example.com"
        )
        assertTrue(UpdateManager.isNewer(update, "1.0.0", 9))
        assertFalse(UpdateManager.isNewer(update, "1.0.0", 10))
        assertFalse(UpdateManager.isNewer(update.copy(versionCode = null), "1.0.0", 9))
    }
}
