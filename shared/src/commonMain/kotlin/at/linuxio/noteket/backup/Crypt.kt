package at.linuxio.noteket.backup

import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.InputStream
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.hmac
import at.linuxio.noteket.phone.most
import at.linuxio.noteket.phone.randomBytes
import at.linuxio.noteket.phone.seal
import at.linuxio.noteket.phone.stretch
import at.linuxio.noteket.phone.unseal
import at.linuxio.noteket.phone.write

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
    fun pack(): ByteArray = rounds.four() + salt + bytes

    companion object {
        const val ROUNDS = 600_000

        fun make(passphrase: String, salt: ByteArray = randomBytes(16), rounds: Int = ROUNDS) = Key(salt, rounds, stretch(passphrase, salt, rounds, 32))

        fun unpack(packed: ByteArray): Key {
            require(packed.size == 4 + 16 + 32)
            return Key(rounds = packed.fourAt(0), salt = packed.copyOfRange(4, 20), bytes = packed.copyOfRange(20, 52))
        }
    }
}

private fun Int.four() = ByteArray(4) { (this ushr 24 - 8 * it).toByte() }
private fun ByteArray.fourAt(at: Int) = (0..3).fold(0) { all, i -> all shl 8 or (this[at + i].toInt() and 0xff) }

private val MAGIC = "NOTEKET1".encodeToByteArray()
private const val PIECE = 64 * 1024
private const val TAG = 16

private const val HEADER = 8 + 4 + 16 + 32

/** The number of a piece (11 bytes), and whether it is the last one. */
private fun nonce(number: Long, last: Boolean) = ByteArray(12).also {
    for (i in 0..7) it[3 + i] = (number ushr 56 - 8 * i).toByte()
    it[11] = if (last) 1 else 0
}

/** Closing it writes the last piece; without that the file is not valid. */
class Encrypting(private val out: OutputStream, key: Key) : OutputStream() {
    private val fileKey: ByteArray
    private val piece = ByteArray(PIECE)
    private var filled = 0
    private var number = 0L
    private var closed = false

    init {
        val header = MAGIC + key.rounds.four() + key.salt + randomBytes(32)
        fileKey = hmac(key.bytes, header)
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
        out.write(seal(fileKey, nonce(number++, last), if (filled == PIECE) piece else piece.copyOf(filled)))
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
class Decrypting(private val input: InputStream, key: (salt: ByteArray, rounds: Int) -> Key) : InputStream() {
    private val fileKey: ByteArray
    /** Read already, to know whether a piece is the last one: the first byte of the next. */
    private var ahead: ByteArray
    private var piece = ByteArray(0)
    private var at = 0
    private var number = 0L
    private var ended = false

    init {
        val header = input.most(HEADER)
        if (header.size < HEADER) throw BadBackup("The backup is not complete.")
        val rounds = header.fourAt(MAGIC.size)
        if (!isEncrypted(header) || rounds !in 1..10_000_000) throw WrongPassphrase()
        fileKey = hmac(key(header.copyOfRange(MAGIC.size + 4, MAGIC.size + 20), rounds).bytes, header)
        ahead = input.most(1)
    }

    private fun more(): Boolean {
        while (at == piece.size) {
            if (ended) return false
            val sealed = ahead + input.most(PIECE + TAG - ahead.size)
            ahead = input.most(1)
            ended = ahead.isEmpty()
            piece = unseal(fileKey, nonce(number++, ended), sealed) ?: throw WrongPassphrase()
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

/** Keeps the key for automatic backups, so that the passphrase is asked for only once. */
interface Vault {
    fun seal(key: Key): String
    fun open(sealed: String): Key?
}
