package com.ab0x.bearing.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The ten-character code two people share once. Everything they send each other is locked with keys grown from it. */
object Code {
    private const val ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    fun make(): String { val r = SecureRandom(); return (1..10).map { ABC[r.nextInt(32)] }.joinToString("") }
    /** Accepts lower case, spaces, dashes and look-alike letters. Null if it cannot be a code. */
    fun clean(s: String): String? { val t = s.uppercase().replace('O', '0').replace('I', '1').replace('L', '1').filter { it.isLetterOrDigit() }; return t.takeIf { it.length == 10 && it.all { c -> c in ABC } } }
    fun show(c: String) = c.take(5) + " " + c.drop(5)
    /** Finds a code inside a shared message or a scanned square. */
    fun find(s: String): String? = Regex("[0-9A-Za-z]{5}[ -]?[0-9A-Za-z]{5}").findAll(s.substringAfter("bearing:", s)).firstNotNullOfOrNull { clean(it.value) }
}

/**
 * Locks and opens messages between one pair. The person who made the code is the host and the other is the guest, and each direction has its own keys.
 * The lock value is worked out from the message itself, so a repeated random number cannot expose anything.
 */
class Vault private constructor(private val master: ByteArray, val host: Boolean) {
    private fun grow(label: String) = mac(master).doFinal(label.toByteArray())
    private fun mac(k: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, "HmacSHA256")) }
    private val me = if (host) "host" else "guest"; private val them = if (host) "guest" else "host"
    private val outKey = grow("$me-key").copyOf(16); private val outMac = mac(grow("$me-mac")); private val inKey = grow("$them-key").copyOf(16); private val inMac = mac(grow("$them-mac"))
    private val rnd = SecureRandom()
    val topic = grow("topic").copyOf(16).joinToString("") { "%02x".format(it) }
    val radioId = grow("uwb-id").let { ((it[0].toInt() and 0x7F) shl 24) or ((it[1].toInt() and 255) shl 16) or ((it[2].toInt() and 255) shl 8) or (it[3].toInt() and 255) }
    val radioKey = grow("uwb-key").copyOf(8)

    private fun run(key: ByteArray, iv: ByteArray, x: ByteArray): ByteArray = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv.copyOf(16))) }.doFinal(x)
    private fun tag(m: Mac, nonce: ByteArray, x: ByteArray, n: Int) = synchronized(m) { m.update(nonce); m.doFinal(x).copyOf(n) }

    fun seal(x: ByteArray, small: Boolean): ByteArray { val n = if (small) 3 else 8; val t = if (small) 4 else 8; val nonce = ByteArray(n).also(rnd::nextBytes); val g = tag(outMac, nonce, x, t); return nonce + g + run(outKey, nonce + g, x) }
    fun open(b: ByteArray, small: Boolean): ByteArray? { val n = if (small) 3 else 8; val t = if (small) 4 else 8; if (b.size <= n + t) return null
        val nonce = b.copyOfRange(0, n); val g = b.copyOfRange(n, n + t); val x = run(inKey, nonce + g, b.copyOfRange(n + t, b.size)); return x.takeIf { tag(inMac, nonce, x, t).contentEquals(g) } }

    companion object {
        fun master(code: String): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(code.toCharArray(), "bearing one".toByteArray(), 120_000, 256)).encoded
        fun of(master: ByteArray, host: Boolean) = Vault(master, host)
    }
}
