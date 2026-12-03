package com.oriole.app.backend.bilibili

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliVideoIdCodecTest {

    @Test
    fun `aidToBvid and bvidToAid round-trip valid aids cleanly`() {
        val sampleAids = listOf(1L, 2L, 170001L, 810872L, 455017605L, 1122334455L, (1L shl 50) + 12345L)
        for (aid in sampleAids) {
            val bvid = BiliVideoIdCodec.aidToBvid(aid)
            assertEquals("Expected 12-char BV ID for aid=$aid", 12, bvid.length)
            assertTrue("Expected BV1 prefix for $bvid", bvid.startsWith("BV1"))
            assertEquals(aid, BiliVideoIdCodec.bvidToAid(bvid))
        }
    }

    @Test
    fun `invalid aids and bvids return empty or zero safely`() {
        assertEquals("", BiliVideoIdCodec.aidToBvid(0L))
        assertEquals("", BiliVideoIdCodec.aidToBvid(-42L))
        assertEquals("", BiliVideoIdCodec.aidToBvid(1L shl 51))

        assertEquals(0L, BiliVideoIdCodec.bvidToAid(""))
        assertEquals(0L, BiliVideoIdCodec.bvidToAid("av170001"))
        assertEquals(0L, BiliVideoIdCodec.bvidToAid("BV1short"))
        assertEquals(0L, BiliVideoIdCodec.bvidToAid("BV2AAAAAAAAA"))
        assertEquals(0L, BiliVideoIdCodec.bvidToAid("BV17x411w7K!"))
    }
}
