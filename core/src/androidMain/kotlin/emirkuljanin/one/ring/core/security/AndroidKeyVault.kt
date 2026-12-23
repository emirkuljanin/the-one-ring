package emirkuljanin.one.ring.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import java.security.ProviderException
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [KeyVault] on Android (secrets-and-privacy skill → Storage): a non-exportable AES-256-GCM key
 * in AndroidKeyStore (alias `one_ring_key_wrap`) encrypts the ring key. Only the ciphertext and
 * IV are stored, in the private SharedPreferences file `key_vault`. Not EncryptedSharedPreferences,
 * which is deprecated. `allowBackup=false` keeps the file out of cloud backups.
 *
 * @param wrappingKey the AES key that encrypts entries. Production uses AndroidKeyStore; tests
 *   pass a plain key, because Robolectric has no AndroidKeyStore.
 */
class AndroidKeyVault internal constructor(
    private val prefs: SharedPreferences,
    private val wrappingKey: () -> SecretKey,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : KeyVault {
    constructor(context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE),
        wrappingKey = ::keystoreWrappingKey,
    )

    override suspend fun store(serial: String, keyHex: String): Unit = withContext(dispatcher) {
        val (iv, ciphertext) = encrypt(keyHex) ?: throw RingError.Failed("couldn't encrypt the ring key")
        val saved = prefs.edit()
            .putString(ivName(serial), encoder.encodeToString(iv))
            .putString(dataName(serial), encoder.encodeToString(ciphertext))
            .commit() // synchronous: the key must be on disk before pairing continues
        if (!saved) throw RingError.Failed("couldn't save the ring key")
    }

    override suspend fun load(serial: String): String? = withContext(dispatcher) {
        val iv = prefs.getString(ivName(serial), null) ?: return@withContext null
        val ciphertext = prefs.getString(dataName(serial), null) ?: return@withContext null
        val plain = try {
            decrypt(iv, ciphertext)
        } catch (_: ProviderException) { // a Keystore glitch: the entry itself is fine
            throw RingError.Interrupted(KEYSTORE_SILENT)
        } catch (_: GeneralSecurityException) { // the Keystore failed in another way: the entry may be fine
            throw RingError.Interrupted(KEYSTORE_SILENT)
        }
        // A tampered entry, or one from a Keystore key that is gone: never return a wrong key.
        plain ?: throw RingError.Failed("couldn't read the stored ring key: import it from your backup")
    }

    override suspend fun delete(serial: String): Unit = withContext(dispatcher) {
        val deleted = prefs.edit().remove(ivName(serial)).remove(dataName(serial)).commit()
        if (!deleted) throw RingError.Failed("couldn't delete the ring key")
    }

    /** (iv, ciphertext), or null if the platform crypto fails. */
    private fun encrypt(keyHex: String): Pair<ByteArray, ByteArray>? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        cipher.iv to cipher.doFinal(keyHex.encodeToByteArray())
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) { // AndroidKeyStore's runtime failures on some devices
        null
    }

    /**
     * The plain key, or null if this entry can never be decrypted. The user may then replace it, so only a
     * certain answer counts: every other failure is thrown.
     */
    private fun decrypt(iv: String, ciphertext: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(GCM_TAG_BITS, decoder.decode(iv)))
        cipher.doFinal(decoder.decode(ciphertext)).decodeToString()
    } catch (_: AEADBadTagException) { // tampered, or encrypted with another key
        null
    } catch (_: InvalidAlgorithmParameterException) { // not a valid IV
        null
    } catch (_: IllegalArgumentException) { // not valid Base64
        null
    }

    override fun toString(): String = "AndroidKeyVault"

    private fun ivName(serial: String) = "iv_$serial"

    private fun dataName(serial: String) = "key_$serial"

    private companion object {
        const val PREFS_FILE = "key_vault"
        const val KEYSTORE_SILENT = "the phone's key store didn't respond"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "one_ring_key_wrap"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val AES_KEY_BITS = 256
        val encoder: Base64.Encoder = Base64.getEncoder()
        val decoder: Base64.Decoder = Base64.getDecoder()

        /** The wrapping key from AndroidKeyStore, created on first use. It never leaves the Keystore. */
        fun keystoreWrappingKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_BITS)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
                init(spec)
            }.generateKey()
        }
    }
}
