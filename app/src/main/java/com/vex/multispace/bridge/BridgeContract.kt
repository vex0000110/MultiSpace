package com.vex.multispace.bridge

import android.content.Intent
import com.vex.multispace.domain.model.SpaceNames

/** Wire format between the controller copy and the profile-owner copy of this app. */
object BridgeContract {
  const val ACTION_AGENT_BRIDGE = "com.vex.multispace.action.AGENT_BRIDGE"

  const val EXTRA_COMMAND = "multispace.extra.COMMAND"
  const val EXTRA_NONCE = "multispace.extra.NONCE"
  const val EXTRA_REPLY_TO = "multispace.extra.REPLY_TO"
  const val EXTRA_PACKAGE_NAME = "multispace.extra.PACKAGE_NAME"
  const val EXTRA_PROFILE_NAME = "multispace.extra.PROFILE_NAME"
  const val EXTRA_CONTROL = "multispace.extra.CONTROL"
  const val EXTRA_ENABLED = "multispace.extra.ENABLED"
  const val EXTRA_TIMEZONE = "multispace.extra.TIMEZONE"
  const val EXTRA_FILE_NAME = "multispace.extra.FILE_NAME"
  const val EXTRA_FILE_SIZE = "multispace.extra.FILE_SIZE"
  const val EXTRA_PIECE_INDEX = "multispace.extra.PIECE_INDEX"
  const val EXTRA_PIECE_BYTES = "multispace.extra.PIECE_BYTES"

  const val REPLY_NONCE = "multispace.reply.NONCE"
  const val REPLY_AGENT_VERIFIED = "multispace.reply.AGENT_VERIFIED"
  const val REPLY_OK = "multispace.reply.OK"
  const val REPLY_BOOL_VALUE = "multispace.reply.BOOL_VALUE"
  const val REPLY_ERROR_CODE = "multispace.reply.ERROR_CODE"
  const val REPLY_CONTROLS = "multispace.reply.CONTROLS"
  const val REPLY_PATH = "multispace.reply.PATH"

  const val ERR_SECURITY = "SECURITY"
  const val ERR_INVALID_ARGS = "INVALID_ARGS"
  const val ERR_PLAY_STORE_UNAVAILABLE = "PLAY_STORE_UNAVAILABLE"
  const val ERR_CLONE_UNSUPPORTED = "CLONE_UNSUPPORTED"

  /** The profile owner is allowed to install existing packages only into an affiliated user. */
  const val ERR_CLONE_NOT_AFFILIATED = "CLONE_NOT_AFFILIATED"
  const val ERR_NO_ACCOUNT_SCREEN = "NO_ACCOUNT_SCREEN"
  const val ERR_UNSUPPORTED_CONTROL = "UNSUPPORTED_CONTROL"

  /** The package is installed in this space but has nothing the launcher could start. */
  const val ERR_NO_LAUNCH_INTENT = "NO_LAUNCH_INTENT"

  const val GOOGLE_ACCOUNT_TYPE = "com.google"
  const val PLAY_STORE = "com.android.vending"
  const val PLAY_SERVICES = "com.google.android.gms"
  const val GOOGLE_SERVICES_FRAMEWORK = "com.google.android.gsf"
  const val ERR_UNEXPECTED = "UNEXPECTED"

  /** The profile copy is installed but its bridge could not be switched on. */
  const val ERR_BRIDGE_CLOSED = "BRIDGE_CLOSED"

  enum class Command {
    PING,
    SETUP_PROFILE,
    ENABLE_SYSTEM_APP,
    OPEN_PLAY_STORE,
    RENAME_PROFILE,
    WIPE_PROFILE,
    UNINSTALL_APP,
    CLONE_PACKAGE,
    ENABLE_GOOGLE_PLAY,
    OPEN_ADD_ACCOUNT,
    APPLY_ISOLATION,
    READ_ISOLATION,
    SET_SPACE_TIMEZONE,
    SET_SPACE_HOME,
    OPEN_APP,
    SHUTTLE_START,
    SHUTTLE_PIECE,
    SHUTTLE_FINISH,
  }

  private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")

  fun parseCommand(raw: String?): Command? {
    if (raw.isNullOrBlank()) return null
    return Command.entries.firstOrNull { it.name == raw }
  }

  fun isValidPackageName(packageName: String?): Boolean {
    if (packageName.isNullOrBlank() || packageName.length > 256) return false
    return PACKAGE_REGEX.matches(packageName)
  }

  fun sanitizeName(raw: String?): String? = SpaceNames.normalize(raw)

  fun createBridgeIntent(ownPackageName: String): Intent = Intent(ACTION_AGENT_BRIDGE).setPackage(ownPackageName)
}
