@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.phone

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.refTo
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess
import platform.Foundation.NSData
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault

/** Not to be used by two threads at once, nor after [done]. */
actual class Digest {
    private val state = nativeHeap.alloc<CC_SHA256_CTX>().also { CC_SHA256_Init(it.ptr) }
    @Suppress("unused") @OptIn(kotlin.experimental.ExperimentalNativeApi::class)
    private val cleaner = kotlin.native.ref.createCleaner(state) { nativeHeap.free(it) }

    actual fun update(bytes: ByteArray, off: Int, len: Int) { if (len > 0) bytes.usePinned { CC_SHA256_Update(state.ptr, it.addressOf(off), len.convert()) } }
    actual fun done(): ByteArray = ByteArray(32).also { out -> out.usePinned { CC_SHA256_Final(it.addressOf(0).reinterpret(), state.ptr) } }
}

actual fun randomBytes(size: Int): ByteArray = ByteArray(size).also {
    check(SecRandomCopyBytes(kSecRandomDefault, size.convert(), it.refTo(0)) == errSecSuccess) { "This phone gives no random numbers." }
}

actual fun hmac(key: ByteArray, data: ByteArray): ByteArray = ByteArray(32).also { CCHmac(kCCHmacAlgSHA256, key.refTo(0), key.size.convert(), data.refTo(0), data.size.convert(), it.refTo(0)) }

actual fun stretch(passphrase: String, salt: ByteArray, rounds: Int, size: Int): ByteArray {
    val out = ByteArray(size)
    val length = passphrase.encodeToByteArray().size
    val answer = salt.usePinned { from -> out.usePinned { to ->
        CCKeyDerivationPBKDF(kCCPBKDF2, passphrase, length.convert(), from.addressOf(0).reinterpret(), salt.size.convert(), kCCPRFHmacAlgSHA256, rounds.convert(), to.addressOf(0).reinterpret(), size.convert())
    } }
    if (answer != kCCSuccess) throw IOException("The key cannot be made ($answer).")
    return out
}

/**
 * AES-GCM. Apple has it only in CryptoKit, which speaks nothing but Swift: ios/Noteket/Gcm.swift gives it to the app when it
 * starts. null stands for "that did not work".
 */
interface Gcm {
    fun seal(key: NSData, nonce: NSData, plain: NSData): NSData?
    fun unseal(key: NSData, nonce: NSData, sealed: NSData): NSData?
}

lateinit var gcm: Gcm

actual fun seal(key: ByteArray, nonce: ByteArray, plain: ByteArray): ByteArray =
    gcm.seal(key.toData(), nonce.toData(), plain.toData())?.toBytes() ?: throw IOException("Encrypting did not work.")
actual fun unseal(key: ByteArray, nonce: ByteArray, sealed: ByteArray): ByteArray? = gcm.unseal(key.toData(), nonce.toData(), sealed.toData())?.toBytes()
