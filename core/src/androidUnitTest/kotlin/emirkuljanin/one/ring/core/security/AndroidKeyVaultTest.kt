package emirkuljanin.one.ring.core.security

import android.content.Context
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import kotlin.test.assertFailsWith

/**
 * The encryption and storage logic of [AndroidKeyVault]. Robolectric has no AndroidKeyStore, so a
 * plain AES key stands in for the wrapping key; the Keystore path is checked on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidKeyVaultTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("key_vault_test", Context.MODE_PRIVATE)
    private val wrappingKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AndroidKeyVault(prefs, { wrappingKey }, Dispatchers.Unconfined)
    private val key = "0123456789abcdef0123456789abcdef"

    @Test
    fun storedKeysRoundTripAndAreEncryptedAtRest() = runTest {
        vault.store("FAKE00001234", key)

        assertEquals(key, vault.load("FAKE00001234"))
        prefs.all.values.forEach { assertFalse("the plain key must not be on disk", key in it.toString()) }
    }

    @Test
    fun eachSerialHasItsOwnEntry() = runTest {
        vault.store("FAKE00001234", key)

        assertNull(vault.load("OTHER0000000"))
        vault.delete("FAKE00001234")
        assertNull(vault.load("FAKE00001234"))
    }

    @Test
    fun keystoreRuntimeFailuresBecomeRingErrors() = runTest {
        vault.store("FAKE00001234", key)
        val failing =
            AndroidKeyVault(prefs, { throw ProviderException("keystore unavailable") }, Dispatchers.Unconfined)

        assertFailsWith<RingError.Failed> { failing.store("OTHER0000000", key) }
        // A Keystore glitch is an interruption (retry), not a broken key (import).
        assertFailsWith<RingError.Interrupted> { failing.load("FAKE00001234") }
        assertNull("a failed store writes nothing", vault.load("OTHER0000000"))
    }

    @Test
    fun aTamperedEntryFailsInsteadOfReturningAWrongKey() = runTest {
        vault.store("FAKE00001234", key)
        prefs.edit().putString("key_FAKE00001234", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").commit()

        assertFailsWith<RingError.Failed> { vault.load("FAKE00001234") }
        prefs.edit().putString("key_FAKE00001234", "not Base64!").commit()
        assertFailsWith<RingError.Failed> { vault.load("FAKE00001234") }
    }

    /** The Keystore lost our wrapping key and made a new one: the old entry is gone for good, a new one works. */
    @Test
    fun anEntryFromAnotherWrappingKeyIsUnreadableAndCanBeReplaced() = runTest {
        vault.store("FAKE00001234", key)
        val newWrappingKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val later = AndroidKeyVault(prefs, { newWrappingKey }, Dispatchers.Unconfined)

        assertFailsWith<RingError.Failed> { later.load("FAKE00001234") }
        later.store("FAKE00001234", key.reversed())
        assertEquals(key.reversed(), later.load("FAKE00001234"))
    }

    /**
     * Only a certain "unreadable" lets the user replace a key. If the Keystore never recovers, a new key can't be
     * stored either (docs/product.md, Pairing defaults).
     */
    @Test
    fun anyOtherKeystoreProblemDoesNotMakeTheKeyUnreadable() = runTest {
        vault.store("FAKE00001234", key)

        for (problem in listOf(UnrecoverableKeyException("keystore"), InvalidKeyException("keystore"))) {
            val failing = AndroidKeyVault(prefs, { throw problem }, Dispatchers.Unconfined)
            assertFailsWith<RingError.Interrupted> { failing.load("FAKE00001234") }
            assertFailsWith<RingError.Failed> { failing.store("FAKE00001234", key.reversed()) }
        }
        assertEquals(key, vault.load("FAKE00001234"))
    }
}
