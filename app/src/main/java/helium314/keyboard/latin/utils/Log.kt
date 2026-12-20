package helium314.keyboard.latin.utils

import android.os.Build
import java.io.File
import java.time.LocalDateTime
import java.util.Date

/**
 * Logger that does the android logging, but also allows reading the log in the app.
 * It's only a little slower than the android logger, but since both are used we end up at
 * half performance (still fast enough to not be noticeable, unless spamming thousands of log lines)
 */
object Log {
    @JvmStatic
    fun wtf(tag: String?, message: String) {
        log(LogLine('F', tag, message))
        android.util.Log.wtf(tag, message)
    }

    @JvmStatic
    fun e(tag: String?, message: String, e: Throwable?) {
        log(LogLine('E', tag, "$message\n${e?.stackTraceToString()}"))
        android.util.Log.e(tag, message, e)
    }

    @JvmStatic
    fun e(tag: String?, message: String) {
        log(LogLine('E', tag, message))
        android.util.Log.e(tag, message)
    }

    @JvmStatic
    fun w(tag: String?, message: String, e: Throwable?) {
        log(LogLine('W', tag, "$message\n${e?.stackTraceToString()}"))
        android.util.Log.w(tag, message, e)
    }

    @JvmStatic
    fun w(tag: String?, message: String) {
        log(LogLine('W', tag, message))
        android.util.Log.w(tag, message)
    }

    @JvmStatic
    fun i(tag: String?, message: String, e: Throwable?) {
        log(LogLine('I', tag, "$message\n${e?.stackTraceToString()}"))
        android.util.Log.i(tag, message, e)
    }

    @JvmStatic
    fun i(tag: String?, message: String) {
        log(LogLine('I', tag, message))
        android.util.Log.i(tag, message)
    }

    @JvmStatic
    fun d(tag: String?, message: String, e: Throwable?) {
        log(LogLine('D', tag, "$message\n${e?.stackTraceToString()}"))
        android.util.Log.d(tag, message, e)
    }

    @JvmStatic
    fun d(tag: String?, message: String) {
        log(LogLine('D', tag, message))
        android.util.Log.d(tag, message)
    }

    @JvmStatic
    fun v(tag: String?, message: String) {
        log(LogLine('V', tag, message))
        android.util.Log.v(tag, message)
    }

    private fun log(line: LogLine) {
        synchronized(logLines) {
            if (logLines.size > 12000) // clear oldest entries if list gets too long
                logLines.subList(0, 2000).clear()
            logLines.add(line)
        }
        when (line.level) {
            'F', 'E', 'W' -> appendToPersistentLog(line)
        }
    }

    private val logLines: MutableList<LogLine> = ArrayList(2000)

    /** returns a copy of [logLines] */
    fun getLog(maxLines: Int = logLines.size) = synchronized(logLines) { logLines.takeLast(maxLines) }

    /**
     * Warnings and errors are also appended to a file, so a failure that does not crash the app is still
     * readable after the process is gone. [getPersistentLogFiles] hands those files to the export in settings.
     * Anything that goes wrong here is ignored: logging must never break the keyboard.
     */
    private fun appendToPersistentLog(line: LogLine) {
        val file = File(persistentLogDir ?: return, LOG_FILE_NAME)
        try {
            if (file.length() > MAX_LOG_BYTES) {
                val rotated = File(file.parentFile, ROTATED_LOG_FILE_NAME)
                rotated.delete()
                file.renameTo(rotated)
            }
            file.appendText(line.toString() + "\n")
        } catch (_: Throwable) { }
    }

    /** The persistent log files, newest first. Empty when nothing was logged yet or the log dir is unreachable. */
    fun getPersistentLogFiles(): List<File> {
        val dir = persistentLogDir ?: return emptyList()
        return listOf(File(dir, LOG_FILE_NAME), File(dir, ROTATED_LOG_FILE_NAME)).filter { it.isFile }
    }

    /**
     * Points the persistent log at [filesDir]/[LOG_DIR]. Called from [helium314.keyboard.latin.App] on startup,
     * so warnings and errors logged before that only reach the in-memory buffer.
     */
    fun initPersistentLog(filesDir: File) {
        val dir = File(filesDir, LOG_DIR)
        if (!dir.isDirectory && !dir.mkdirs()) return
        persistentLogDir = dir
    }

    private var persistentLogDir: File? = null

    private const val LOG_DIR = "logs"
    private const val LOG_FILE_NAME = "errors.log"
    private const val ROTATED_LOG_FILE_NAME = "errors.log.1"
    private const val MAX_LOG_BYTES = 256L * 1024
}

data class LogLine(val level: Char, val tag: String?, val message: String) {

    // time can be Date or LocalDateTime, doesn't matter because but it's used for toString only
    private val time = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        LocalDateTime.now()
    } else {
        Date(System.currentTimeMillis())
    }

    override fun toString(): String = // should look like a normal android log line, at least for api26+
        "${time.toString().replace('T', ' ')} $level $tag: $message"
}
