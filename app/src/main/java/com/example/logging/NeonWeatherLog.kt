package com.example.logging

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object NeonWeatherLog {

    private const val INTERNAL_FILE_NAME = "neonmix_log.txt"
    private const val PUBLIC_FOLDER_NAME = "NeonMix"
    private const val PUBLIC_FILE_NAME = "neonmix_log.txt"
    private const val PREFS_NAME = "neonmix_weather_log_prefs"
    private const val KEY_MEDIA_URI = "media_store_log_uri"
    private const val MAX_FILE_BYTES = 700_000L
    private const val TRIM_KEEP_BYTES = 450_000L

    private val initialized = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "NeonWeatherLogThread").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var internalLogFile: File? = null

    @Volatile
    private var pendingPublicSync: ScheduledFuture<*>? = null

    private val dateFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        }
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!initialized.compareAndSet(false, true)) return

        val file = File(ctx.filesDir, INTERNAL_FILE_NAME)
        internalLogFile = file

        executor.execute {
            runCatching {
                ensureHeaderLocked(ctx, file)
                appendLineLocked(
                    file,
                    formatLine(
                        category = "SYSTEM",
                        event = "SESSION_START",
                        detail = "app=${BuildConfig.APPLICATION_ID} v=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
                            "android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) " +
                            "device=${Build.MANUFACTURER} ${Build.MODEL}",
                    ),
                )
                syncToPublicDownloadsLocked(ctx, file)
            }
        }

        installCrashLogger()
    }

    fun log(
        category: String,
        event: String,
        detail: String = "",
        error: Throwable? = null,
        flushPublicNow: Boolean = false,
    ) {
        val ctx = appContext ?: return
        val file = internalLogFile ?: File(ctx.filesDir, INTERNAL_FILE_NAME).also { internalLogFile = it }
        val line = formatLine(category, event, detail, error)

        executor.execute {
            runCatching {
                ensureHeaderLocked(ctx, file)
                appendLineLocked(file, line)
                if (flushPublicNow || category == "ERROR" || category == "DIAG" || category == "CRASH") {
                    pendingPublicSync?.cancel(false)
                    pendingPublicSync = null
                    syncToPublicDownloadsLocked(ctx, file)
                } else {
                    schedulePublicSyncLocked(ctx, file)
                }
            }
        }
    }

    fun flushNow() {
        val ctx = appContext ?: return
        val file = internalLogFile ?: return
        executor.execute {
            runCatching {
                pendingPublicSync?.cancel(false)
                pendingPublicSync = null
                syncToPublicDownloadsLocked(ctx, file)
            }
        }
    }

    fun publicRelativePathLabel(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Download/$PUBLIC_FOLDER_NAME/$PUBLIC_FILE_NAME"
        } else {
            val ext = appContext?.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (ext != null) {
                "${ext.absolutePath}/$PUBLIC_FOLDER_NAME/$PUBLIC_FILE_NAME"
            } else {
                "Download/$PUBLIC_FOLDER_NAME/$PUBLIC_FILE_NAME"
            }
        }
    }

    fun getShareableLogUri(): Uri? {
        val ctx = appContext ?: return null
        val savedUriString = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MEDIA_URI, null)
        return savedUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val ctx = appContext
                val file = internalLogFile
                if (ctx != null && file != null) {
                    val line = formatLine(
                        category = "CRASH",
                        event = "UNCAUGHT_EXCEPTION",
                        detail = "thread=${thread.name}",
                        error = throwable,
                    )
                    appendLineLocked(file, line)
                    syncToPublicDownloadsLocked(ctx, file)
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun schedulePublicSyncLocked(ctx: Context, file: File) {
        if (pendingPublicSync != null) return
        pendingPublicSync = executor.schedule(
            {
                pendingPublicSync = null
                runCatching { syncToPublicDownloadsLocked(ctx, file) }
            },
            650L,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun formatLine(
        category: String,
        event: String,
        detail: String,
        error: Throwable? = null,
    ): String {
        val ts = dateFormatter.get()?.format(Date()) ?: System.currentTimeMillis().toString()
        val cleanDetail = detail.replace('\n', ' ').replace('\r', ' ').trim()
        return buildString {
            append('[').append(ts).append("] ")
            append('[').append(category).append('/').append(event).append(']')
            if (cleanDetail.isNotEmpty()) {
                append(' ').append(cleanDetail)
            }
            if (error != null) {
                append(" | ERR=").append(error.javaClass.name)
                error.message?.takeIf { it.isNotBlank() }?.let { msg ->
                    append(": ").append(msg.replace('\n', ' '))
                }
                error.cause?.let { cause ->
                    append(" | CAUSE=").append(cause.javaClass.simpleName)
                    cause.message?.takeIf { it.isNotBlank() }?.let { cMsg ->
                        append(": ").append(cMsg.replace('\n', ' '))
                    }
                }
            }
        }
    }

    private fun ensureHeaderLocked(ctx: Context, file: File) {
        if (file.exists() && file.length() > 0L) return
        file.parentFile?.mkdirs()
        val header = buildString {
            appendLine("======================================================================")
            appendLine("  NEONMIX WEATHER-MAP DIAGNOSTIC LOG (.TXT)")
            appendLine("  App: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME}")
            appendLine("  Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("  Log Target: ${publicRelativePathLabel()}")
            appendLine("======================================================================")
        }
        file.writeText(header, Charsets.UTF_8)
    }

    private fun appendLineLocked(file: File, line: String) {
        if (file.exists() && file.length() > MAX_FILE_BYTES) {
            val allBytes = runCatching { file.readBytes() }.getOrNull()
            if (allBytes != null && allBytes.size > TRIM_KEEP_BYTES) {
                val tailStart = allBytes.size - TRIM_KEEP_BYTES.toInt()
                val rawTail = String(allBytes, tailStart, allBytes.size - tailStart, Charsets.UTF_8)
                val firstNewline = rawTail.indexOf('\n').let { if (it >= 0) it + 1 else 0 }
                val trimmed = "--- [LOG RUOTATO AUTOMATICAMENTE] ---\n" + rawTail.substring(firstNewline)
                file.writeText(trimmed, Charsets.UTF_8)
            }
        }
        file.appendText(line + "\n", Charsets.UTF_8)
    }

    private fun syncToPublicDownloadsLocked(ctx: Context, sourceFile: File) {
        if (!sourceFile.exists()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            syncViaMediaStoreQ(ctx, sourceFile)
        } else {
            val targetDir = File(
                ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir,
                PUBLIC_FOLDER_NAME,
            )
            if (!targetDir.exists()) targetDir.mkdirs()
            val targetFile = File(targetDir, PUBLIC_FILE_NAME)
            sourceFile.copyTo(targetFile, overwrite = true)
        }
    }

    private fun syncViaMediaStoreQ(ctx: Context, sourceFile: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = ctx.contentResolver
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$PUBLIC_FOLDER_NAME"

        var targetUri = prefs.getString(KEY_MEDIA_URI, null)?.let { saved ->
            runCatching { Uri.parse(saved) }.getOrNull()
        }

        if (targetUri != null && writeBytesToUri(ctx, targetUri, sourceFile)) {
            return
        }

        // Look up existing MediaStore file owned by this app
        targetUri = findExistingMediaStoreLogUri(ctx, relativePath)
        if (targetUri != null && writeBytesToUri(ctx, targetUri, sourceFile)) {
            prefs.edit().putString(KEY_MEDIA_URI, targetUri.toString()).apply()
            return
        }

        // Create fresh file in Download/NeonMix/neonmix_log.txt
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, PUBLIC_FILE_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val insertedUri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return

        val written = writeBytesToUri(ctx, insertedUri, sourceFile)
        runCatching {
            val doneValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(insertedUri, doneValues, null, null)
        }
        if (written) {
            prefs.edit().putString(KEY_MEDIA_URI, insertedUri.toString()).apply()
        }
    }

    private fun findExistingMediaStoreLogUri(ctx: Context, relativePath: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf(PUBLIC_FILE_NAME, "$relativePath%")

        return runCatching {
            ctx.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun writeBytesToUri(ctx: Context, uri: Uri, sourceFile: File): Boolean {
        return runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
                true
            } ?: false
        }.getOrElse { false }
    }
}
