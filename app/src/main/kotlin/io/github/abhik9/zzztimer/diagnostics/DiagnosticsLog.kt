package io.github.abhik9.zzztimer.diagnostics

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.abhik9.zzztimer.ZzzTimerApp
import io.github.abhik9.zzztimer.core.EventLog
import kotlinx.coroutines.Dispatchers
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
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/**
 * Diagnostics log, only written while diagnostics are enabled in the settings.
 *
 * - Local: kept in the app's no-backup storage, it only leaves the device when the user exports it.
 * - Bounded: rotated into a single previous file once it reaches [MAX_FILE_BYTES].
 * - Cheap when disabled: messages are not even built.
 */
class DiagnosticsLog internal constructor(private val dir: File, private val isEnabled: () -> Boolean) : EventLog {

    companion object {
        private const val TAG = "ZzzTimer"
        private const val MAX_FILE_BYTES = 256 * 1024L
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

    /** Exception messages from players and document providers may contain media names or file paths. */
    fun warn(message: String, error: Throwable? = null) {
        val detail = if (error == null) message else "$message (${error.javaClass.simpleName})"
        Log.w(TAG, detail)
        record { detail }
    }

    /** Records synchronously, e.g. right before the process dies after a crash. */
    fun recordNow(message: () -> String) {
        if (!isEnabled()) return
        append(line(message))
    }

    /** Snapshot in queue order. A slow document provider must never hold the log lock or block crash recording. */
    @Throws(IOException::class)
    suspend fun export(output: OutputStream, header: String) {
        val files = withContext(writerDispatcher) {
            synchronized(lock) {
                listOf(previous, current).filter(File::isFile).map(File::readBytes)
            }
        }
        withContext(Dispatchers.IO) {
            output.write("$header\n--- Log ---\n".toByteArray())
            files.forEach(output::write)
            output.flush()
        }
    }

    /** Queue deletion behind earlier appends so a pending write cannot bring cleared entries back. */
    suspend fun clear(): Boolean = withContext(writerDispatcher) {
        synchronized(lock) {
            // Attempt both files even if one cannot be removed. An absent file is already clear.
            val clearedPrevious = previous.delete() || !previous.exists()
            val clearedCurrent = current.delete() || !current.exists()
            changes.tryEmit(Unit)
            clearedPrevious && clearedCurrent
        }
    }

    private fun line(message: () -> String): String {
        val text = try {
            message()
        } catch (e: RuntimeException) {
            "<message failed: ${e.javaClass.simpleName}>"
        }
        // Use the same clock as timer deadlines. Keep each event on one bounded line.
        val summary = text.take(1024).replace('\n', ' ').replace('\r', ' ')
        return "[${SystemClock.elapsedRealtime()}] $summary"
    }

    private fun append(line: String) {
        synchronized(lock) {
            try {
                dir.mkdirs()
                if (current.length() >= MAX_FILE_BYTES) {
                    // A failed rotation must stop this append, otherwise the file can grow without limit.
                    Files.move(current.toPath(), previous.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                current.appendText(line + "\n")
                changes.tryEmit(Unit)
            } catch (e: IOException) {
                Log.w(TAG, "Diagnostics not recorded (${e.javaClass.simpleName})")
            }
        }
    }
}

/** The diagnostics log of this app. */
val Context.diagnostics: DiagnosticsLog get() = (applicationContext as ZzzTimerApp).diagnosticsLog
