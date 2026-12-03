package com.oriole.app.backend.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.oriole.app.data.AppVersion
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight, thread-safe in-memory + rotating file diagnostic logger (`cacheDir/logs/oriole.log`).
 * Automatically redacts NetEase session cookies (`MUSIC_U` / `__csrf`) and exports timestamped
 * diagnostic bundles for troubleshooting audio playback or NetEase API issues.
 */
object AppLogger {

    private const val MAX_RING_ENTRIES = 500
    private const val MAX_FILE_BYTES = 512L * 1024L
    private const val LOG_DIR_NAME = "logs"
    private const val LOG_FILE_NAME = "oriole.log"

    private val lock = Any()
    private val ringBuffer = ArrayDeque<String>(MAX_RING_ENTRIES)
    private val timeFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val exportNameFormatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val secretRegex = Regex("""(MUSIC_U|__csrf|SESSDATA|bili_jct)=([^;\s,"']+)""", RegexOption.IGNORE_CASE)

    @Volatile
    private var logFile: File? = null

    fun init(context: Context) {
        val dir = File(context.applicationContext.cacheDir, LOG_DIR_NAME).apply { mkdirs() }
        val file = File(dir, LOG_FILE_NAME)
        synchronized(lock) {
            logFile = file
            trimFileIfNeededLocked(file)
        }
        i("App", "Oriole ${AppVersion.NAME} logger initialized (SDK ${Build.VERSION.SDK_INT})")
    }

    fun i(tag: String, message: String) {
        append("I", tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        append("W", tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        append("E", tag, message, throwable)
    }

    fun snapshotLines(): List<String> = synchronized(lock) {
        ringBuffer.toList()
    }

    fun exportLogs(context: Context, settingsSummary: String = ""): Result<String> = runCatching {
        val appCtx = context.applicationContext
        val timestamp = synchronized(lock) { exportNameFormatter.format(Date()) }
        val fileName = "Oriole_log_$timestamp.txt"
        val body = buildExportPayload(settingsSummary)
        val bytes = body.toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appCtx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create Downloads entry")
            try {
                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(bytes)
                } ?: error("Unable to open Downloads output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            "Downloads/$fileName"
        } else {
            val outDir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: appCtx.filesDir
            outDir.mkdirs()
            val outFile = File(outDir, fileName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }
    }

    private fun buildExportPayload(settingsSummary: String): String {
        val sb = StringBuilder()
        sb.appendLine("Oriole Diagnostic Log")
        sb.appendLine("Version: ${AppVersion.NAME}")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        if (settingsSummary.isNotBlank()) {
            sb.appendLine("Settings: ${redactSecrets(settingsSummary)}")
        }
        sb.appendLine("--- Log Entries ---")
        val lines = synchronized(lock) {
            val file = logFile
            val fileLines = if (file != null && file.exists()) {
                runCatching { file.readLines() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            if (fileLines.isNotEmpty()) fileLines else ringBuffer.toList()
        }
        if (lines.isEmpty()) {
            sb.appendLine("(No log entries recorded yet)")
        } else {
            lines.forEach { sb.appendLine(it) }
        }
        return sb.toString()
    }

    private fun append(level: String, tag: String, message: String, throwable: Throwable?) {
        val sanitized = redactSecrets(message)
        val errSuffix = throwable?.let { " | ${it::class.java.simpleName}: ${redactSecrets(it.message.orEmpty())}" }.orEmpty()
        synchronized(lock) {
            val stamp = timeFormatter.format(Date())
            val line = "$stamp [$level/$tag] $sanitized$errSuffix"
            if (ringBuffer.size >= MAX_RING_ENTRIES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(line)
            val file = logFile ?: return
            runCatching {
                file.parentFile?.mkdirs()
                file.appendText(line + "\n")
                trimFileIfNeededLocked(file)
            }
        }
    }

    private fun trimFileIfNeededLocked(file: File) {
        if (!file.exists() || file.length() <= MAX_FILE_BYTES) return
        runCatching {
            val allLines = file.readLines()
            val keep = allLines.takeLast((allLines.size / 2).coerceAtLeast(100))
            file.writeText(keep.joinToString("\n") + "\n")
        }
    }

    internal fun redactSecrets(text: String): String =
        secretRegex.replace(text) { match -> "${match.groupValues[1]}=***REDACTED***" }
}
