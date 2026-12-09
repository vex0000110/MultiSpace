package com.vex.multispace.domain.model

/**
 * The two ways to hand this app device owner, written out exactly as the phone expects them.
 * Pure string building so both are unit tested rather than typed by hand into the UI.
 */
object ProvisioningText {
  /** `dpm set-device-owner` wants the receiver in the short package/.Class form. */
  fun adbDeviceOwnerCommand(
    packageName: String,
    adminComponent: String,
  ): String = "adb shell dpm set-device-owner $packageName/${shortClass(packageName, adminComponent)}"

  /** The QR payload Android reads during first-boot setup. Keys are the documented extras. */
  fun deviceOwnerQrJson(
    adminComponent: String,
    apkUrl: String,
    checksum: String,
  ): String =
    buildString {
      append('{')
      appendField(KEY_ADMIN, adminComponent, first = true)
      appendField(KEY_DOWNLOAD, apkUrl.trim())
      appendField(KEY_CHECKSUM, checksum)
      append(",\"$KEY_LEAVE_APPS\":true")
      append('}')
    }

  /** A public, unauthenticated HTTPS link is the only kind Android will download from. */
  fun isUsableApkUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("https://", ignoreCase = true) &&
      trimmed.length > "https://".length + 3 &&
      !trimmed.contains(' ')
  }

  /**
   * The admin receiver in the package/class form. Accepts the full form, the package/.Class form
   * or a bare class name, because the manifest and adb disagree about which one they want.
   */
  fun fullComponent(
    packageName: String,
    adminComponent: String,
  ): String {
    val trimmed = adminComponent.trim()
    val className =
      when {
        trimmed.startsWith("$packageName/") -> trimmed.removePrefix("$packageName/")
        trimmed.startsWith(".") -> "$packageName$trimmed"
        else -> trimmed
      }
    val absolute =
      when {
        className.startsWith("$packageName.") -> className
        className.startsWith(".") -> "$packageName$className"
        else -> className
      }
    return "$packageName/$absolute"
  }

  private fun shortClass(
    packageName: String,
    adminComponent: String,
  ): String {
    val className = fullComponent(packageName, adminComponent).removePrefix("$packageName/")
    return if (className.startsWith("$packageName.")) {
      className.removePrefix(packageName)
    } else {
      className
    }
  }

  private fun StringBuilder.appendField(
    key: String,
    value: String,
    first: Boolean = false,
  ) {
    if (!first) append(',')
    append('"')
      .append(escape(key))
      .append("\":\"")
      .append(escape(value))
      .append('"')
  }

  private fun escape(value: String): String =
    buildString {
      for (ch in value) {
        when (ch) {
          '"' -> append("\\\"")
          '\\' -> append("\\\\")
          '\n' -> append("\\n")
          '\r' -> append("\\r")
          '\t' -> append("\\t")
          else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
        }
      }
    }

  const val KEY_ADMIN = "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME"
  const val KEY_DOWNLOAD = "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION"
  const val KEY_CHECKSUM = "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM"
  const val KEY_LEAVE_APPS = "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED"
}
