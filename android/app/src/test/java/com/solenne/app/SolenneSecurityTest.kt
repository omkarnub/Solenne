package com.solenne.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SolenneSecurityTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun parsePairingUri_validUri() {
        val fp = "a".repeat(64)
        val secret = "0123456789abcdef".repeat(2)
        val raw = "solenne://pair?v=2&host=192.168.1.42&port=9443&fp=$fp&secret=$secret"
        val parsed = parsePairingUri(raw)
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed?.host)
        assertEquals(9443, parsed?.port)
        assertEquals(fp, parsed?.fp)
        assertEquals(secret, parsed?.secret)
    }

    @Test
    fun parsePairingUri_rejectsMalformedOrDowngraded() {
        val fp = "b".repeat(64)
        val secret = "c".repeat(32)
        assertNull(parsePairingUri("solenne://pair?v=1&host=192.168.1.10&port=9443&fp=$fp&secret=$secret"))
        assertNull(parsePairingUri("http://pair?v=2&host=192.168.1.10&port=9443&fp=$fp&secret=$secret"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=evil.com@192.168.1.10&port=9443&fp=$fp&secret=$secret"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=192.168.1.10&port=9443&fp=${"b".repeat(63)}&secret=$secret"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=192.168.1.10&port=9443&fp=$fp&secret=short"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=192.168.1.10&port=9443&fp=$fp&secret=$secret&fp=$fp"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=192.168.1.10&port=70000&fp=$fp&secret=$secret"))
        assertNull(parsePairingUri("solenne://pair?v=2&host=192.168.1.10&port=9443&fp=$fp&secret=$secret#frag"))
    }

    @Test
    fun computePairingSas_matchesContractFormatAndVector() {
        val certFp = "0123456789ABCDEF".repeat(4)
        val serverNonce = "A1B2C3D4E5F60718".repeat(2)
        val clientNonce = "9988776655443322".repeat(2)
        val sas1 = computePairingSas(certFp, serverNonce, clientNonce, "123456")
        val sas2 = computePairingSas(certFp.lowercase(), serverNonce.lowercase(), clientNonce.lowercase(), "123456")
        assertEquals(sas1, sas2)
        assertTrue(Regex("^[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$").matches(sas1))

        val expectedPrefix = SolenneSecurityUtils.sha256Hex(
            "solenne-sas-v1\u0000${certFp.lowercase()}|${serverNonce.lowercase()}|${clientNonce.lowercase()}|123456"
        ).take(16).uppercase()
        val expected = "${expectedPrefix.substring(0, 4)}-${expectedPrefix.substring(4, 8)}-${expectedPrefix.substring(8, 12)}-${expectedPrefix.substring(12, 16)}"
        assertEquals(expected, sas1)
    }

    @Test
    fun hostValidation_acceptsIpv4AndRfc1123Only() {
        assertTrue(SolenneSecurityUtils.isValidSolenneHost("192.168.1.25"))
        assertTrue(SolenneSecurityUtils.isValidSolenneHost("127.0.0.1"))
        assertTrue(SolenneSecurityUtils.isValidSolenneHost("desktop-home.local"))
        assertTrue(SolenneSecurityUtils.isValidSolenneHost("my-pc"))

        assertFalse(SolenneSecurityUtils.isValidSolenneHost(""))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("192.168.1.25:9443"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("user@192.168.1.25"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("192.168.1.25/path"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("192.168.1.25?x=1"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("192.168.1.25#frag"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost(" 192.168.1.25"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("192.168.01.25"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("999.168.1.25"))
        assertFalse(SolenneSecurityUtils.isValidSolenneHost("-badhost"))
    }

    @Test
    fun assetHashAndDigestVerification_strictlyValidated() {
        val data = "solenne-asset-payload".toByteArray(Charsets.UTF_8)
        val fullHash = SolenneSecurityUtils.sha256Hex(data)
        val prefix32 = fullHash.take(32)
        assertTrue(verifyAssetDigestMatches(fullHash, data))
        assertTrue(verifyAssetDigestMatches(prefix32, data))
        assertFalse(verifyAssetDigestMatches(fullHash, "tampered".toByteArray(Charsets.UTF_8)))
        assertFalse(verifyAssetDigestMatches("../evil", data))
        assertFalse(verifyAssetDigestMatches(fullHash.uppercase(), data))
        assertFalse(verifyAssetDigestMatches("deadbeef", data))
    }

    @Test
    fun canonicalChildAndFontStem_blockTraversal() {
        val root = tempDir.newFolder("assets")
        assertNotNull(SolenneSecurityUtils.isCanonicalChildFile(root, "valid_hash.txt"))
        assertNull(SolenneSecurityUtils.isCanonicalChildFile(root, "../escape.txt"))
        assertNull(SolenneSecurityUtils.isCanonicalChildFile(root, ".hidden.ttf"))
        assertNull(SolenneSecurityUtils.isCanonicalChildFile(root, "sub/file.txt"))
        assertNull(SolenneSecurityUtils.isCanonicalChildFile(root, "a\\b.txt"))

        assertTrue(SolenneSecurityUtils.isSafeFontStem("MyFont_Bold"))
        assertFalse(SolenneSecurityUtils.isSafeFontStem(".secret"))
        assertFalse(SolenneSecurityUtils.isSafeFontStem("..bad"))
        assertFalse(SolenneSecurityUtils.isSafeFontStem("CON"))
        assertFalse(SolenneSecurityUtils.isSafeFontStem("aux"))
    }

    @Test
    fun videoIdAndHttpsChecks_rejectBadInputs() {
        assertTrue(SolenneSecurityUtils.isValidYouTubeVideoId("dQw4w9WgXcQ"))
        assertTrue(SolenneSecurityUtils.isValidYouTubeVideoId("aB3_xY9-012"))
        assertFalse(SolenneSecurityUtils.isValidYouTubeVideoId("short"))
        assertFalse(SolenneSecurityUtils.isValidYouTubeVideoId("dQw4w9WgXcQ&x=1"))
        assertFalse(SolenneSecurityUtils.isValidYouTubeVideoId("../abcdefgh"))

        val appleHosts = setOf("apple.com", "mzstatic.com")
        assertTrue(SolenneSecurityUtils.isSafeHttpsUrl("https://amp-api.music.apple.com/v1/catalog/us/search", appleHosts))
        assertTrue(SolenneSecurityUtils.isSafeHttpsUrl("https://is1-ssl.mzstatic.com/image/thumb/a.jpg", appleHosts))
        assertFalse(SolenneSecurityUtils.isSafeHttpsUrl("http://amp-api.music.apple.com/v1/catalog/us/search", appleHosts))
        assertFalse(SolenneSecurityUtils.isSafeHttpsUrl("https://evilapple.com/foo", appleHosts))
        assertFalse(SolenneSecurityUtils.isSafeHttpsUrl("https://user@music.apple.com/foo", appleHosts))
    }

    @Test
    fun artworkCacheKey_hashedAndSafe() {
        val evilId = "../../etc/passwd"
        val hashed = SolenneSecurityUtils.sha256Hex(evilId)
        assertTrue(Regex("^[a-f0-9]{64}$").matches(hashed))
        val root = tempDir.newFolder("solenne_artwork")
        assertNotNull(SolenneSecurityUtils.isCanonicalChildFile(root, "v4_$hashed.jpg"))
        assertNull(SolenneSecurityUtils.isCanonicalChildFile(root, "v3_$evilId.jpg"))
    }

    @Test
    fun shouldAcceptPairOk_requiresExplicitSasTapForManualPairing() {
        assertTrue(shouldAcceptPairOk(isQrPinned = true, isManualCode = false, sasVerified = false))
        assertFalse(shouldAcceptPairOk(isQrPinned = false, isManualCode = true, sasVerified = false))
        assertTrue(shouldAcceptPairOk(isQrPinned = false, isManualCode = true, sasVerified = true))
        assertFalse(shouldAcceptPairOk(isQrPinned = false, isManualCode = false, sasVerified = false))
    }
}
