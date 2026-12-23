package emirkuljanin.one.ring.core.security

import emirkuljanin.one.ring.core.RingError
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecDecode
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * [KeyVault] on iOS (secrets-and-privacy skill → Storage): a Keychain generic password, service
 * `emirkuljanin.one.ring`, account = the ring serial, readable after first unlock and never
 * synced or migrated to another device (`…ThisDeviceOnly`).
 *
 * Kotlin/Native calls the Security framework's C API directly. The query dictionaries are
 * CoreFoundation objects, so every one we create is released in `finally`.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosKeyVault(private val service: String = "emirkuljanin.one.ring") : KeyVault {
    /**
     * Updates the entry in place, and adds it only when none exists. It never deletes first:
     * if the write fails, the previous key is still there (it may be the only copy).
     */
    override suspend fun store(serial: String, keyHex: String): Unit = withContext(Dispatchers.Default) {
        val data = NSString.create(string = keyHex).dataUsingEncoding(NSUTF8StringEncoding)
            ?: throw RingError.Failed("couldn't encode the ring key")
        val dataRef = CFBridgingRetain(data)
        val status = try {
            withQuery(serial) { query ->
                val attributes = CFDictionaryCreateMutable(
                    null,
                    0,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                )
                try {
                    CFDictionaryAddValue(attributes, kSecValueData, dataRef)
                    CFDictionaryAddValue(
                        attributes,
                        kSecAttrAccessible,
                        kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                    )
                    val updated = SecItemUpdate(query, attributes)
                    if (updated == errSecItemNotFound) {
                        CFDictionaryAddValue(query, kSecValueData, dataRef)
                        CFDictionaryAddValue(
                            query,
                            kSecAttrAccessible,
                            kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                        )
                        SecItemAdd(query, null)
                    } else {
                        updated
                    }
                } finally {
                    CFRelease(attributes)
                }
            }
        } finally {
            CFRelease(dataRef)
        }
        if (status != errSecSuccess) throw RingError.Failed("couldn't save the ring key in the Keychain ($status)")
    }

    override suspend fun load(serial: String): String? = withContext(Dispatchers.Default) {
        memScoped {
            val result = alloc<CFTypeRefVar>()
            val status = withQuery(serial) { query ->
                CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
                SecItemCopyMatching(query, result.ptr)
            }
            when (status) {
                errSecSuccess -> {
                    // An entry that isn't readable text fails like Android's unreadable entry, never "no key".
                    (CFBridgingRelease(result.value) as? NSData)
                        ?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString() }
                        ?: throw RingError.Failed(UNREADABLE)
                }

                errSecItemNotFound -> null

                errSecDecode -> throw RingError.Failed(UNREADABLE)

                // Locked or busy, for example. The entry may be fine, and only an unreadable one may be replaced.
                else -> throw RingError.Interrupted("couldn't read the ring key from the Keychain ($status)")
            }
        }
    }

    override suspend fun delete(serial: String): Unit = withContext(Dispatchers.Default) { deleteItem(serial) }

    override fun toString(): String = "IosKeyVault"

    private companion object {
        const val UNREADABLE = "couldn't read the stored ring key: import it from your backup"
    }

    private fun deleteItem(serial: String) {
        val status = withQuery(serial) { query -> SecItemDelete(query) }
        if (status != errSecSuccess && status != errSecItemNotFound) {
            throw RingError.Failed("couldn't update the Keychain ($status)")
        }
    }

    /** A fresh generic-password query for [serial]; it and its strings are released afterwards. */
    private inline fun <T> withQuery(serial: String, block: (CFMutableDictionaryRef?) -> T): T {
        val query =
            CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val serviceRef = CFBridgingRetain(NSString.create(string = service))
        val accountRef = CFBridgingRetain(NSString.create(string = serial))
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, serviceRef)
            CFDictionaryAddValue(query, kSecAttrAccount, accountRef)
            return block(query)
        } finally {
            CFRelease(serviceRef)
            CFRelease(accountRef)
            CFRelease(query)
        }
    }
}
