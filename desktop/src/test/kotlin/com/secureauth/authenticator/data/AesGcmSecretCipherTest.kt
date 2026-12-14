package com.secureauth.authenticator.data

import com.secureauth.authenticator.data.encryption.AesGcmSecretCipher
import com.secureauth.authenticator.data.encryption.SecretDecryptionException
import com.secureauth.authenticator.testutil.testAesKey
import com.secureauth.authenticator.testutil.testCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class AesGcmSecretCipherTest {
    private val secret = "12345678901234567890".toByteArray()

    @Test
    fun roundTrip() {
        val cipher = testCipher()
        assertArrayEquals(secret, cipher.decrypt(cipher.encrypt(secret)))
    }

    @Test
    fun ciphertextLayoutAndNoPlaintextLeak() {
        val blob = testCipher().encrypt(secret)
        assertEquals(1 + 12 + secret.size + 16, blob.size)
        assertEquals(AesGcmSecretCipher.VERSION, blob[0])
        assertFalse(String(blob, Charsets.ISO_8859_1).contains(String(secret)))
    }

    @Test
    fun everyEncryptionUsesAFreshNonce() {
        val cipher = testCipher()
        val nonces = (1..500).map { cipher.encrypt(secret).copyOfRange(1, 13).toList() }.toSet()
        assertEquals(500, nonces.size)
    }

    @Test
    fun tamperingIsDetected() {
        val cipher = testCipher()
        val blob = cipher.encrypt(secret)
        for (i in blob.indices.drop(1)) {
            val t = blob.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            assertThrows(SecretDecryptionException::class.java) { cipher.decrypt(t) }
        }
    }

    @Test
    fun wrongKeyFails() {
        val blob = testCipher(testAesKey()).encrypt(secret)
        assertThrows(SecretDecryptionException::class.java) { testCipher(testAesKey()).decrypt(blob) }
    }

    @Test
    fun malformedBlobsRejected() {
        val c = testCipher()
        assertThrows(SecretDecryptionException::class.java) { c.decrypt(ByteArray(0)) }
        assertThrows(SecretDecryptionException::class.java) { c.decrypt(ByteArray(20)) }
        assertThrows(SecretDecryptionException::class.java) { c.decrypt(c.encrypt(secret).also { it[0] = 9 }) }
    }
}
