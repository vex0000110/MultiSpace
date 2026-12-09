package com.example.multispace.data.android

import android.os.Build
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.model.DiagnosticsSnapshot
import com.example.multispace.domain.model.SecurityStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AndroidDiagnosticsGateway(
  private val securityInspector: AndroidSecurityInspector,
) : DiagnosticsGateway {

  private val events = ArrayDeque<String>(MAX_EVENTS)
  private val lock = Any()

  override fun recordEvent(eventCode: String) {
    // Hard Rule 6: never log package names; store sanitized event codes with timestamp only.
    val sanitized = eventCode.replace(Regex("[^A-Z0-9_]+"), "_").take(48)
    val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    synchronized(lock) {
      if (events.size >= MAX_EVENTS) {
        events.removeFirst()
      }
      events.addLast("$stamp  $sanitized")
    }
  }

  override fun getSnapshot(
    profileStateSummary: String,
    securityStatus: SecurityStatus,
  ): DiagnosticsSnapshot {
    val list = synchronized(lock) { events.toList().reversed() }
    val secSummary =
      if (securityStatus.isIntegrityValid) {
        "OK"
      } else {
        securityStatus.warningCode ?: "WARNING"
      }
    return DiagnosticsSnapshot(
      androidRelease = Build.VERSION.RELEASE ?: "unknown",
      sdkInt = Build.VERSION.SDK_INT,
      manufacturer = Build.MANUFACTURER ?: "unknown",
      model = Build.MODEL ?: "unknown",
      profileStateSummary = profileStateSummary,
      securitySummary = secSummary,
      recentEvents = list,
    )
  }

  override fun getSecurityStatus(): SecurityStatus = securityInspector.inspect()

  private companion object {
    const val MAX_EVENTS = 20
  }
}
