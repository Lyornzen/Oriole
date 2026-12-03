package com.oriole.app.backend.bilibili

/**
 * Pure-Kotlin bidirectional Bilibili AV <-> BV video ID codec (modeled on `cwuom/NeriPlayer`).
 */
object BiliVideoIdCodec {

    private const val ALPHABET = "FcwAPNKTMug3GV5Lj7EJnHpWsx4tb8haYeviqBz6rkCy12mUSDQX9RdoZf"
    private const val XOR_CODE = 23442827791579L
    private const val MASK_CODE = 2251799813685247L
    private const val MAX_AID = 1L shl 51
    private const val BASE = 58L
    private const val BV_LEN = 12

    fun aidToBvid(aid: Long): String {
        if (aid <= 0L || aid >= MAX_AID) return ""
        var tmp = (MAX_AID or aid) xor XOR_CODE
        val chars = CharArray(BV_LEN)
        chars[0] = 'B'
        chars[1] = 'V'
        chars[2] = '1'
        for (i in BV_LEN - 1 downTo 3) {
            chars[i] = ALPHABET[(tmp % BASE).toInt()]
            tmp /= BASE
        }
        val t3 = chars[3]
        chars[3] = chars[9]
        chars[9] = t3
        val t4 = chars[4]
        chars[4] = chars[7]
        chars[7] = t4
        return String(chars)
    }

    fun bvidToAid(bvid: String): Long {
        if (bvid.length != BV_LEN || !bvid.startsWith("BV1")) return 0L
        val chars = bvid.toCharArray()
        val t3 = chars[3]
        chars[3] = chars[9]
        chars[9] = t3
        val t4 = chars[4]
        chars[4] = chars[7]
        chars[7] = t4
        var tmp = 0L
        for (i in 3 until BV_LEN) {
            val idx = ALPHABET.indexOf(chars[i])
            if (idx < 0) return 0L
            tmp = tmp * BASE + idx
        }
        val aid = (tmp and MASK_CODE) xor XOR_CODE
        return if (aid > 0L) aid else 0L
    }
}
