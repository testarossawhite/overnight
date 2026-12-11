package com.testarossa.overnight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OvernightUnitTest {

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun aMintIsBase58And32Bytes() {
        assertTrue(Base58.isMint("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL")) // QEPE, 2026-12-11
        assertTrue(Base58.isMint("So11111111111111111111111111111111111111112"))
        assertFalse(Base58.isMint("QEPE"))                       // a ticker
        assertFalse(Base58.isMint("z".repeat(44)))               // base58, wrong length
        assertFalse(Base58.isMint("0x6a32186ba32cdF31b2C704F5FcF9EdD566f22911")) // EVM
        assertFalse(Base58.isMint(""))
    }

    @Test fun base58RoundTrips() {
        val bytes = Base58.decode("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL")!!
        assertEquals(32, bytes.size)
        assertEquals("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL", Base58.encode(bytes))
        assertEquals("11111111111111111111111111111111", Base58.encode(ByteArray(32)))
    }

    @Test fun aMintIsPulledOutOfASharedPost() {
        val post = "QEPE is going parabolic 🚀 CA: A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL " +
            "dont miss it https://example.invalid/x"
        assertEquals("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL", Base58.extractMint(post))
        assertNull(Base58.extractMint("buy QEPE now, trust me"))
    }

    /**
     * Vector generated with Node's crypto (OpenSSL ed25519) on 2026-12-11, so
     * the hand-rolled RFC 8032 verification is checked against an independent
     * implementation, not against itself.
     */
    @Test fun ed25519SealVerifiesAndTamperingDoesNot() {
        val pub = hex("3a3853da324f055cb06e4c9fb6205e05802840a11981727a4ae23cea5e8be613")
        val sig = hex(
            "86b91c4fc71322fd35c05d2a66a42aa92097fb01300028764dc1af250ff58e1a" +
            "adadcec220306796ef8bf79d76f758f6043e7020fb678971f77a4c7f6c62aa0a")
        val msg = "Overnight night pact test vector. No funds move.".encodeToByteArray()
        assertTrue(Ed25519.verify(pub, msg, sig))
        assertFalse(Ed25519.verify(pub, "Overnight night pact test vector. Funds move.".encodeToByteArray(), sig))
        val flipped = sig.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() }
        assertFalse(Ed25519.verify(pub, msg, flipped))
        assertFalse(Ed25519.verify(pub, msg, sig.copyOf(63)))
    }

    @Test fun numbersReadLikeAPerson() {
        assertEquals("−38%", Fmt.pctBig(-37.8))
        assertEquals("−1.6%", Fmt.pctBig(-1.62))
        assertEquals("−54%", Fmt.threshold(-54))
        assertEquals("+6.6%", Fmt.pct(6.63))
        assertEquals("—", Fmt.pct(null))
        assertEquals("A5uL…5AaL", Fmt.shortAddress("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL"))
    }
}
