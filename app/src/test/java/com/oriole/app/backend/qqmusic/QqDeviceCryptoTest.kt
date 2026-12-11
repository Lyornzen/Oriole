package com.oriole.app.backend.qqmusic

import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.obj
import com.oriole.app.backend.net.str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import javax.crypto.Cipher

class QqDeviceCryptoTest {

    @Test
    fun `hash33 matches ptqrtoken and g_tk algorithms`() {
        assertEquals(0, QqDeviceCrypto.hash33("", 0))
        assertEquals(5381, QqDeviceCrypto.hash33("", 5381))
        val gtk = QqDeviceCrypto.hash33("abcdef", 5381)
        assertTrue(gtk >= 0)
        // Cross-check exact JavaScript hash33 calculation: h += (h << 5) + ch
        var expected = 5381
        for (c in "abcdef") {
            expected += (expected shl 5) + c.code
        }
        assertEquals(expected and 0x7fffffff, gtk)
    }

    @Test
    fun `md5Hex matches known RFC 1321 test vector`() {
        assertEquals(
            "900150983cd24fb0d6963f7d28e17f72",
            QqDeviceCrypto.md5Hex("a", "b", "c")
        )
    }

    @Test
    fun `rsaesPkcs1Encrypt decrypts cleanly with Cipher RSA ECB PKCS1Padding`() {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        val pair = gen.generateKeyPair()
        val pub = pair.public as RSAPublicKey
        val priv = pair.private as RSAPrivateKey

        val modulusHex = pub.modulus.toString(16).let { if (it.length % 2 == 1) "0$it" else it }
        val plaintext = "0123456789abcdef".toByteArray(Charsets.UTF_8)
        val ciphertext = QqDeviceCrypto.rsaesPkcs1Encrypt(plaintext, modulusHex, pub.publicExponent)
        assertEquals(128, ciphertext.size)

        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, priv)
        val decrypted = cipher.doFinal(ciphertext)
        assertEquals("0123456789abcdef", String(decrypted, Charsets.UTF_8))
    }

    @Test
    fun `android device JSON round-trip and QIMEI envelope generation`() {
        val dev = QqDeviceCrypto.createAndroidDevice().copy(
            qimei = "q16value",
            qimei36 = "q36value",
            qimeiSavedAt = 1_700_000_000_000L
        )
        val restored = QqAndroidDevice.fromJson(dev.toJson())
        assertNotNull(restored)
        assertEquals(dev, restored)

        val envelope = QqDeviceCrypto.buildQimeiRequest(dev, 1_700_000_000_000L)
        assertEquals("GetQimei", envelope.headers["method"])
        assertEquals("qimei_qq_android", envelope.headers["appid"])
        val bodyObj = MiniJson.parse(envelope.bodyJson).asObj()!!
        val qimeiParams = bodyObj.obj("qimeiParams")!!
        assertTrue(!qimeiParams.str("key").isNullOrBlank())
        assertTrue(!qimeiParams.str("params").isNullOrBlank())
        assertEquals("1700000000", qimeiParams.str("time"))
    }
}
