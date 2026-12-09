package com.vex.multispace.domain.model

/** How Android would hand a permission over, if at all. */
enum class PermissionKind {
  /** A normal runtime permission: the system shows a dialog when the app asks. */
  RUNTIME,

  /** Granted from a Settings screen the user opens himself; no dialog exists. */
  SPECIAL,

  /** Only `adb shell pm grant` can hand it over. No tap, no dialog, ever. */
  ADB_ONLY,

  /** Signature or privileged: only apps signed with the platform key can hold it. */
  IMPOSSIBLE,
}

/** Where one permission stands on this phone right now. */
enum class PermissionState {
  GRANTED,
  DENIED,
  NEVER_ASKED,

  /** Denied and Android will no longer show the dialog; only Settings can change it. */
  BLOCKED,

  /** Nothing a person can do on the phone grants this one. */
  NOT_GRANTABLE,
}

/**
 * One permission this app declares, or one it can never hold. The feature field is honest: null
 * means no feature in the app uses it today, which is shown to the user as such.
 */
data class PermissionSpec(
  val id: String,
  val permission: String,
  val kind: PermissionKind,
  val usedByFeature: String?,
  val adbCommand: String? = null,
  /** Why a tap cannot grant it, for ADB_ONLY and IMPOSSIBLE. */
  val note: String? = null,
)

/** What the system reports about one permission, before any interpretation. */
data class PermissionProbe(
  val granted: Boolean,
  val askedBefore: Boolean,
  /** True when Android would still show its dialog for this permission. */
  val canAskAgain: Boolean,
)

/** Pure decision table: the probe becomes exactly one state, and nothing is guessed. */
object PermissionPolicy {
  fun state(
    kind: PermissionKind,
    probe: PermissionProbe,
  ): PermissionState =
    when (kind) {
      PermissionKind.RUNTIME ->
        when {
          probe.granted -> PermissionState.GRANTED
          !probe.askedBefore -> PermissionState.NEVER_ASKED
          probe.canAskAgain -> PermissionState.DENIED
          else -> PermissionState.BLOCKED
        }
      PermissionKind.SPECIAL ->
        if (probe.granted) PermissionState.GRANTED else PermissionState.DENIED
      PermissionKind.ADB_ONLY, PermissionKind.IMPOSSIBLE ->
        if (probe.granted) PermissionState.GRANTED else PermissionState.NOT_GRANTABLE
    }

  /** Only these can be asked for with a system dialog. */
  fun canRequestWithDialog(kind: PermissionKind): Boolean = kind == PermissionKind.RUNTIME
}

/**
 * Every permission this app declares, plus the ones it can never hold. Built per package so the
 * adb commands carry the real package name.
 */
object PermissionCatalog {
  fun all(
    packageName: String,
    sdkInt: Int,
  ): List<PermissionSpec> =
    runtime(sdkInt) + special() + adbOnly(packageName) +
      impossible()

  /**
   * Declared in the manifest and grantable by a tap, on this Android version.
   *
   * Three of these stopped being ordinary runtime permissions in Android 10, and the notification
   * permission did not exist before Android 13. The catalog answers for the version it is given
   * instead of offering a tap the system will silently refuse.
   */
  fun runtime(sdkInt: Int): List<PermissionSpec> =
    listOf(
      if (sdkInt >= 33) {
        PermissionSpec(
          id = "notifications",
          permission = "android.permission.POST_NOTIFICATIONS",
          kind = PermissionKind.RUNTIME,
          usedByFeature = null,
        )
      } else {
        PermissionSpec(
          id = "notifications",
          permission = "android.permission.POST_NOTIFICATIONS",
          kind = PermissionKind.IMPOSSIBLE,
          usedByFeature = null,
          note = "Android only asks about notifications from version 13. This phone has no such permission.",
        )
      },
      PermissionSpec(
        id = "accounts",
        permission = "android.permission.GET_ACCOUNTS",
        kind = PermissionKind.RUNTIME,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "contacts",
        permission = "android.permission.READ_CONTACTS",
        kind = PermissionKind.RUNTIME,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "calendar",
        permission = "android.permission.READ_CALENDAR",
        kind = PermissionKind.RUNTIME,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "phone_state",
        permission = "android.permission.READ_PHONE_STATE",
        kind = PermissionKind.RUNTIME,
        usedByFeature = null,
      ),
      restricted(id = "sms", permission = "android.permission.READ_SMS", sdkInt = sdkInt),
      restricted(id = "call_log", permission = "android.permission.READ_CALL_LOG", sdkInt = sdkInt),
      restricted(id = "write_call_log", permission = "android.permission.WRITE_CALL_LOG", sdkInt = sdkInt),
    )

