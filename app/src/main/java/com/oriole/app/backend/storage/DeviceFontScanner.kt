package com.oriole.app.backend.storage

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.SystemFonts
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Installed system/device font family discovered on the device.
 */
@Immutable
data class DeviceFontInfo(
    val name: String,
    val path: String
)

/**
 * Discovers installed system/ROM `.ttf` and `.otf` font families without external dependencies
 * and caches loaded Compose [FontFamily] objects for instant global typography switching.
 */
object DeviceFontScanner {

    private val fontDirs = listOf(
        "/system/fonts",
        "/product/fonts",
        "/system_ext/fonts",
        "/vendor/fonts"
    )

    private val excludedKeywords = listOf(
        "emoji",
        "clock",
        "symbol",
        "fallback",
        "math",
        "lastresort",
        "notocoloremoji",
        "androidclock"
    )

    private val weightVariantSuffixRegex = Regex(
        """[-_ ](Regular|Bold|Italic|BoldItalic|Medium|Light|Thin|Black|SemiBold|ExtraBold|ExtraLight|Condensed|Book|Roman|Heavy|Oblique|Variable)$""",
        RegexOption.IGNORE_CASE
    )

    private val fontCache = ConcurrentHashMap<String, FontFamily>()

    fun scanInstalledFonts(context: Context): List<DeviceFontInfo> {
        val candidates = ArrayList<File>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                SystemFonts.getAvailableFonts().forEach { font ->
                    font.file?.takeIf { it.exists() && it.isFile }?.let { candidates.add(it) }
                }
            }
        }
        fontDirs.forEach { dirPath ->
            val dir = File(dirPath)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        val lower = file.name.lowercase(Locale.US)
                        if (lower.endsWith(".ttf") || lower.endsWith(".otf")) {
                            candidates.add(file)
                        }
                    }
                }
            }
        }

        val grouped = LinkedHashMap<String, File>()
        for (file in candidates) {
            val baseName = file.nameWithoutExtension
            val lower = baseName.lowercase(Locale.US)
            if (excludedKeywords.any { it in lower }) continue

            val familyName = normalizeFamilyName(baseName)
            if (familyName.isBlank()) continue

            val existing = grouped[familyName]
            if (existing == null || scoreCandidate(file, existing) > 0) {
                grouped[familyName] = file
            }
        }

        val sorted = grouped.entries
            .map { (name, file) -> DeviceFontInfo(name = name, path = file.absolutePath) }
            .sortedBy { it.name.lowercase(Locale.US) }

        return listOf(DeviceFontInfo(name = "System Default", path = "")) + sorted
    }

    fun loadFontFamily(path: String): FontFamily {
        if (path.isBlank()) return FontFamily.Default
        return fontCache.getOrPut(path) {
            runCatching {
                val file = File(path)
                if (!file.exists() || !file.isFile) return@runCatching FontFamily.Default
                FontFamily(Typeface.createFromFile(file))
            }.getOrDefault(FontFamily.Default)
        }
    }

    private fun normalizeFamilyName(raw: String): String {
        var cleaned = raw.trim()
        repeat(3) {
            val next = weightVariantSuffixRegex.replace(cleaned, "").trim()
            if (next == cleaned) return@repeat
            cleaned = next
        }
        cleaned = cleaned
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned
    }

    private fun scoreCandidate(incoming: File, current: File): Int {
        val inName = incoming.nameWithoutExtension.lowercase(Locale.US)
        val curName = current.nameWithoutExtension.lowercase(Locale.US)
        val inIsRegular = inName.endsWith("regular") || !weightVariantSuffixRegex.containsMatchIn(incoming.nameWithoutExtension)
        val curIsRegular = curName.endsWith("regular") || !weightVariantSuffixRegex.containsMatchIn(current.nameWithoutExtension)
        if (inIsRegular && !curIsRegular) return 1
        if (!inIsRegular && curIsRegular) return -1
        return curName.length - inName.length
    }
}
