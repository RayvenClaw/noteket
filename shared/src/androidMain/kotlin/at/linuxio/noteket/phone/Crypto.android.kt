package at.linuxio.noteket.phone

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

actual class Digest {
    private val digest = MessageDigest.getInstance("SHA-256")
    actual fun update(bytes: ByteArray, off: Int, len: Int) = digest.update(bytes, off, len)
    actual fun done(): ByteArray = digest.digest()
}

private val random = SecureRandom()
actual fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

actual fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

actual fun stretch(passphrase: String, salt: ByteArray, rounds: Int, size: Int): ByteArray {
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, rounds, size * 8)
    try {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray) =
    Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }

actual fun seal(key: ByteArray, nonce: ByteArray, plain: ByteArray): ByteArray = cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(plain)
actual fun unseal(key: ByteArray, nonce: ByteArray, sealed: ByteArray): ByteArray? = try {
    cipher(Cipher.DECRYPT_MODE, key, nonce).doFinal(sealed)
} catch (_: GeneralSecurityException) {
    null
}
