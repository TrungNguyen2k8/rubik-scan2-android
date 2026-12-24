package com.rubikscan2.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdaterTest {
    @Test
    fun semVerOrderingAndParsing() {
        val v100 = SemVer.parse("v1.0.0")!!
        val v101 = SemVer.parse("1.0.1")!!
        val v110 = SemVer.parse("v1.1.0")!!
        val v200 = SemVer.parse("v2.0.0")!!
        assertTrue(v101.isNewerThan(v100))
        assertTrue(v110.isNewerThan(v101))
        assertTrue(v200.isNewerThan(v110))
        assertFalse(v100.isNewerThan(v100))
        assertNull(SemVer.parse("not-a-version"))
    }

    @Test
    fun parsesNewerGithubReleaseJsonWithApkAndSha256() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": "### Added\n- Voice guide",
              "html_url": "https://github.com/TrungNguyen2k8/rubik-scan2-android/releases/tag/v1.2.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "RubikScan2-v1.2.0.apk",
                  "size": 7123456,
                  "browser_download_url": "https://example.com/RubikScan2-v1.2.0.apk"
                },
                {
                  "name": "RubikScan2-v1.2.0.apk.sha256",
                  "size": 90,
                  "browser_download_url": "https://example.com/RubikScan2-v1.2.0.apk.sha256"
                }
              ]
            }
        """.trimIndent()

        val info = GithubUpdateChecker.parseLatestReleaseJson(json, "1.0.0")
        assertNotNull(info)
        assertEquals("v1.2.0", info!!.tagName)
        assertEquals(7123456L, info.apkSizeBytes)
        assertEquals("https://example.com/RubikScan2-v1.2.0.apk", info.apkUrl)
        assertEquals("https://example.com/RubikScan2-v1.2.0.apk.sha256", info.sha256Url)

        // Same version returns null
        assertNull(GithubUpdateChecker.parseLatestReleaseJson(json, "1.2.0"))
        // Higher current returns null
        assertNull(GithubUpdateChecker.parseLatestReleaseJson(json, "2.0.0"))
    }

    @Test
    fun verifiesSha256MatchAndRejectsMismatch() {
        val tmp = File.createTempFile("rubik-sha-test", ".bin")
        try {
            tmp.writeText("rubikscan2-test-payload")
            val hex = Sha256Verifier.computeSha256Hex(tmp)
            assertEquals(64, hex.length)
            assertTrue(Sha256Verifier.verify(tmp, "$hex"))
            val parsed = Sha256Verifier.parseSha256File("$hex  RubikScan2-v1.0.0.apk\n")
            assertEquals(hex, parsed)
            assertFalse(Sha256Verifier.verify(tmp, "0".repeat(64)))
        } finally {
            tmp.delete()
        }
    }
}
