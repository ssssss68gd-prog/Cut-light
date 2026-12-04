package com.example.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object ApiKeyCrypto {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "cutlite_byok_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val ENVELOPE_PREFIX = "v1:"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    private val secureRandom = SecureRandom()

    fun isEncryptedEnvelope(value: String): Boolean = value.startsWith(ENVELOPE_PREFIX)

    fun encrypt(plaintext: String): String {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) return ""
        val key = getOrCreateKeyStoreKey()
        return encryptWithSecretKey(key, trimmed)
    }

    fun decrypt(storedValue: String): String {
        if (storedValue.isBlank()) return ""
        if (!isEncryptedEnvelope(storedValue)) {
            return storedValue.trim()
        }
        return runCatching {
            val key = getExistingKeyStoreKey() ?: return ""
            decryptWithSecretKey(key, storedValue)
        }.getOrDefault("")
    }

    internal fun encryptWithSecretKey(secretKey: SecretKey, plaintext: String): String {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) return ""
        val iv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        }
        val cipherBytes = cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8))
        return "$ENVELOPE_PREFIX${encodeBase64Url(iv)}:${encodeBase64Url(cipherBytes)}"
    }

    internal fun decryptWithSecretKey(secretKey: SecretKey, storedValue: String): String {
        if (storedValue.isBlank()) return ""
        if (!isEncryptedEnvelope(storedValue)) return storedValue.trim()
        val parts = storedValue.removePrefix(ENVELOPE_PREFIX).split(':')
        if (parts.size != 2) return ""
        val iv = decodeBase64Url(parts[0]) ?: return ""
        val cipherBytes = decodeBase64Url(parts[1]) ?: return ""
        if (iv.size != IV_LENGTH_BYTES || cipherBytes.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            }
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getExistingKeyStoreKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKeyStoreKey(): SecretKey {
        getExistingKeyStoreKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    internal fun encodeBase64Url(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            out.append(B64_ALPHABET[b0 ushr 2])
            out.append(B64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                out.append(B64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            }
            if (hasB2) {
                out.append(B64_ALPHABET[b2 and 0x3F])
            }
            i += 3
        }
        return out.toString()
    }

    internal fun decodeBase64Url(encoded: String): ByteArray? {
        if (encoded.isEmpty()) return ByteArray(0)
        val mod = encoded.length % 4
        if (mod == 1) return null
        val out = ArrayList<Byte>((encoded.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in encoded) {
            if (ch == '=') break
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '-', '+' -> 62
                '_', '/' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer ushr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
