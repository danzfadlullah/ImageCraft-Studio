package com.example

import com.example.engine.update.AppUpdateChecker
import com.example.engine.update.compareVersions
import com.example.engine.update.isNewerVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AppUpdateVersionTest {

    @Test
    fun `compareVersions handles prefixes and missing parts`() {
        assertTrue(compareVersions("v1.0.4", "1.0.3") > 0)
        assertTrue(compareVersions("1.0.3", "v1.0.4") < 0)
        assertEquals(0, compareVersions("v1.2.0", "1.2"))
        assertEquals(0, compareVersions("2.0", "v2.0.0"))
        assertTrue(compareVersions("1.10.0", "1.9.9") > 0)
    }

    @Test
    fun `isNewerVersion only true for strictly newer versions`() {
        assertTrue(isNewerVersion("1.0.4", "1.0.3"))
        assertFalse(isNewerVersion("1.0.3", "1.0.3"))
        assertFalse(isNewerVersion("1.0.2", "1.0.3"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35]) // org.json is a stub outside Robolectric
class AppUpdateParserTest {

    @Test
    fun `parseLatestRelease picks the apk asset`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "name": "ImageCraft Studio v1.1.0",
              "body": "Signed APK.\n\n## Changelog\n\n- New thing\n- Fix thing",
              "assets": [
                {"name": "ImageCraft-Studio-v1.1.0.aab", "size": 1000,
                 "browser_download_url": "https://example.invalid/app.aab"},
                {"name": "ImageCraft-Studio-v1.1.0.apk", "size": 149000000,
                 "browser_download_url": "https://example.invalid/app.apk"}
              ]
            }
        """.trimIndent()

        val update = AppUpdateChecker.parseLatestRelease(json)

        assertNotNull(update)
        assertEquals("1.1.0", update!!.versionName)
        assertEquals("v1.1.0", update.tagName)
        assertEquals("https://example.invalid/app.apk", update.apkUrl)
        assertEquals(149000000L, update.apkSizeBytes)
        assertTrue(update.releaseNotes.contains("## Changelog"))
        assertTrue(update.releaseNotes.contains("- New thing"))
    }

    @Test
    fun `parseLatestRelease returns null without an apk asset`() {
        val json = """{"tag_name":"v1.1.0","name":"x","assets":[]}"""
        assertNull(AppUpdateChecker.parseLatestRelease(json))
    }

    @Test
    fun `parseLatestRelease prefers the device abi asset`() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "name": "r",
              "body": "",
              "assets": [
                {"name": "app-arm64-v8a.apk", "size": 10,
                 "browser_download_url": "https://example.invalid/arm64.apk"},
                {"name": "app-armeabi-v7a.apk", "size": 9,
                 "browser_download_url": "https://example.invalid/arm.apk"}
              ]
            }
        """.trimIndent()

        val update = AppUpdateChecker.parseLatestRelease(json, preferredAbi = "armeabi-v7a")

        assertNotNull(update)
        assertEquals("https://example.invalid/arm.apk", update!!.apkUrl)
    }
}
