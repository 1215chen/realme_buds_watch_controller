package com.cyhao.realmebuds.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.cyhao.realmebuds.AppInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量诊断日志缓冲器：记录本应用的 BLE/扫描/ANC 关键帧到内存环形缓冲，
 * 供用户在「设置 -> 导出诊断日志」时写入纯文本 `.txt` 文件并调起系统分享（无需存储权限）。
 */
internal object DiagLog {

    private const val MAX_LINES = 800
    private const val FILE_NAME = "buds-diag-log.txt"

    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    sealed class ExportResult {
        data class Shared(val lineCount: Int, val downloadsName: String?) : ExportResult()
        data class SavedOnly(val lineCount: Int, val path: String) : ExportResult()
        data object Failed : ExportResult()
    }

    fun d(tag: String, message: String) {
        Log.d(tag, message)
        append("D", tag, message)
    }

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        append("I", tag, message)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
        val suffix = if (error != null) " (${error.javaClass.simpleName}: ${error.message})" else ""
        append("W", tag, message + suffix)
    }

    /**
     * 导出诊断日志为 `buds-diag-log.txt`，尝试：
     * 1. 写入应用专属目录（用于 FileProvider 分享）；
     * 2. 在 Android 10+ 同步保存到公共 `Download/buds-diag-log.txt`（免权限，文件管理器可直接打开）；
     * 3. 调起系统分享面板（`ACTION_SEND` + `FileProvider`）；若手表无分享目标则复制文本到剪贴板。
     */
    fun exportAndShare(context: Context): ExportResult {
        val snapshot = synchronized(lock) { lines.toList() }
        val text = buildExportText(snapshot)

        val file = writeToAppDir(context, text) ?: return ExportResult.Failed
        val downloadsName = writeToDownloads(context, text)

        return if (launchShareChooser(context, file)) {
            ExportResult.Shared(snapshot.size, downloadsName)
        } else {
            copyToClipboard(context, text)
            val path = if (downloadsName != null) "Download/$downloadsName" else file.name
            ExportResult.SavedOnly(snapshot.size, path)
        }
    }

    private fun buildExportText(snapshot: List<String>): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("=== Buds Wear Controller Diag Log ===")
            appendLine("app=${AppInfo.VERSION} device=${Build.MODEL} sdk=${Build.VERSION.SDK_INT}")
            appendLine("exported=$timestamp lines=${snapshot.size}")
            appendLine("=====================================")
            snapshot.forEach { appendLine(it) }
        }
    }

    private fun writeToAppDir(context: Context, text: String): File? = try {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, FILE_NAME)
        file.writeText(text, Charsets.UTF_8)
        file
    } catch (e: Exception) {
        Log.w("DiagLog", "writeToAppDir failed", e)
        null
    }

    private fun writeToDownloads(context: Context, text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            val displayName = "buds-diag-$stamp.txt"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            displayName
        } catch (e: Exception) {
            Log.w("DiagLog", "writeToDownloads failed", e)
            null
        }
    }

    private fun launchShareChooser(context: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, FILE_NAME)
            clipData = ClipData.newUri(context.contentResolver, FILE_NAME, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, FILE_NAME).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("DiagLog", "no share target available", e)
        false
    } catch (e: Exception) {
        Log.w("DiagLog", "share failed", e)
        false
    }

    private fun copyToClipboard(context: Context, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(FILE_NAME, text))
        } catch (e: Exception) {
            Log.w("DiagLog", "clipboard copy failed", e)
        }
    }

    private fun append(level: String, tag: String, message: String) {
        val stamp = synchronized(lock) { timeFormat.format(Date()) }
        val line = "$stamp $level/$tag: $message"
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(line)
        }
    }
}
