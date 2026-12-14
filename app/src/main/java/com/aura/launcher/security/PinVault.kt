package com.aura.launcher.security

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Stores the Owner PIN as a salted SHA-256 hash ("h1:<salt>:<hash>") instead of plain text.
 * Old plain-text PINs keep working (legacy) until the owner sets a new one.
 */
object PinVault {
    const val DEFAULT_PIN = "24680"
    const val MIN_LENGTH = 6
    private const val PREFIX = "h1:"

    fun isHashed(stored: String) = stored.startsWith(PREFIX)

    /** True while the well-known factory PIN is still in use. */
    fun isDefault(stored: String) = !isHashed(stored) && stored.trim() == DEFAULT_PIN

    fun isAcceptableNewPin(pin: String): Boolean {
        val p = pin.trim()
        return p.length >= MIN_LENGTH && p != DEFAULT_PIN
    }

    fun hash(pin: String): String {
        val salt = ByteArray(8).also { SecureRandom().nextBytes(it) }
        return PREFIX + toHex(salt) + ":" + toHex(digest(salt, pin.trim()))
    }

    fun verify(input: String, stored: String): Boolean {
        val pin = input.trim()
        if (!isHashed(stored)) return pin == stored.trim()
        val parts = stored.removePrefix(PREFIX).split(":")
        if (parts.size != 2) return false
        val salt = fromHex(parts[0]) ?: return false
        val expected = parts[1].toByteArray()
        val actual = toHex(digest(salt, pin)).toByteArray()
        return MessageDigest.isEqual(expected, actual)
    }

    private fun digest(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray(Charsets.UTF_8))
        return md.digest()
    }

    private fun toHex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun fromHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }
}
