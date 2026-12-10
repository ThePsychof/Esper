package com.thepsychof.esper.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
    fun architectureApkSelectionFollowsSupportedAbiPreferenceOrder() {
        val json = latestRelease(
            "v0.8.1",
            listOf(
                "Esper-v0.8.1-x86.apk",
                "Esper-v0.8.1-x86_64.apk",
                "Esper-v0.8.1-armeabi-v7a.apk",
                "Esper-v0.8.1-arm64-v8a.apk",
            ),
        )

        assertSelectedAbi(json, listOf("arm64-v8a", "armeabi-v7a"), "arm64-v8a")
        assertSelectedAbi(json, listOf("armeabi-v7a", "arm64-v8a"), "armeabi-v7a")
        assertSelectedAbi(json, listOf("x86", "x86_64"), "x86")
        assertSelectedAbi(json, listOf("x86_64", "x86"), "x86_64")
    }

    @Test
    fun universalApkIsUsedWhenNoSupportedArchitectureAssetExists() {
        val json = latestRelease(
            "v0.8.1",
            listOf("Esper-v0.8.1-x86.apk", "Esper-v0.8.1.apk"),
        )

        val release = parseLatestRelease(json, UpdateVersion(0, 8, 0), supportedAbis = listOf("arm64-v8a"))

        assertTrue(release?.downloadUrl?.endsWith("/Esper-v0.8.1.apk") == true)
    }

    @Test
    fun cachedArchitectureApkMustMatchDeviceWhileUniversalRemainsCompatible() {
        val architectureRelease = parseLatestRelease(
            latestRelease("v0.8.1", listOf("Esper-v0.8.1-arm64-v8a.apk")),
            UpdateVersion(0, 8, 0),
            supportedAbis = listOf("arm64-v8a"),
        )!!
        val universalRelease = parseLatestRelease(
            latestRelease("v0.8.1"),
            UpdateVersion(0, 8, 0),
            supportedAbis = listOf("arm64-v8a"),
        )!!

        assertFalse(isReleaseCompatibleWithAbis(architectureRelease, listOf("armeabi-v7a")))
        assertTrue(isReleaseCompatibleWithAbis(universalRelease, listOf("riscv64")))
    }

    @Test
    fun releaseWithoutCompatibleArchitectureOrUniversalApkFailsClearly() {
        val json = latestRelease("v0.8.1", listOf("Esper-v0.8.1-x86.apk"))

        val error = assertThrows(NoCompatibleUpdateApkException::class.java) {
            parseLatestRelease(json, UpdateVersion(0, 8, 0), supportedAbis = listOf("arm64-v8a"))
        }

        assertTrue(error.message.orEmpty().contains("compatible with this device"))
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

    private fun assertSelectedAbi(json: String, supportedAbis: List<String>, abi: String) {
        val release = parseLatestRelease(
            json,
            UpdateVersion(0, 8, 0),
            supportedAbis = supportedAbis,
        )

        assertTrue(release?.downloadUrl?.endsWith("/Esper-v0.8.1-$abi.apk") == true)
    }

    private fun latestRelease(
        tag: String,
        assetNames: List<String> = listOf("Esper-$tag.apk"),
    ): String {
        return JSONObject()
            .put("tag_name", tag)
            .put("draft", false)
            .put("prerelease", false)
            .put(
                "assets",
                org.json.JSONArray().apply {
                    assetNames.forEach { assetName ->
                        put(
                            JSONObject()
                                .put("name", assetName)
                                .put("browser_download_url", "https://github.com/ThePsychof/Esper/releases/download/$tag/$assetName")
                                .put("digest", "sha256:${"a".repeat(64)}")
                                .put("size", 1024),
                        )
                    }
                },
            )
            .toString()
    }
}
