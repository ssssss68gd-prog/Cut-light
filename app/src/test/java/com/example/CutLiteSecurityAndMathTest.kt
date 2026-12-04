package com.example

import com.example.ai.MultiProviderAiClient
import com.example.data.local.ApiKeyCrypto
import com.example.photo.PhotoEditorEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

class CutLiteSecurityAndMathTest {

    private fun testAesKey(): SecretKeySpec {
        val raw = ByteArray(32) { idx -> (idx * 7 + 13).toByte() }
        return SecretKeySpec(raw, "AES")
    }

    @Test
    fun `api key crypto encrypts with random iv and round trips cleanly`() {
        val key = testAesKey()
        val secret = "sk-live-cutlite-test-99182736"

        val enc1 = ApiKeyCrypto.encryptWithSecretKey(key, secret)
        val enc2 = ApiKeyCrypto.encryptWithSecretKey(key, secret)

        assertTrue(ApiKeyCrypto.isEncryptedEnvelope(enc1))
        assertTrue(ApiKeyCrypto.isEncryptedEnvelope(enc2))
        assertNotEquals(enc1, enc2)
        assertFalse(enc1.contains(secret))

        assertEquals(secret, ApiKeyCrypto.decryptWithSecretKey(key, enc1))
        assertEquals(secret, ApiKeyCrypto.decryptWithSecretKey(key, enc2))
    }

    @Test
    fun `api key crypto rejects tampered ciphertext and handles legacy plaintext`() {
        val key = testAesKey()
        val secret = "AIzaSyExampleTestKey12345"
        val enc = ApiKeyCrypto.encryptWithSecretKey(key, secret)

        val parts = enc.split(":")
        assertEquals(3, parts.size)
        val flippedLastChar = if (parts[2].last() == 'A') 'B' else 'A'
        val tampered = "${parts[0]}:${parts[1]}:${parts[2].dropLast(1)}$flippedLastChar"

        assertEquals("", ApiKeyCrypto.decryptWithSecretKey(key, tampered))
        assertEquals("", ApiKeyCrypto.decryptWithSecretKey(key, "v1:invalid:payload"))
        assertFalse(ApiKeyCrypto.isEncryptedEnvelope(secret))
        assertEquals(secret, ApiKeyCrypto.decryptWithSecretKey(key, secret))
    }

    @Test
    fun `base64url helper round trips various byte lengths`() {
        for (len in 0..40) {
            val bytes = ByteArray(len) { (it * 31 + 5).toByte() }
            val encoded = ApiKeyCrypto.encodeBase64Url(bytes)
            val decoded = ApiKeyCrypto.decodeBase64Url(encoded)
            assertNotNull(decoded)
            assertArrayEquals(bytes, decoded)
        }
    }

    @Test
    fun `model id validator accepts safe ids and blocks path or query injection`() {
        assertEquals("gemini-4-hydrogen", MultiProviderAiClient.validateModelId(" gemini-4-hydrogen "))
        assertEquals("gpt-4.1-mini", MultiProviderAiClient.validateModelId("gpt-4.1-mini"))
        assertEquals("claude-sonnet-4-20250514", MultiProviderAiClient.validateModelId("claude-sonnet-4-20250514"))

        assertNull(MultiProviderAiClient.validateModelId("../otherEndpoint"))
        assertNull(MultiProviderAiClient.validateModelId("gemini?key=leak"))
        assertNull(MultiProviderAiClient.validateModelId("gemini#fragment"))
        assertNull(MultiProviderAiClient.validateModelId("models/gemini-2.5"))
        assertNull(MultiProviderAiClient.validateModelId("model with spaces"))
        assertNull(MultiProviderAiClient.validateModelId(""))
        assertNull(MultiProviderAiClient.validateModelId("a".repeat(81)))
    }

    @Test
    fun `fit tap mapper ignores letterbox bars and maps landscape image accurately`() {
        // 1600x900 landscape photo inside 1000x1000 square container -> rendered 1000x562.5 centered vertically
        assertNull(PhotoEditorEngine.mapFitTapToImageFraction(500f, 100f, 1000f, 1000f, 1600, 900))
        assertNull(PhotoEditorEngine.mapFitTapToImageFraction(500f, 900f, 1000f, 1000f, 1600, 900))

        val center = PhotoEditorEngine.mapFitTapToImageFraction(500f, 500f, 1000f, 1000f, 1600, 900)
        assertNotNull(center)
        assertEquals(0.5f, center!!.first, 0.001f)
        assertEquals(0.5f, center.second, 0.001f)

        val topEdge = PhotoEditorEngine.mapFitTapToImageFraction(250f, 218.75f, 1000f, 1000f, 1600, 900)
        assertNotNull(topEdge)
        assertEquals(0.25f, topEdge!!.first, 0.001f)
        assertEquals(0.0f, topEdge.second, 0.001f)
    }

    @Test
    fun `fit tap mapper ignores pillarbox bars on portrait image`() {
        // 900x1600 portrait photo inside 1000x800 container -> scale = 0.5 -> rendered 450x800, left = 275
        assertNull(PhotoEditorEngine.mapFitTapToImageFraction(150f, 400f, 1000f, 800f, 900, 1600))
        assertNull(PhotoEditorEngine.mapFitTapToImageFraction(850f, 400f, 1000f, 800f, 900, 1600))

        val inside = PhotoEditorEngine.mapFitTapToImageFraction(500f, 200f, 1000f, 800f, 900, 1600)
        assertNotNull(inside)
        assertEquals(0.5f, inside!!.first, 0.001f)
        assertEquals(0.25f, inside.second, 0.001f)
    }
}
