package dev.margbug.myhongguo.data

import android.content.Context
import android.os.Build
import dev.margbug.myhongguo.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Captures uncaught JVM exceptions and surfaces Go native crash logs (written by
 * libhgbridge.so via debug.SetCrashOutput) so real-device crashes can be inspected
 * right from Settings without requiring adb.
 */
object CrashReporter {
    private const val JVM_CRASH_FILE = "last_crash.txt"
    private const val GO_CRASH_SUBPATH = "MyHongguo/crash.log"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                val pw = PrintWriter(sw)
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                pw.println("MuYbaby Android ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                pw.println("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                pw.println("Time: $ts · Thread: ${thread.name}")
                pw.println()
                throwable.printStackTrace(pw)
                pw.flush()
                File(appCtx.filesDir, JVM_CRASH_FILE).writeText(sw.toString(), Charsets.UTF_8)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLatestCrash(context: Context): String? {
        val parts = mutableListOf<String>()
        val jvmFile = File(context.filesDir, JVM_CRASH_FILE)
        if (jvmFile.exists()) {
            val text = runCatching { jvmFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (text.isNotEmpty()) parts.add(text)
        }
        val goFile = File(context.filesDir, GO_CRASH_SUBPATH)
        if (goFile.exists()) {
            val text = runCatching { goFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (text.isNotEmpty()) parts.add("Go Bridge Crash:\n$text")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n\n---\n\n")
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, JVM_CRASH_FILE).delete() }
        runCatching { File(context.filesDir, GO_CRASH_SUBPATH).delete() }
    }
}
