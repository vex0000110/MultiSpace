package com.example.multispace.data.bridge

import android.content.Intent

object BridgeContract {
  const val ACTION_AGENT_BRIDGE = "com.example.multispace.action.AGENT_BRIDGE"
  const val EXTRA_COMMAND = "multispace.extra.COMMAND"
  const val EXTRA_NONCE = "multispace.extra.NONCE"
  const val EXTRA_REPLY_TO = "multispace.extra.REPLY_TO"
  const val EXTRA_PACKAGE_NAME = "multispace.extra.PACKAGE_NAME"
  const val EXTRA_PACKAGES = "multispace.extra.PACKAGES"
  const val EXTRA_SUSPENDED = "multispace.extra.SUSPENDED"
  const val EXTRA_PROFILE_NAME = "multispace.extra.PROFILE_NAME"

  const val REPLY_OK = "multispace.reply.OK"
  const val REPLY_NONCE = "multispace.reply.NONCE"
  const val REPLY_BOOL_VALUE = "multispace.reply.BOOL_VALUE"
  const val REPLY_ERROR_CODE = "multispace.reply.ERROR_CODE"
  const val REPLY_FAILED_PACKAGES = "multispace.reply.FAILED_PACKAGES"
  const val REPLY_ATTEMPTED_COUNT = "multispace.reply.ATTEMPTED_COUNT"

  const val ERR_SECURITY = "SECURITY"
  const val ERR_INVALID_ARGS = "INVALID_ARGS"
  const val ERR_PLAY_STORE_UNAVAILABLE = "PLAY_STORE_UNAVAILABLE"
  const val ERR_NOT_PROFILE_OWNER = "NOT_PROFILE_OWNER"
  const val ERR_INSTALL_FAILED = "INSTALL_FAILED"
  const val ERR_UNEXPECTED = "UNEXPECTED"

  const val PLAY_STORE_PACKAGE = "com.android.vending"

  private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")

  enum class Command {
    PING,
    SETUP_PROFILE,
    ENABLE_SYSTEM_APP,
    OPEN_PLAY_STORE,
    INSTALL_EXISTING_IF_AFFILIATED,
    INSTALL_APK_FALLBACK,
    SET_PACKAGES_SUSPENDED,
    RENAME_PROFILE,
    WIPE_PROFILE,
    REQUEST_UNINSTALL,
  }

  fun parseCommand(raw: String?): Command? {
    if (raw.isNullOrBlank()) return null
    return Command.entries.firstOrNull { it.name == raw }
  }

  fun isValidPackageName(pkg: String?): Boolean {
    if (pkg.isNullOrBlank() || pkg.length > 256) return false
    return PACKAGE_REGEX.matches(pkg)
  }

  fun sanitizeProfileName(raw: String?): String? {
    val trimmed = raw?.trim()?.replace(Regex("[\\r\\n\\t]"), " ") ?: return null
    if (trimmed.isEmpty() || trimmed.length > 40) return null
    return trimmed
  }

  fun createBridgeIntent(ownPackageName: String): Intent {
    return Intent(ACTION_AGENT_BRIDGE).setPackage(ownPackageName)
  }
}
