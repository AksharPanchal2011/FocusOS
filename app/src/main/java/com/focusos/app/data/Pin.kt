package com.focusos.app.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object Pin {
    private fun hash(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 20000, 256)
        val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(k)
    }

    fun set(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val rec = (1..3).joinToString("-") { (1000..9999).random(SecureRandom().asKotlinRandom()).toString() }
        Store.updateSettings { it.copy(pinSalt = Base64.getEncoder().encodeToString(salt), pinHash = hash(pin, salt), recoveryHash = hash(rec, salt)) }
        return rec
    }

    fun isSet() = Store.data.settings.pinHash.isNotEmpty()

    sealed class Result { object Ok : Result(); data class Wrong(val left: Int) : Result(); data class Locked(val until: Long) : Result() }

    fun check(pin: String): Result {
        val d = Store.data
        val now = System.currentTimeMillis()
        if (d.pinLockedUntil > now) return Result.Locked(d.pinLockedUntil)
        val salt = Base64.getDecoder().decode(d.settings.pinSalt)
        val h = hash(pin, salt)
        if (h == d.settings.pinHash || (pin.length > 8 && h == d.settings.recoveryHash)) {
            Store.update { it.copy(pinFails = 0, pinLockedUntil = 0) }
            return Result.Ok
        }
        val fails = d.pinFails + 1
        return if (fails >= 3) {
            val until = now + 10 * 60_000
            Store.update { it.copy(pinFails = 0, pinLockedUntil = until, tamper = it.tamper + TamperLog(now, "3 wrong parent PIN tries")) }
            Result.Locked(until)
        } else {
            Store.update { it.copy(pinFails = fails) }
            Result.Wrong(3 - fails)
        }
    }
}

private fun SecureRandom.asKotlinRandom() = object : kotlin.random.Random() {
    override fun nextBits(bitCount: Int) = this@asKotlinRandom.nextInt() ushr (32 - bitCount)
}
