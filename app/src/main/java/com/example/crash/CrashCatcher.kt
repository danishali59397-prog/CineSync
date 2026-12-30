package com.example.crash

import android.app.Application
import android.content.Intent
import android.os.Process
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

/**
 * Global uncaught exception handler that routes crashes to an isolated CrashActivity
 * showing the exact stack trace with Copy Error and Restart actions.
 */
object CrashCatcher {
  const val EXTRA_TRACE = "extra_crash_trace"
  private var installed = false

  fun install(app: Application) {
    if (installed) return
    installed = true
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      try {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val trace = buildString {
          append("Thread: ").append(thread.name).append('\n')
          append("Message: ").append(throwable.message ?: "No message").append("\n\n")
          append(sw.toString())
        }.take(16_000)

        val intent = Intent(app, CrashActivity::class.java).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
          putExtra(EXTRA_TRACE, trace)
        }
        app.startActivity(intent)
        Process.killProcess(Process.myPid())
        exitProcess(10)
      } catch (_: Throwable) {
        previous?.uncaughtException(thread, throwable)
      }
    }
  }
}
