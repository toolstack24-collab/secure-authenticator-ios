package com.secureauth.authenticator.data.encryption

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts account secrets at rest. */
interface SecretCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

class SecretDecryptionException(message: String, cause: Throwable? = null) : GeneralSecurityException(message, cause)

/**
 * AES-256-GCM. Blob layout: [version:1][iv:12][ciphertext||tag:16].
 *
 * The IV is never supplied by us: the cipher is initialised without parameters so the provider
 * (Android Keystore, or the JCE provider in tests) generates a fresh random 96-bit IV for every
 * encryption. Android Keystore additionally refuses caller-provided IVs (randomized encryption
 * required), so nonce reuse with the same key is structurally impossible.
 */
class AesGcmSecretCipher(private val keyProvider: () -> SecretKey) : SecretCipher {

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        cipher.updateAAD(AAD)
        val iv = cipher.iv
        check(iv != null && iv.size == IV_SIZE) { "Unexpected IV" }
        val ct = cipher.doFinal(plaintext)
        return ByteArray(1 + IV_SIZE + ct.size).also {
            it[0] = VERSION
            System.arraycopy(iv, 0, it, 1, IV_SIZE)
            System.arraycopy(ct, 0, it, 1 + IV_SIZE, ct.size)
        }
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size < 1 + IV_SIZE + TAG_BYTES || blob[0] != VERSION) {
            throw SecretDecryptionException("Unsupported or corrupted secret blob")
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BYTES * 8, blob, 1, IV_SIZE))
            cipher.updateAAD(AAD)
            cipher.doFinal(blob, 1 + IV_SIZE, blob.size - 1 - IV_SIZE)
        } catch (e: GeneralSecurityException) {
            throw SecretDecryptionException("Secret could not be decrypted", e)
        }
    }

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BYTES = 16
        const val VERSION: Byte = 1
        private val AAD = "com.secureauth.account-secret.v1".toByteArray()
    }
}
