package com.oriole.app.backend.netease

import com.oriole.app.backend.net.QrCodeMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetEaseCryptoTest {

    @Test
    fun `weapiEncrypt produces valid params and 256-hex encSecKey`() {
        val secretKey = "0123456789abcdef"
        val payload1 = NetEaseCrypto.weapiEncrypt("""{"type":1}""", secretKey)
        val payload2 = NetEaseCrypto.weapiEncrypt("""{"type":1}""", secretKey)

        assertTrue(payload1.params.isNotBlank())
        assertEquals(256, payload1.encSecKey.length)
        assertTrue(payload1.encSecKey.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(payload1, payload2)

        val differentSecret = NetEaseCrypto.weapiEncrypt("""{"type":1}""", "fedcba9876543210")
        assertNotEquals(payload1.encSecKey, differentSecret.encSecKey)
        assertNotEquals(payload1.params, differentSecret.params)
    }

    @Test
    fun `QrCodeMatrix encodes NetEase login URL with intact 7x7 finder patterns`() {
        val matrix = QrCodeMatrix.encode("https://music.163.com/login?codekey=test-1234")
        assertTrue(matrix.size >= 21)
        assertEquals(matrix.size * matrix.size, matrix.modules.size)

        // Verify all 3 corner 7x7 finder patterns (top-left, top-right, bottom-left)
        fun assertFinderAt(originX: Int, originY: Int) {
            for (dy in 0 until 7) {
                for (dx in 0 until 7) {
                    val isBorder = dx == 0 || dx == 6 || dy == 0 || dy == 6
                    val isInnerSquare = dx in 2..4 && dy in 2..4
                    val expected = isBorder || isInnerSquare
                    assertEquals(
                        "Finder mismatch at ($originX+$dx, $originY+$dy)",
                        expected,
                        matrix.get(originX + dx, originY + dy)
                    )
                }
            }
        }

        assertFinderAt(0, 0)
        assertFinderAt(matrix.size - 7, 0)
        assertFinderAt(0, matrix.size - 7)
        // Dark module at (8, size - 8)
        assertTrue(matrix.get(8, matrix.size - 8))
        // Ensure matrix isn't uniform
        assertTrue(matrix.modules.any { it })
        assertFalse(matrix.modules.all { it })
    }
}
