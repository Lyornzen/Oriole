package com.oriole.app.ui.theme

import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Extracted ambient color palette derived from album cover artwork for BetterLyrics-style fills.
 */
@Immutable
data class CoverExtractedColors(
    val primary: Color,
    val secondary: Color,
    val accent: Color
)

/**
 * Zero-dependency cover color extractor inspired by BetterLyrics:
 * samples a 20x20 pixel grid, scores dominant vibrant hue buckets, clamps lightness/saturation
 * for clean legibility in both Light and Dark themes, and memoizes results in an [LruCache].
 */
object CoverColorExtractor {

    private val cache = LruCache<String, CoverExtractedColors>(32)

    private val fallbackHues = floatArrayOf(
        10f,   // Warm Coral
        215f,  // Mist Blue
        155f,  // Sage
        270f,  // Lavender
        32f,   // Amber
        340f,  // Rose
        188f,  // Cyan Slate
        240f   // Indigo
    )

    fun extract(
        bitmap: ImageBitmap?,
        cacheKey: String?,
        fallbackIndex: Int,
        isDark: Boolean
    ): CoverExtractedColors {
        val fullKey = if (!cacheKey.isNullOrBlank()) "${cacheKey}_${if (isDark) "d" else "l"}" else null
        if (fullKey != null) {
            cache.get(fullKey)?.let { return it }
        }

        val extracted = if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
            extractFromBitmap(bitmap, isDark)
        } else {
            fallbackColors(fallbackIndex, isDark)
        }

        if (fullKey != null && bitmap != null) {
            cache.put(fullKey, extracted)
        }
        return extracted
    }

    private fun extractFromBitmap(bitmap: ImageBitmap, isDark: Boolean): CoverExtractedColors {
        return runCatching {
            val androidBmp = bitmap.asAndroidBitmap()
            val w = androidBmp.width
            val h = androidBmp.height
            if (w <= 0 || h <= 0) return fallbackColors(0, isDark)

            val bucketScores = FloatArray(15)
            val bucketR = FloatArray(15)
            val bucketG = FloatArray(15)
            val bucketB = FloatArray(15)

            val steps = 20
            val hsv = FloatArray(3)
            for (gx in 0 until steps) {
                val px = ((gx + 0.5f) / steps * w).toInt().coerceIn(0, w - 1)
                for (gy in 0 until steps) {
                    val py = ((gy + 0.5f) / steps * h).toInt().coerceIn(0, h - 1)
                    val pixel = androidBmp.getPixel(px, py)
                    val a = (pixel ushr 24) and 0xFF
                    if (a < 64) continue

                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val hue = hsv[0]
                    val sat = hsv[1]
                    val value = hsv[2]
                    if (value < 0.08f) continue

                    val bucket = ((hue / 24f).toInt()).coerceIn(0, 14)
                    val vibrancyWeight = (0.35f + sat * 1.8f) * (1f - abs(value - 0.55f) * 0.5f)
                    val r = ((pixel ushr 16) and 0xFF) / 255f
                    val g = ((pixel ushr 8) and 0xFF) / 255f
                    val b = (pixel and 0xFF) / 255f

                    bucketScores[bucket] += vibrancyWeight
                    bucketR[bucket] += r * vibrancyWeight
                    bucketG[bucket] += g * vibrancyWeight
                    bucketB[bucket] += b * vibrancyWeight
                }
            }

            var topBucket = -1
            var secondBucket = -1
            var topScore = 0f
            var secondScore = 0f
            for (b in 0 until 15) {
                val s = bucketScores[b]
                if (s > topScore) {
                    secondBucket = topBucket
                    secondScore = topScore
                    topBucket = b
                    topScore = s
                } else if (s > secondScore && abs(b - topBucket) >= 2) {
                    secondBucket = b
                    secondScore = s
                }
            }

            if (topBucket < 0 || topScore <= 0.01f) {
                return fallbackColors(0, isDark)
            }

            val rawPrimary = Color(
                red = (bucketR[topBucket] / topScore).coerceIn(0f, 1f),
                green = (bucketG[topBucket] / topScore).coerceIn(0f, 1f),
                blue = (bucketB[topBucket] / topScore).coerceIn(0f, 1f)
            )
            val rawSecondary = if (secondBucket >= 0 && secondScore > 0.01f) {
                Color(
                    red = (bucketR[secondBucket] / secondScore).coerceIn(0f, 1f),
                    green = (bucketG[secondBucket] / secondScore).coerceIn(0f, 1f),
                    blue = (bucketB[secondBucket] / secondScore).coerceIn(0f, 1f)
                )
            } else {
                shiftHue(rawPrimary, 36f)
            }

            CoverExtractedColors(
                primary = clampForTheme(rawPrimary, isDark = isDark, isAccent = false),
                secondary = clampForTheme(rawSecondary, isDark = isDark, isAccent = false),
                accent = clampForTheme(rawPrimary, isDark = isDark, isAccent = true)
            )
        }.getOrElse { fallbackColors(0, isDark) }
    }

    private fun fallbackColors(index: Int, isDark: Boolean): CoverExtractedColors {
        val safeIdx = ((index % fallbackHues.size) + fallbackHues.size) % fallbackHues.size
        val hue = fallbackHues[safeIdx]
        val base = hslColor(hue, 0.52f, if (isDark) 0.24f else 0.90f)
        val sec = hslColor((hue + 34f) % 360f, 0.45f, if (isDark) 0.19f else 0.93f)
        val acc = hslColor(hue, 0.68f, if (isDark) 0.62f else 0.48f)
        return CoverExtractedColors(primary = base, secondary = sec, accent = acc)
    }

    private fun clampForTheme(color: Color, isDark: Boolean, isAccent: Boolean): Color {
        val hsl = FloatArray(3)
        rgbToHsl(color.red, color.green, color.blue, hsl)
        val hue = hsl[0]
        val sat = if (isAccent) {
            hsl[1].coerceIn(0.42f, 0.78f)
        } else {
            hsl[1].coerceIn(0.22f, if (isDark) 0.56f else 0.48f)
        }
        val light = when {
            isAccent && isDark -> hsl[2].coerceIn(0.54f, 0.72f)
            isAccent && !isDark -> hsl[2].coerceIn(0.38f, 0.55f)
            isDark -> hsl[2].coerceIn(0.16f, 0.28f)
            else -> hsl[2].coerceIn(0.84f, 0.94f)
        }
        return hslColor(hue, sat, light)
    }

    private fun shiftHue(color: Color, deltaDeg: Float): Color {
        val hsl = FloatArray(3)
        rgbToHsl(color.red, color.green, color.blue, hsl)
        return hslColor((hsl[0] + deltaDeg) % 360f, hsl[1], hsl[2])
    }

    private fun hslColor(hue: Float, sat: Float, light: Float): Color {
        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs(((hue / 60f) % 2f) - 1f))
        val m = light - c / 2f
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f)
        )
    }

    private fun rgbToHsl(r: Float, g: Float, b: Float, out: FloatArray) {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        out[0] = if (h < 0f) h + 360f else h
        out[1] = s.coerceIn(0f, 1f)
        out[2] = l.coerceIn(0f, 1f)
    }
}
