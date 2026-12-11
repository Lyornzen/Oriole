package com.oriole.app.backend.qqmusic

import com.oriole.app.ui.components.CoverUrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QqTrackIdCodecTest {

    @Test
    fun `encode and decode round trip with full and minimal parts`() {
        val full = QqTrackIdCodec.encode("0039MnYb0qxYhV", "0029MnYb0qxYhV", 97773L)
        assertEquals("0039MnYb0qxYhV:0029MnYb0qxYhV:97773", full)
        val decodedFull = QqTrackIdCodec.decode(full)
        assertEquals(QqTrackId("0039MnYb0qxYhV", "0029MnYb0qxYhV", 97773L), decodedFull)

        val minimal = QqTrackIdCodec.encode("001ABC")
        assertEquals("001ABC", minimal)
        assertEquals(QqTrackId("001ABC", "", 0L), QqTrackIdCodec.decode("001ABC"))
        assertNull(QqTrackIdCodec.decode("   "))
    }

    @Test
    fun `albumCoverUrl and singerAvatarUrl build 800x800 HD URLs and validate alphanumeric mid`() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M000001ZaQ7t2f3D.jpg?max_age=2592000",
            QqTrackIdCodec.albumCoverUrl("001ZaQ7t2f3D")
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R800x800M0000025NhlN2yWrP4.jpg?max_age=2592000",
            QqTrackIdCodec.singerAvatarUrl("0025NhlN2yWrP4")
        )
        assertNull(QqTrackIdCodec.albumCoverUrl("../bad"))
        assertNull(QqTrackIdCodec.singerAvatarUrl(""))
    }

    @Test
    fun `CoverUrlNormalizer upgrades low-res QQ Music covers and forces https`() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M0000024bjiL2aocxT.jpg?max_age=2592000",
            CoverUrlNormalizer.normalize(
                "http://y.gtimg.cn/music/photo_new/T002R180x180M0000024bjiL2aocxT.jpg?max_age=2592000",
                maxSizePx = 800
            )
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R500x500M0000025NhlN2yWrP4.jpg",
            CoverUrlNormalizer.normalize(
                "//y.gtimg.cn/music/photo_new/T001R150x150M0000025NhlN2yWrP4.jpg",
                maxSizePx = 200
            )
        )
        assertEquals(
            "https://qpic.y.qq.com/music_cover/0cthhV0GM91gWJWQ95ibGRGtXgKTNzsA9WnIZvH915S1UKmUibiattibew/600?n=1",
            CoverUrlNormalizer.normalize(
                "http://qpic.y.qq.com/music_cover/0cthhV0GM91gWJWQ95ibGRGtXgKTNzsA9WnIZvH915S1UKmUibiattibew/300?n=1",
                maxSizePx = 512
            )
        )
    }

    @Test
    fun `unescapeHtmlEntities decodes named and numeric entities`() {
        assertEquals(
            "I'm & \"you\" <3",
            QqTrackIdCodec.unescapeHtmlEntities("I&#39;m &amp; &quot;you&quot; &lt;3")
        )
        assertEquals("Don't stop", QqTrackIdCodec.unescapeHtmlEntities("Don&apos;t stop"))
    }
}
