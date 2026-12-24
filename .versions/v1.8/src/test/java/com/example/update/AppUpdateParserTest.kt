package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateParserTest {

    @Test
    fun normalizeFeedUrl_supportsGitHubShorthandAndRepoUrl() {
        assertEquals(
            "https://api.github.com/repos/nacho/oidobt/releases/latest",
            AppUpdateParser.normalizeFeedUrl("nacho/oidobt"),
        )
        assertEquals(
            "https://api.github.com/repos/nacho/oidobt/releases/latest",
            AppUpdateParser.normalizeFeedUrl("https://github.com/nacho/oidobt"),
        )
        assertEquals(
            "https://github.com/nacho/oidobt/raw/main/version.json",
            AppUpdateParser.normalizeFeedUrl("https://github.com/nacho/oidobt/raw/main/version.json"),
        )
    }

    @Test
    fun normalizeFeedUrl_rejectsInsecureHttpAndInvalidInputs() {
        assertNull(AppUpdateParser.normalizeFeedUrl(""))
        assertNull(AppUpdateParser.normalizeFeedUrl("   "))
        assertNull(AppUpdateParser.normalizeFeedUrl("http://example.com/version.json"))
        assertNull(AppUpdateParser.normalizeFeedUrl("file:///sdcard/version.json"))
        assertNull(AppUpdateParser.normalizeFeedUrl("not a url"))
    }

    @Test
    fun parseReleaseJson_parsesCustomManifest() {
        val json = """
            {
              "versionCode": 5,
              "versionName": "v1.4",
              "apkUrl": "https://example.com/downloads/OidoBT-1.4.apk",
              "notes": "Mejora en actualizaciones"
            }
        """.trimIndent()
        val parsed = AppUpdateParser.parseReleaseJson(json)
        assertNotNull(parsed)
        assertEquals(5, parsed!!.versionCode)
        assertEquals("1.4", parsed.versionName)
        assertEquals("https://example.com/downloads/OidoBT-1.4.apk", parsed.apkUrl)
        assertEquals("Mejora en actualizaciones", parsed.releaseNotes)
    }

    @Test
    fun parseReleaseJson_parsesGitHubReleaseWithApkAsset() {
        val json = """
            {
              "tag_name": "v1.4",
              "body": "Notas del release",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/nacho/oidobt/releases/download/v1.4/checksums.txt"
                },
                {
                  "name": "OidoBT-v1.4.apk",
                  "browser_download_url": "https://github.com/nacho/oidobt/releases/download/v1.4/OidoBT-v1.4.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateParser.parseReleaseJson(json)
        assertNotNull(parsed)
        assertEquals(0, parsed!!.versionCode)
        assertEquals("1.4", parsed.versionName)
        assertEquals(
            "https://github.com/nacho/oidobt/releases/download/v1.4/OidoBT-v1.4.apk",
            parsed.apkUrl,
        )
        assertEquals("Notas del release", parsed.releaseNotes)
    }

    @Test
    fun parseReleaseJson_rejectsHttpApkUrl() {
        val json = """
            {
              "versionCode": 5,
              "versionName": "1.4",
              "apkUrl": "http://example.com/OidoBT-1.4.apk"
            }
        """.trimIndent()
        assertNull(AppUpdateParser.parseReleaseJson(json))
    }

    @Test
    fun isNewerVersion_comparesCodesAndSemanticNames() {
        val newerCode = RemoteAppUpdate(5, "1.4", "https://example.com/a.apk", "")
        assertTrue(AppUpdateParser.isNewerVersion(newerCode, currentVersionCode = 4, currentVersionName = "1.3"))

        val sameCode = RemoteAppUpdate(4, "1.3", "https://example.com/a.apk", "")
        assertFalse(AppUpdateParser.isNewerVersion(sameCode, currentVersionCode = 4, currentVersionName = "1.3"))

        val newerTagOnly = RemoteAppUpdate(0, "1.10", "https://example.com/a.apk", "")
        assertTrue(AppUpdateParser.isNewerVersion(newerTagOnly, currentVersionCode = 4, currentVersionName = "1.3"))

        val olderTagOnly = RemoteAppUpdate(0, "1.2", "https://example.com/a.apk", "")
        assertFalse(AppUpdateParser.isNewerVersion(olderTagOnly, currentVersionCode = 4, currentVersionName = "1.3"))
    }
}
