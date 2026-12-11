package com.testarossa.overnight

import java.math.BigInteger
import java.security.MessageDigest

/** Base58 (Bitcoin alphabet), strict. A Solana mint is base58 AND 32 bytes. */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    fun decode(text: String): ByteArray? {
        if (text.isEmpty()) return null
        var n = BigInteger.ZERO
        for (c in text) {
            val i = ALPHABET.indexOf(c)
            if (i < 0) return null
            n = n.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(i.toLong()))
        }
        val zeros = text.takeWhile { it == '1' }.length
        val body = if (n == BigInteger.ZERO) ByteArray(0)
            else n.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        return ByteArray(zeros) + body
    }

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        var n = BigInteger(1, bytes)
        val sb = StringBuilder()
        val fiftyEight = BigInteger.valueOf(58)
        while (n > BigInteger.ZERO) {
            val (q, r) = n.divideAndRemainder(fiftyEight)
            sb.append(ALPHABET[r.toInt()]); n = q
        }
        bytes.takeWhile { it == 0.toByte() }.forEach { _ -> sb.append('1') }
        return sb.reverse().toString()
    }

    fun isMint(text: String): Boolean = decode(text.trim())?.size == 32

    /** First real mint inside shared text (Telegram/X paste), or null. */
    fun extractMint(text: String): String? =
        Regex("[1-9A-HJ-NP-Za-km-z]{32,44}").findAll(text)
            .map { it.value }.firstOrNull { isMint(it) }
}

/**
 * Ed25519 verification, RFC 8032, pure Kotlin over BigInteger.
 *
 * Why hand-rolled: java.security Ed25519 only exists from API 33 and this app
 * supports API 26; pulling a crypto library to verify one signature a night
 * is more risk than 60 lines of reference mathematics with a test vector.
 * Verification only — nothing here can sign, and no key ever exists on the
 * phone. It is slow by crypto standards (tens of milliseconds) and runs once,
 * when a night pact comes back from the wallet.
 */
object Ed25519 {
    private val q = BigInteger.TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val l = BigInteger.TWO.pow(252).add(BigInteger("27742317777372353535851937790883648493"))
    private val d = BigInteger.valueOf(-121665).mod(q)
        .multiply(BigInteger.valueOf(121666).modInverse(q)).mod(q)
    private val i = BigInteger.TWO.modPow(q.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), q)
    private val by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(q)).mod(q)
    private val b: Pair<BigInteger, BigInteger> = xRecover(by) to by

    private fun xRecover(y: BigInteger): BigInteger {
        val xx = y.multiply(y).subtract(BigInteger.ONE)
            .multiply(d.multiply(y).multiply(y).add(BigInteger.ONE).modInverse(q)).mod(q)
        var x = xx.modPow(q.add(BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), q)
        if (x.multiply(x).subtract(xx).mod(q) != BigInteger.ZERO) x = x.multiply(i).mod(q)
        if (x.testBit(0)) x = q.subtract(x)
        return x
    }

    private fun add(p: Pair<BigInteger, BigInteger>, r: Pair<BigInteger, BigInteger>): Pair<BigInteger, BigInteger> {
        val t = d.multiply(p.first).multiply(r.first).multiply(p.second).multiply(r.second).mod(q)
        val x = p.first.multiply(r.second).add(r.first.multiply(p.second))
            .multiply(BigInteger.ONE.add(t).modInverse(q)).mod(q)
        val y = p.second.multiply(r.second).add(p.first.multiply(r.first))
            .multiply(BigInteger.ONE.subtract(t).modInverse(q)).mod(q)
        return x to y
    }

    private fun scalarmult(p: Pair<BigInteger, BigInteger>, e0: BigInteger): Pair<BigInteger, BigInteger> {
        var e = e0
        var r = BigInteger.ZERO to BigInteger.ONE
        var cur = p
        while (e > BigInteger.ZERO) {
            if (e.testBit(0)) r = add(r, cur)
            cur = add(cur, cur)
            e = e.shiftRight(1)
        }
        return r
    }

    private fun decodeInt(bytes: ByteArray): BigInteger =
        BigInteger(1, bytes.reversedArray())

    private fun decodePoint(bytes: ByteArray): Pair<BigInteger, BigInteger>? {
        if (bytes.size != 32) return null
        val bits = decodeInt(bytes)
        val y = bits.and(BigInteger.TWO.pow(255).subtract(BigInteger.ONE))
        if (y >= q) return null
        var x = xRecover(y)
        if (x.testBit(0) != bits.testBit(255)) x = q.subtract(x)
        // On the curve? -x^2 + y^2 = 1 + d x^2 y^2  (mod q)
        val lhs = y.multiply(y).subtract(x.multiply(x)).mod(q)
        val rhs = BigInteger.ONE.add(d.multiply(x).multiply(x).multiply(y).multiply(y)).mod(q)
        return if (lhs == rhs) x to y else null
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        val a = decodePoint(publicKey) ?: return false
        val rBytes = signature.copyOfRange(0, 32)
        val r = decodePoint(rBytes) ?: return false
        val s = decodeInt(signature.copyOfRange(32, 64))
        if (s >= l) return false
        val h = decodeInt(
            MessageDigest.getInstance("SHA-512").digest(rBytes + publicKey + message)
        )
        val left = scalarmult(b, s)
        val right = add(r, scalarmult(a, h))
        return left == right
    }
}
