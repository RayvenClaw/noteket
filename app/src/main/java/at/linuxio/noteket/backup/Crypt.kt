package at.linuxio.noteket.backup

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * An encrypted backup is the ZIP file in pieces of 64 KiB, each with AES-256-GCM:
 *
 *   "NOTEKET1" | rounds: 4 bytes | salt: 16 | salt of this file: 32 | pieces
 *
 * PBKDF2-HMAC-SHA256 makes a key from the passphrase, the salt and the rounds. Each file has its own key, the HMAC-SHA256
 * of its header under that one; so a changed header is noticed, and no nonce is ever used twice. The nonce of a piece is
 * its number (11 bytes) and whether it is the last one (1 byte), so none can be left out, moved or cut off.
 */

class WrongPassphrase : IOException("The passphrase is not right, or the file is damaged.")

/** The key a passphrase gives, with what is needed to get it again from the passphrase. */
class Key(val salt: ByteArray, val rounds: Int, val bytes: ByteArray) {
    fun pack(): ByteArray = ByteBuffer.allocate(4 + salt.size + bytes.size).putInt(rounds).put(salt).put(bytes).array()

    companion object {
        const val ROUNDS = 600_000

        fun make(passphrase: String, salt: ByteArray = random(16), rounds: Int = ROUNDS): Key {
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, rounds, 256)
            try {
                return Key(salt, rounds, SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
            } finally {
                spec.clearPassword()
            }
        }

        fun unpack(packed: ByteArray): Key {
            val from = ByteBuffer.wrap(packed)
            return Key(rounds = from.getInt(), salt = ByteArray(16).also(from::get), bytes = ByteArray(32).also(from::get))
        }
    }
}

private val random = SecureRandom()
private fun random(size: Int) = ByteArray(size).also(random::nextBytes)

private val MAGIC = "NOTEKET1".toByteArray()
private const val PIECE = 64 * 1024
private const val TAG = 16

private fun fileKey(key: Key, header: ByteArray): SecretKey {
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.bytes, "HmacSHA256")) }
    return SecretKeySpec(mac.doFinal(header), "AES")
}

private fun cipher(mode: Int, key: SecretKey, number: Long, last: Boolean): Cipher {
    val nonce = ByteBuffer.allocate(12).put(ByteArray(3)).putLong(number).put(if (last) 1 else 0).array()
    return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG * 8, nonce)) }
}

/** Closing it writes the last piece; without that the file is not valid. */
class Encrypting(private val out: OutputStream, key: Key) : OutputStream() {
    private val fileKey: SecretKey
    private val piece = ByteArray(PIECE)
    private var filled = 0
    private var number = 0L
    private var closed = false

    init {
        val header = ByteBuffer.allocate(MAGIC.size + 4 + 16 + 32).put(MAGIC).putInt(key.rounds).put(key.salt).put(random(32)).array()
        fileKey = fileKey(key, header)
        out.write(header)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        var from = off
        var left = len
        while (left > 0) {
            // only when more follows is it sure that this piece is not the last one
            if (filled == PIECE) flushPiece(false)
            val n = minOf(left, PIECE - filled)
            b.copyInto(piece, filled, from, from + n)
            filled += n
            from += n
            left -= n
        }
    }

    private fun flushPiece(last: Boolean) {
        out.write(cipher(Cipher.ENCRYPT_MODE, fileKey, number++, last).doFinal(piece, 0, filled))
        filled = 0
    }

    override fun flush() = out.flush()

    override fun close() {
        if (closed) return
        closed = true
        out.use { flushPiece(true) }
    }
}

/** Reads what [Encrypting] has written; [key] is asked for the key that belongs to the salt and rounds of the file. */
class Decrypting(input: InputStream, key: (salt: ByteArray, rounds: Int) -> Key) : InputStream() {
    private val input = PushbackInputStream(input.buffered(PIECE + TAG), 1)
    private val fileKey: SecretKey
    private var piece = ByteArray(0)
    private var at = 0
    private var number = 0L
    private var ended = false

    init {
        val header = ByteArray(MAGIC.size + 4 + 16 + 32)
        DataInputStream(this.input).readFully(header)
        val from = ByteBuffer.wrap(header, MAGIC.size, header.size - MAGIC.size)
        val rounds = from.getInt()
        if (!header.copyOf(MAGIC.size).contentEquals(MAGIC) || rounds !in 1..10_000_000) throw WrongPassphrase()
        fileKey = fileKey(key(ByteArray(16).also(from::get), rounds), header)
    }

    private fun more(): Boolean {
        while (at == piece.size) {
            if (ended) return false
            val sealed = input.readNBytesCompat(PIECE + TAG)
            val next = input.read()
            if (next >= 0) input.unread(next) else ended = true
            try {
                piece = cipher(Cipher.DECRYPT_MODE, fileKey, number++, ended).doFinal(sealed)
            } catch (_: GeneralSecurityException) {
                throw WrongPassphrase()
            }
            at = 0
        }
        return true
    }

    override fun read(): Int = if (more()) piece[at++].toInt() and 0xff else -1

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!more()) return -1
        val n = minOf(len, piece.size - at)
        piece.copyInto(b, off, at, at + n)
        at += n
        return n
    }

    override fun close() = input.close()

    companion object {
        /** Whether a file that begins like this is encrypted. */
        fun isEncrypted(start: ByteArray) = start.size >= MAGIC.size && start.copyOf(MAGIC.size).contentEquals(MAGIC)
        const val START = 8
    }
}

/** InputStream.readNBytes is there only since Android 13. */
internal fun InputStream.readNBytesCompat(most: Int): ByteArray {
    val out = ByteArrayOutputStream(most)
    val buffer = ByteArray(16 * 1024)
    while (out.size() < most) {
        val n = read(buffer, 0, minOf(buffer.size, most - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/** Keeps the key for automatic backups, so that the passphrase is asked for only once. */
interface Vault {
    fun seal(key: Key): String
    fun open(sealed: String): Key?
}

/** Encrypts it with a key that is made in the phone's key store and never leaves it. */
class PhoneVault : Vault {
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    override fun seal(key: Key): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(key.pack()), Base64.NO_WRAP)
    }

    /** null if the key store has lost its key, e.g. because the app's data came from another phone. */
    override fun open(sealed: String): Key? = runCatching {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12)) }
        Key.unpack(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()

    private companion object {
        const val ALIAS = "backup"
    }
}
