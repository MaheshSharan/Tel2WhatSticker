package com.maheshsharan.tel2what.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReleaseParserTest {

    @Test
    fun `isNewerVersion compares semantic versions accurately`() {
        assertTrue(ReleaseParser.isNewerVersion("v1.2.1", "1.2.0"))
        assertTrue(ReleaseParser.isNewerVersion("1.3.0", "1.2.9"))
        assertTrue(ReleaseParser.isNewerVersion("2.0", "1.9.9"))
        assertFalse(ReleaseParser.isNewerVersion("v1.2.0", "1.2.0"))
        assertFalse(ReleaseParser.isNewerVersion("1.1.9", "1.2.0"))
        assertFalse(ReleaseParser.isNewerVersion("invalid", "1.2.0"))
    }

    @Test
    fun `isAllowedUrl accepts only HTTPS GitHub release hosts`() {
        assertTrue(ReleaseParser.isAllowedUrl("https://api.github.com/repos/MaheshSharan/Tel2WhatSticker/releases/latest"))
        assertTrue(ReleaseParser.isAllowedUrl("https://github.com/MaheshSharan/Tel2WhatSticker/releases/download/v1.2.1/Tel2What.apk"))
        assertTrue(ReleaseParser.isAllowedUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))

        assertFalse(ReleaseParser.isAllowedUrl("http://github.com/MaheshSharan/Tel2WhatSticker/releases"))
        assertFalse(ReleaseParser.isAllowedUrl("https://github.com.evil.com/Tel2What.apk"))
        assertFalse(ReleaseParser.isAllowedUrl("https://192.168.1.1/Tel2What.apk"))
        assertFalse(ReleaseParser.isAllowedUrl("https://attacker.example/Tel2What.apk"))
    }

    @Test
    fun `parseLatestRelease extracts valid release, digest, and cleans notes`() {
        val digestHex = "a".repeat(64)
        val json = """
            {
              "tag_name": "v1.2.1",
              "draft": false,
              "prerelease": false,
              "body": "### What's New\r\n- Added **in-app** updater\r\n* Fixed `bug` [link](https://example.com)",
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 120,
                  "browser_download_url": "https://github.com/MaheshSharan/Tel2WhatSticker/releases/download/v1.2.1/notes.txt"
                },
                {
                  "name": "Tel2What-v1.2.1.apk",
                  "size": 6700000,
                  "digest": "sha256:$digestHex",
                  "browser_download_url": "https://github.com/MaheshSharan/Tel2WhatSticker/releases/download/v1.2.1/Tel2What-v1.2.1.apk"
                }
              ]
            }
        """.trimIndent()

        val release = ReleaseParser.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("1.2.1", release!!.versionName)
        assertEquals(6700000L, release.sizeBytes)
        assertEquals(digestHex, release.expectedSha256)
        assertTrue(release.notes.contains("• Added in-app updater"))
        assertTrue(release.notes.contains("• Fixed bug link"))
    }

    @Test
    fun `parseLatestRelease ignores prereleases and untrusted asset hosts`() {
        val pre = """{"tag_name": "v1.3.0-rc1", "prerelease": true, "assets": [{"name": "Tel2What.apk", "size": 1000, "browser_download_url": "https://github.com/a/b.apk"}]}"""
        assertNull(ReleaseParser.parseLatestRelease(pre))

        val untrusted = """{"tag_name": "v1.3.0", "prerelease": false, "assets": [{"name": "Tel2What.apk", "size": 1000, "browser_download_url": "https://evil.com/b.apk"}]}"""
        assertNull(ReleaseParser.parseLatestRelease(untrusted))
    }
}
