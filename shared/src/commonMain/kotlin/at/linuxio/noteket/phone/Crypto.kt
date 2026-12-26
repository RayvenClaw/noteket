package at.linuxio.noteket.phone

// The phone's own cryptography. Nothing of it is made here.

/** SHA-256, piece by piece. */
expect class Digest() {
    fun update(bytes: ByteArray, off: Int, len: Int)
    fun done(): ByteArray
}

expect fun randomBytes(size: Int): ByteArray
expect fun hmac(key: ByteArray, data: ByteArray): ByteArray
/** PBKDF2 with HMAC-SHA256. */
expect fun stretch(passphrase: String, salt: ByteArray, rounds: Int, size: Int): ByteArray

/** AES-256-GCM: what is sealed, and behind it the tag of 16 bytes. */
expect fun seal(key: ByteArray, nonce: ByteArray, plain: ByteArray): ByteArray
/** null if it was changed, or the key is another one. */
expect fun unseal(key: ByteArray, nonce: ByteArray, sealed: ByteArray): ByteArray?
