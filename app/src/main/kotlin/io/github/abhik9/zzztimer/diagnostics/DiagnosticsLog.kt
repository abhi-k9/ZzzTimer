package io.github.abhik9.zzztimer.diagnostics

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.abhik9.zzztimer.core.EventLog
import io.github.abhik9.zzztimer.settings.SettingsStore
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors

/**
 * Diagnostics log, only written while diagnostics are enabled in the settings.
 *
 * - Local: kept in the app's no-backup storage, it only leaves the device when the user exports it.
 * - Bounded: rotated into a single previous file once it reaches [MAX_FILE_BYTES].
 * - Cheap when disabled: messages are not even built.
 */
class DiagnosticsLog private constructor(private val dir: File, private val isEnabled: () -> Boolean) : EventLog {

    companion object {
        private const val TAG = "ZzzTimer"
        private const val MAX_FILE_BYTES = 256 * 1024L

        @Volatile
        private var instance: DiagnosticsLog? = null

        /** Process-wide instance: every component of the app appends to the same log. */
        fun get(context: Context): DiagnosticsLog = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                val settings = SettingsStore.from(app)
                DiagnosticsLog(File(app.noBackupFilesDir, "diagnostics")) { settings.diagnosticsEnabled }
            }.also { instance = it }
        }
    }

    private val current = File(dir, "diagnostics.log")
    private val previous = File(dir, "diagnostics.1.log")

    // Crash logging writes on the crashing thread, so it must share the file lock with the queued writer and exports.
    private val lock = Any()

    /** Writes never block the caller (often the main thread), and stay in order. */
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "diagnostics").apply { isDaemon = true } }

    private val writerDispatcher = writer.asCoroutineDispatcher()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Read existing files on subscription, then only when their contents change. Collect on an I/O dispatcher. */
    val sizes = changes.onSubscription { emit(Unit) }.conflate().map {
        synchronized(lock) { current.length() + previous.length() }
    }

    override fun record(message: () -> String) {
        if (!isEnabled()) return
        val line = line(message)
        writer.execute { append(line) }
    }

    /** Reports a problem to Logcat, and records it when diagnostics are enabled. */
    fun warn(message: String, error: Throwable? = null) {
        Log.w(TAG, message, error)
        record { if (error == null) message else "$message: $error" }
    }

    /** Records synchronously, e.g. right before the process dies after a crash. */
    fun recordNow(message: () -> String) {
        if (!isEnabled()) return
        append(line(message))
    }

    /** Writes [header] then the whole log, oldest entries first. */
    @Throws(IOException::class)
    suspend fun export(output: OutputStream, header: String) = withContext(writerDispatcher) {
        synchronized(lock) {
            output.write("$header\n--- Log ---\n".toByteArray())
            for (file in listOf(previous, current)) if (file.isFile) file.inputStream().use { it.copyTo(output) }
            output.flush()
        }
    }

    /** Queue deletion behind earlier appends so a pending write cannot bring cleared entries back. */
    suspend fun clear() = withContext(writerDispatcher) {
        synchronized(lock) {
            previous.delete()
            current.delete()
            changes.tryEmit(Unit)
        }
    }

    private fun line(message: () -> String): String {
        val text = try {
            message()
        } catch (e: RuntimeException) {
            "<message failed: $e>"
        }
        // Wall clock for humans, elapsedRealtime to compare with timer deadlines.
        val now = OffsetDateTime.now().truncatedTo(ChronoUnit.MILLIS)
        return "$now [${SystemClock.elapsedRealtime()}] [${Thread.currentThread().name}] $text"
    }

    private fun append(line: String) {
        synchronized(lock) {
            try {
                dir.mkdirs()
                if (current.length() >= MAX_FILE_BYTES) {
                    previous.delete()
                    current.renameTo(previous)
                }
                current.appendText(line + "\n")
                changes.tryEmit(Unit)
            } catch (e: IOException) {
                Log.w(TAG, "Diagnostics not recorded", e)
            }
        }
    }
}

/** The diagnostics log of this app. */
val Context.diagnostics: DiagnosticsLog get() = DiagnosticsLog.get(this)