  /**
   * A declared permission that Android stopped handing to ordinary apps in version 10: from there
   * only the phone's default SMS or dialler app can hold it, so no tap and no dialog can grant it.
   * Below version 10 it is an ordinary runtime permission.
   */
  private fun restricted(
    id: String,
    permission: String,
    sdkInt: Int,
  ): PermissionSpec =
    if (sdkInt >= 29) {
      PermissionSpec(
        id = id,
        permission = permission,
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Android 10 and later only give this to the phone's default SMS or dialler app. " +
            "Nothing on this screen can grant it.",
      )
    } else {
      PermissionSpec(
        id = id,
        permission = permission,
        kind = PermissionKind.RUNTIME,
        usedByFeature = null,
      )
    }

  /** Declared, and switched on from a Settings screen the user opens. */
  fun special(): List<PermissionSpec> =
    listOf(
      PermissionSpec(
        id = "overlay",
        permission = "android.permission.SYSTEM_ALERT_WINDOW",
        kind = PermissionKind.SPECIAL,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "write_settings",
        permission = "android.permission.WRITE_SETTINGS",
        kind = PermissionKind.SPECIAL,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "all_files",
        permission = "android.permission.MANAGE_EXTERNAL_STORAGE",
        kind = PermissionKind.SPECIAL,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "battery",
        permission = "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        kind = PermissionKind.SPECIAL,
        usedByFeature = null,
      ),
      PermissionSpec(
        id = "usage",
        permission = "android.permission.PACKAGE_USAGE_STATS",
        kind = PermissionKind.SPECIAL,
        usedByFeature = null,
      ),
    )

  /** Declared only so adb can grant it; the phone itself never offers these to an app. */
  fun adbOnly(packageName: String): List<PermissionSpec> =
    listOf(
      PermissionSpec(
        id = "secure_settings",
        permission = "android.permission.WRITE_SECURE_SETTINGS",
        kind = PermissionKind.ADB_ONLY,
        usedByFeature = null,
        adbCommand = grantCommand(packageName, "android.permission.WRITE_SECURE_SETTINGS"),
        note = "A development permission: no dialog exists, so only adb can hand it over.",
      ),
      PermissionSpec(
        id = "logs",
        permission = "android.permission.READ_LOGS",
        kind = PermissionKind.ADB_ONLY,
        usedByFeature = null,
        adbCommand = grantCommand(packageName, "android.permission.READ_LOGS"),
        note = "A development permission. adb can grant it; the phone never asks about it.",
      ),
      PermissionSpec(
        id = "dump",
        permission = "android.permission.DUMP",
        kind = PermissionKind.ADB_ONLY,
        usedByFeature = null,
        adbCommand = grantCommand(packageName, "android.permission.DUMP"),
        note = "A development permission, reachable only through adb.",
      ),
    )

  /**
   * Signature and privileged permissions. Listed so the answer is visible instead of guessed:
   * no tap and no adb command can give these to an app that is not signed with the platform key.
   */
  fun impossible(): List<PermissionSpec> =
    listOf(
      PermissionSpec(
        id = "manage_users",
        permission = "android.permission.MANAGE_USERS",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Signature and privileged only. This is why creating and listing Android users " +
            "needs the device owner route, not a permission.",
      ),
      PermissionSpec(
        id = "create_users",
        permission = "android.permission.CREATE_USERS",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Signature and privileged only. Device owner grants the capability through policy, " +
            "not through this permission.",
      ),
      PermissionSpec(
        id = "interact_across_users",
        permission = "android.permission.INTERACT_ACROSS_USERS",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Signature and privileged only. Even when adb accepts it, the cross-user APIs behind " +
            "it still check for system rights.",
      ),
      PermissionSpec(
        id = "install_packages",
        permission = "android.permission.INSTALL_PACKAGES",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Signature only. Installing into another user is done through device policy, which " +
            "is what this app already uses.",
      ),
      PermissionSpec(
        id = "delete_packages",
        permission = "android.permission.DELETE_PACKAGES",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note = "Signature only.",
      ),
      PermissionSpec(
        id = "manage_device_admins",
        permission = "android.permission.MANAGE_DEVICE_ADMINS",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note = "Signature and privileged only.",
      ),
      PermissionSpec(
        id = "manage_owners",
        permission = "android.permission.MANAGE_PROFILE_AND_DEVICE_OWNERS",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note =
          "Signature only. Device owner is granted by adb or by the setup QR, never by a " +
            "permission.",
      ),
      PermissionSpec(
        id = "privileged_phone_state",
        permission = "android.permission.READ_PRIVILEGED_PHONE_STATE",
        kind = PermissionKind.IMPOSSIBLE,
        usedByFeature = null,
        note = "Signature and privileged only.",
      ),
    )

  fun grantCommand(
    packageName: String,
    permission: String,
  ): String = "adb shell pm grant $packageName $permission"
}

/** One line of the console: the permission and where it stands right now. */
data class PermissionRow(
  val spec: PermissionSpec,
  val state: PermissionState,
)
