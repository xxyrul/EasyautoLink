package dev.caraalink.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVerifierTest {

    @Test
    fun semverAndDottedVersionsCompareProperly() {
        assertTrue(UpdateVerifier.isNewer("2.1.0", "2.0.0"))
        assertTrue(UpdateVerifier.isNewer("1.10.0", "1.9.9"))
        assertTrue(UpdateVerifier.isNewer("2.0.0", "2.0.0-beta.1"))
        assertTrue(UpdateVerifier.isNewer("2.0.0-beta.2", "2.0.0-beta.1"))
        assertTrue(UpdateVerifier.isNewer("2.0.1-beta.1", "2.0.0"))
        assertFalse(UpdateVerifier.isNewer("2.0.0-beta.1", "2.0.0"))
        assertFalse(UpdateVerifier.isNewer("2.0.0", "2.0.0"))
    }

    @Test
    fun selectsReleaseHonoringPrereleaseAndDraftFlags() {
        val sampleDigest = "a".repeat(64)
        val json = """
            [
              {"tag_name":"v2.2.0-draft","draft":true,"prerelease":false,"body":"Draft","assets":[]},
              {"tag_name":"v2.1.0-beta.1","draft":false,"prerelease":true,"body":"Beta notes","assets":[
                {"name":"EasyautoLink.apk","size":1024,"browser_download_url":"https://example.com/beta.apk","digest":"sha256:$sampleDigest"}
              ]},
              {"tag_name":"v2.0.1","draft":false,"prerelease":false,"body":"Stable notes","assets":[
                {"name":"EasyautoLink.apk","size":2048,"browser_download_url":"https://example.com/stable.apk"},
                {"name":"EasyautoLink.apk.sha256","size":80,"browser_download_url":"https://example.com/stable.sha256"}
              ]}
            ]
        """.trimIndent()

        val stable = UpdateVerifier.selectLatestRelease(json, includePrereleases = false)
        assertNotNull(stable)
        assertEquals("2.0.1", stable!!.version)
        assertEquals("https://example.com/stable.sha256", stable.sha256AssetUrl)

        val beta = UpdateVerifier.selectLatestRelease(json, includePrereleases = true)
        assertNotNull(beta)
        assertEquals("2.1.0-beta.1", beta!!.version)
        assertEquals(sampleDigest, beta.expectedSha256)
    }

    @Test
    fun checksumParsingAndVerificationRejectsMissingOrMismatch() {
        val valid = "0123456789abcdef".repeat(4)
        val other = "fedcba9876543210".repeat(4)

        assertEquals(valid, UpdateVerifier.parseSha256Text("$valid  EasyautoLink.apk\n", "EasyautoLink.apk"))
        assertEquals(valid, UpdateVerifier.parseSha256Text(valid.uppercase()))
        assertNull(UpdateVerifier.parseSha256Text("not a checksum"))

        assertEquals(ChecksumStatus.MATCHED, UpdateVerifier.verifyChecksum(valid, valid.uppercase()))
        assertEquals(ChecksumStatus.MISMATCH, UpdateVerifier.verifyChecksum(valid, other))
        assertEquals(ChecksumStatus.MISSING, UpdateVerifier.verifyChecksum(valid, null))
        assertEquals(ChecksumStatus.MISSING, UpdateVerifier.verifyChecksum(valid, "short"))

        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            UpdateVerifier.sha256Hex("hello".toByteArray()),
        )
    }
}
