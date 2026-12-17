package com.king.buddy

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime

/**
 * Catches any crash, writes the full error to a small file, and lets Android close the app
 * as usual. The next time you open the app it shows the report (CrashActivity) instead of
 * crashing again, with Copy and Share buttons, so a crash can be fixed without a PC or adb.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val MAX_BYTES = 64_000L

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(app, thread.name, error)
            previous?.uncaughtException(thread, error)
        }
    }

    /** Appends one crash. The first one matters most, so later ones stop once the file is full. */
    fun record(ctx: Context, thread: String, error: Throwable) {
        runCatching {
            val f = file(ctx)
            if (f.length() > MAX_BYTES) return
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            val version = runCatching {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            }.getOrNull() ?: "?"
            f.appendText(
                buildString {
                    appendLine("=== Pixel Buddy $version crashed at ${LocalDateTime.now().withNano(0)} ===")
                    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Thread: $thread")
                    appendLine(trace)
                },
            )
        }
    }

    fun has(ctx: Context): Boolean = file(ctx).let { it.isFile && it.length() > 0 }

    fun read(ctx: Context): String = runCatching { file(ctx).readText() }.getOrDefault("")

    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}
