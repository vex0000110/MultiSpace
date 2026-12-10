package com.vex.multispace.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One thing that happened, as the app saw it. */
data class LogEntry(
  val time: String,
  val tag: String,
  val detail: String,
) {
  fun line(): String = "$time  $tag  $detail"
}

/**
 * A small, bounded record of what the app did and what failed, kept on disk so the user can read
 * it and copy it. It never stores anything secret: no passwords, no message contents.
 */
class DiagnosticLog(
  private val file: File,
) {
  constructor(context: Context) : this(File(context.filesDir, "diagnostics.log"))

  private val lock = Any()
  private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

  fun record(
    tag: String,
    detail: String,
  ) {
    // One entry is one line. A crash handler writes a stack trace through here, and a detail that
    // carries newlines would otherwise read back as several entries with no time or tag.
    val entry =
      LogEntry(
        time = stamp.format(Date()),
        tag = tag,
        detail = detail.replace("\r", "").replace("\n", " | "),
      )
    synchronized(lock) {
      try {
        file.appendText(entry.line() + "\n")
        trimIfNeeded()
      } catch (_: RuntimeException) {
        // A log that cannot be written must never break the app.
      }
    }
  }

  fun entries(): List<LogEntry> =
    synchronized(lock) {
      try {
        if (!file.exists()) return emptyList()
        file
          .readLines()
          .filter { it.isNotBlank() }
          .mapNotNull { line ->
            val parts = line.split("  ", limit = 3)
            if (parts.size < 3) {
              LogEntry(time = "", tag = "log", detail = line)
            } else {
              LogEntry(time = parts[0], tag = parts[1], detail = parts[2])
            }
          }.takeLast(MAX_ENTRIES)
          .reversed()
      } catch (_: RuntimeException) {
        emptyList()
      }
    }

  fun asText(): String = entries().joinToString("\n") { it.line() }

  fun clear() {
    synchronized(lock) {
      try {
        if (file.exists()) file.writeText("")
      } catch (_: RuntimeException) {
      }
    }
  }

  private fun trimIfNeeded() {
    if (file.length() <= MAX_BYTES) return
    val kept = file.readLines().takeLast(MAX_ENTRIES)
    file.writeText(kept.joinToString("\n", postfix = "\n"))
  }

  companion object {
    const val MAX_ENTRIES = 200
    const val MAX_BYTES = 64 * 1024
  }
}
