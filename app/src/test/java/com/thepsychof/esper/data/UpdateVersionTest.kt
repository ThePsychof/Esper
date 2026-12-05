package com.thepsychof.esper.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test
    fun releaseDetectionSelectsOnlyNewerReleaseWithExpectedApkAndDigest() {
        val release = parseLatestRelease(latestRelease("v0.8.1"), UpdateVersion(0, 8, 0))

        assertEquals(UpdateVersion(0, 8, 1), release?.version)
        assertEquals("a".repeat(64), release?.sha256)
        assertEquals(1024L, release?.sizeBytes)
        assertEquals("https://github.com/ThePsychof/Esper/releases/download/v0.8.1/Esper-v0.8.1.apk", release?.downloadUrl)
    }

    @Test
    fun currentOlderAndInvalidReleaseVersionsAreNotOffered() {
        assertNull(parseLatestRelease(latestRelease("v0.8.0"), UpdateVersion(0, 8, 0)))
        assertNull(parseLatestRelease(latestRelease("v0.7.9"), UpdateVersion(0, 8, 0)))
        assertNull(parseLatestRelease(latestRelease("v0.8.1"), UpdateVersion(0, 8, 0), 16_002))
        assertEquals(UpdateVersion(0, 8, 1, "beta.1"), UpdateVersion.fromTag("v0.8.1-beta.1"))
        assertNull(UpdateVersion.parse("0.08.1"))
    }

    @Test
    fun legacyPublishedBuildMapsToItsReleaseTag() {
        assertEquals(UpdateVersion(0, 8, 0), UpdateVersion.installed("0.1.0", 1))
        assertEquals(UpdateVersion(0, 1, 0), UpdateVersion.installed("0.1.0", 2))
        assertTrue(UpdateVersion(1, 0, 0) > UpdateVersion(0, 999, 999))
        assertFalse(UpdateVersion(0, 8, 0) > UpdateVersion(0, 8, 0))
    }

    @Test
    fun stableReleaseIsNewerThanItsPrereleaseAndHasHigherAndroidVersionCode() {
        val prerelease = UpdateVersion.fromTag("v0.8.1-beta.2")!!
        val stable = UpdateVersion.fromTag("v0.8.1")!!

        assertTrue(stable > prerelease)
        assertEquals(16_001, prerelease.versionCode())
        assertEquals(16_002, stable.versionCode())
    }

    private fun latestRelease(tag: String): String {
        return JSONObject()
            .put("tag_name", tag)
            .put("draft", false)
            .put("prerelease", false)
            .put(
                "assets",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("name", "Esper-$tag.apk")
                        .put("browser_download_url", "https://github.com/ThePsychof/Esper/releases/download/$tag/Esper-$tag.apk")
                        .put("digest", "sha256:${"a".repeat(64)}")
                        .put("size", 1024),
                ),
            )
            .toString()
    }
}
