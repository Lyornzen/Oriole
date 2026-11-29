package com.oriole.app.backend.net

/**
 * Pure-Kotlin QR code matrix (`size x size`, row-major) supporting Byte mode & EC Level L
 * for Versions 1–6 (up to 134 UTF-8 bytes, covering NetEase QR login URLs without external libs).
 */
class QrMatrix(
    val size: Int,
    val modules: BooleanArray
) {
    fun get(x: Int, y: Int): Boolean = modules[y * size + x]
}

object QrCodeMatrix {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val totalCodewords: Int,
        val dataCodewords: Int,
        val ecPerBlock: Int,
        val numBlocks: Int,
        val alignmentCoords: IntArray
    )

    private val VERSIONS = listOf(
        VersionSpec(1, 21, 26, 19, 7, 1, intArrayOf()),
        VersionSpec(2, 25, 44, 34, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 70, 55, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 100, 80, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 37, 134, 108, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 41, 172, 136, 18, 2, intArrayOf(6, 34))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    fun encode(text: String): QrMatrix {
        val payload = text.toByteArray(Charsets.UTF_8)
        // Byte mode overhead: 4-bit mode + 8-bit count + 4-bit terminator = 2 bytes max overhead.
        val spec = VERSIONS.firstOrNull { payload.size + 2 <= it.dataCodewords }
            ?: error("Payload too long for QR Versions 1..6 (${payload.size} bytes)")

        val dataCodewords = encodeDataCodewords(payload, spec)
        val allCodewords = addErrorCorrectionAndInterleave(dataCodewords, spec)
        return buildAndMaskMatrix(allCodewords, spec)
    }

    private fun encodeDataCodewords(payload: ByteArray, spec: VersionSpec): IntArray {
        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }

        pushBits(0b0100, 4) // Byte mode indicator
        pushBits(payload.size, 8)
        for (b in payload) {
            pushBits(b.toInt() and 0xFF, 8)
        }

        val capacityBits = spec.dataCodewords * 8
        val terminatorBits = minOf(4, capacityBits - bits.size)
        repeat(terminatorBits) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val result = IntArray(spec.dataCodewords)
        var byteIdx = 0
        var i = 0
        while (i < bits.size && byteIdx < result.size) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i + b]
            }
            result[byteIdx++] = v
            i += 8
        }
        var padToggle = true
        while (byteIdx < result.size) {
            result[byteIdx++] = if (padToggle) 0xEC else 0x11
            padToggle = !padToggle
        }
        return result
    }

    private fun addErrorCorrectionAndInterleave(data: IntArray, spec: VersionSpec): IntArray {
        val blockSize = spec.dataCodewords / spec.numBlocks
        val blocks = Array(spec.numBlocks) { b ->
            data.copyOfRange(b * blockSize, (b + 1) * blockSize)
        }
        val ecBlocks = Array(spec.numBlocks) { b ->
            reedSolomonRemainder(blocks[b], spec.ecPerBlock)
        }
        val out = IntArray(spec.totalCodewords)
        var pos = 0
        for (i in 0 until blockSize) {
            for (b in 0 until spec.numBlocks) {
                out[pos++] = blocks[b][i]
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.numBlocks) {
                out[pos++] = ecBlocks[b][i]
            }
        }
        return out
    }

    private fun reedSolomonRemainder(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGeneratorPoly(ecCount)
        val res = IntArray(ecCount)
        for (d in data) {
            val factor = d xor res[0]
            System.arraycopy(res, 1, res, 0, ecCount - 1)
            res[ecCount - 1] = 0
            if (factor != 0) {
                for (i in 0 until ecCount) {
                    res[i] = res[i] xor gfMul(gen[i + 1], factor)
                }
            }
        }
        return res
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            poly = polyMul(poly, intArrayOf(1, GF_EXP[i]))
        }
        return poly
    }

    private fun polyMul(a: IntArray, b: IntArray): IntArray {
        val res = IntArray(a.size + b.size - 1)
        for (i in a.indices) {
            for (j in b.indices) {
                res[i + j] = res[i + j] xor gfMul(a[i], b[j])
            }
        }
        return res
    }

    private fun gfMul(x: Int, y: Int): Int {
        if (x == 0 || y == 0) return 0
        return GF_EXP[GF_LOG[x] + GF_LOG[y]]
    }

    private fun buildAndMaskMatrix(codewords: IntArray, spec: VersionSpec): QrMatrix {
        val n = spec.size
        val base = BooleanArray(n * n)
        val reserved = BooleanArray(n * n)

        fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until n && y in 0 until n) {
                base[y * n + x] = dark
                reserved[y * n + x] = true
            }
        }

        // Finder patterns + 1-module white separator
        fun drawFinder(ox: Int, oy: Int) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val x = ox + dx
                    val y = oy + dy
                    if (x !in 0 until n || y !in 0 until n) continue
                    val inFinder = dx in 0..6 && dy in 0..6
                    val dark = inFinder && (
                        dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                            (dx in 2..4 && dy in 2..4)
                        )
                    setFunction(x, y, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(n - 7, 0)
        drawFinder(0, n - 7)

        // Alignment patterns
        val coords = spec.alignmentCoords
        for (cy in coords) {
            for (cx in coords) {
                if (reserved[cy * n + cx]) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dark = dx == -2 || dx == 2 || dy == -2 || dy == 2 || (dx == 0 && dy == 0)
                        setFunction(cx + dx, cy + dy, dark)
                    }
                }
            }
        }

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            if (!reserved[6 * n + i]) setFunction(i, 6, dark)
            if (!reserved[i * n + 6]) setFunction(6, i, dark)
        }

        // Dark module
        setFunction(8, n - 8, true)

        // Reserve format info strips
        for (i in 0..8) {
            if (i != 6) {
                reserved[8 * n + i] = true
                reserved[i * n + 8] = true
            }
        }
        for (i in 0..7) {
            reserved[8 * n + (n - 1 - i)] = true
            if (i < 7) reserved[(n - 1 - i) * n + 8] = true
        }

        // Place data + EC bits in standard zigzag sweep
        var bitIndex = 0
        val totalBits = codewords.size * 8
        var right = n - 1
        var upward = true
        while (right >= 1) {
            if (right == 6) right--
            for (step in 0 until n) {
                val y = if (upward) n - 1 - step else step
                for (colOffset in 0..1) {
                    val x = right - colOffset
                    if (!reserved[y * n + x]) {
                        val bit = if (bitIndex < totalBits) {
                            val cw = codewords[bitIndex ushr 3]
                            ((cw ushr (7 - (bitIndex and 7))) and 1) == 1
                        } else {
                            false
                        }
                        base[y * n + x] = bit
                        bitIndex++
                    }
                }
            }
            upward = !upward
            right -= 2
        }

        // Choose mask pattern with lowest penalty score
        var bestMask = 0
        var bestScore = Int.MAX_VALUE
        var bestModules = base
        for (mask in 0..7) {
            val candidate = base.clone()
            for (y in 0 until n) {
                for (x in 0 until n) {
                    if (!reserved[y * n + x] && maskBit(mask, x, y)) {
                        candidate[y * n + x] = !candidate[y * n + x]
                    }
                }
            }
            writeFormatBits(candidate, n, mask)
            val score = penaltyScore(candidate, n)
            if (score < bestScore) {
                bestScore = score
                bestMask = mask
                bestModules = candidate
            }
        }
        writeFormatBits(bestModules, n, bestMask)
        return QrMatrix(size = n, modules = bestModules)
    }

    private fun maskBit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> ((y / 2) + (x / 3)) % 2 == 0
        5 -> ((x * y) % 2) + ((x * y) % 3) == 0
        6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
        else -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
    }

    private fun writeFormatBits(modules: BooleanArray, n: Int, mask: Int) {
        // EC level L = 01
        val data = (0b01 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..14) {
            val dark = ((bits ushr i) and 1) == 1
            // Vertical strip (col 8) & horizontal top-right
            if (i < 6) {
                modules[i * n + 8] = dark
            } else if (i < 8) {
                modules[(i + 1) * n + 8] = dark
            } else {
                modules[(n - 15 + i) * n + 8] = dark
            }

            if (i < 8) {
                modules[8 * n + (n - 1 - i)] = dark
            } else if (i < 9) {
                modules[8 * n + 7] = dark
            } else {
                modules[8 * n + (14 - i)] = dark
            }
        }
    }

    private fun penaltyScore(modules: BooleanArray, n: Int): Int {
        var score = 0
        // Horizontal and vertical runs >= 5
        for (y in 0 until n) {
            var runLen = 1
            var prev = modules[y * n]
            for (x in 1 until n) {
                val cur = modules[y * n + x]
                if (cur == prev) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    prev = cur
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        for (x in 0 until n) {
            var runLen = 1
            var prev = modules[x]
            for (y in 1 until n) {
                val cur = modules[y * n + x]
                if (cur == prev) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    prev = cur
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        // 2x2 blocks
        for (y in 0 until n - 1) {
            for (x in 0 until n - 1) {
                val c = modules[y * n + x]
                if (c == modules[y * n + x + 1] &&
                    c == modules[(y + 1) * n + x] &&
                    c == modules[(y + 1) * n + x + 1]
                ) {
                    score += 3
                }
            }
        }
        return score
    }
}
