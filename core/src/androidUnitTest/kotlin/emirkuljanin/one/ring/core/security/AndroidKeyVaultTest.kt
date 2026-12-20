package emirkuljanin.one.ring.core.security

import android.content.Context
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.ProviderException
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
        val busy = assertFailsWith<RingError.Failed> { failing.load("FAKE00001234") }
        assertTrue("a Keystore glitch isn't a broken key", busy.message.orEmpty().contains("try again"))
        assertNull("a failed store writes nothing", vault.load("OTHER0000000"))
    }

    @Test
    fun aTamperedEntryFailsInsteadOfReturningAWrongKey() = runTest {
        vault.store("FAKE00001234", key)
        prefs.edit().putString("key_FAKE00001234", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").commit()

        assertFailsWith<RingError.Failed> { vault.load("FAKE00001234") }
    }
}
