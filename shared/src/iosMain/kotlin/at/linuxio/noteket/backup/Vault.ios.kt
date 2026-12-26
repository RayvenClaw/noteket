@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.backup

import at.linuxio.noteket.phone.IOException
import at.linuxio.noteket.phone.lend
import at.linuxio.noteket.phone.toBytes
import at.linuxio.noteket.phone.toData
import at.linuxio.noteket.phone.word
import kotlin.uuid.Uuid
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.CoreFoundation.CFTypeRefVar
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSString
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** The key lies in the phone's keychain and never leaves this phone; the app remembers only under which name. */
class Keychain : Vault {
    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun item(vararg more: Pair<String, Any>) = NSMutableDictionary().apply {
        for ((key, value) in listOf(kSecClass.word to kSecClassGenericPassword.word, kSecAttrService.word to "at.linuxio.noteket.backup") + more) setObject(value, key as NSString)
    }

    override fun seal(key: Key): String {
        val name = Uuid.random().toString()
        // backups are made in the background too, when the phone may be locked again
        val new = item(kSecAttrAccount.word to name, kSecValueData.word to key.pack().toData(), kSecAttrAccessible.word to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly.word)
        val answer = lend(new) { SecItemAdd(it?.reinterpret(), null) }
        if (answer != errSecSuccess) throw IOException("The phone's keychain does not take the key ($answer).")
        return name
    }

    override fun open(sealed: String): Key? = memScoped {
        val found = alloc<CFTypeRefVar>()
        val answer = lend(item(kSecAttrAccount.word to sealed, kSecReturnData.word to true)) { SecItemCopyMatching(it?.reinterpret(), found.ptr) }
        if (answer != errSecSuccess) return null
        (CFBridgingRelease(found.value) as? NSData)?.let { runCatching { Key.unpack(it.toBytes()) }.getOrNull() }
    }
}
