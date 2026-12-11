package com.vex.multispace.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import com.vex.multispace.R
import com.vex.multispace.SpaceHomeActivity
import com.vex.multispace.bridge.BridgeActivity
import com.vex.multispace.bridge.BridgeContract
import com.vex.multispace.tile.SpaceTileService

object ProfilePostProvisioner {
  /** Where a copy inside a space remembers what the personal side called it. */
  const val PREFS = "multispace_console"
  const val KEY_SPACE_NAME = "space_name"
  const val KEY_PHONE_APPS = "phone_apps"

  /** Package and label of one app the phone had, joined by a character no label contains. */
  const val PHONE_APP_SEPARATOR = "\u0001"

  fun adminComponent(context: Context): ComponentName = ComponentName(context, MultiSpaceAdminReceiver::class.java)

  /**
   * Called by the primary copy on every launch: it must not carry the entry points that only make
   * sense inside a space. The bridge would answer commands meant for a space, and the home screen
   * would offer this app to the system as a launcher.
   */
  fun ensurePersonalCopyHasNoSpaceEntryPoints(context: Context) {
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return
    if (policy.isProfileOwnerApp(context.packageName)) return
    setBridgeEnabled(context, enabled = false)
    setComponentEnabled(context, SpaceHomeActivity::class.java, enabled = false)
    // The pause tile belongs to the side that manages spaces, and only where this app really is
    // the device owner: everywhere else it would be a switch that cannot do anything.
    val isDeviceOwner =
      try {
        policy.isDeviceOwnerApp(context.packageName)
      } catch (_: RuntimeException) {
        false
      }
    setComponentEnabled(context, SpaceTileService::class.java, enabled = isDeviceOwner)
  }

  /** Turns the bridge on or off and answers with the state Android ended up in. */
  fun setBridgeEnabled(
    context: Context,
    enabled: Boolean,
  ): Boolean = setComponentEnabled(context, BridgeActivity::class.java, enabled)

  /** Turns one of this app's components on or off and answers with the state Android reports. */
  fun setComponentEnabled(
    context: Context,
    componentClass: Class<*>,
    enabled: Boolean,
  ): Boolean {
    val component = ComponentName(context, componentClass)
    try {
      context.packageManager.setComponentEnabledSetting(
        component,
        if (enabled) {
          PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
          PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        },
        PackageManager.DONT_KILL_APP,
      )
    } catch (_: RuntimeException) {
      return false
    }
    return isComponentEnabled(context, componentClass)
  }

  /** The state Android reports for a component, not the state this app asked for. */
  fun isComponentEnabled(
    context: Context,
    componentClass: Class<*>,
  ): Boolean =
    try {
      val component = ComponentName(context, componentClass)
      context.packageManager.getComponentEnabledSetting(component) ==
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (_: RuntimeException) {
      false
    }

  /** The state Android reports for the bridge, not the state this app asked for. */
  fun isBridgeEnabled(context: Context): Boolean = isComponentEnabled(context, BridgeActivity::class.java)

  /**
   * Whether this user is affiliated with the device. Only an affiliated user may receive a
   * package that a profile owner installs. Unknown counts as affiliated, so a failure is reported
   * as a plain refusal rather than inventing a reason the phone did not give.
   */
  fun isAffiliatedUser(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return true
    return try {
      policy.isAffiliatedUser()
    } catch (_: RuntimeException) {
      true
    }
  }

  /** Runs inside the managed profile. Safe to call more than once. */
  fun runIdempotentSetup(
    context: Context,
    profileName: String,
    phoneApps: List<Pair<String, String>> = emptyList(),
  ): Boolean {
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return false
    if (!policy.isProfileOwnerApp(context.packageName)) return false

    val admin = adminComponent(context)
    val name =
      BridgeContract.sanitizeName(profileName)
        ?: context.getString(R.string.default_profile_name)

    // Every step below is useless without this one: a closed bridge means the primary copy can
    // never reach the profile, so the failure is reported instead of being buried under the rest.
    if (!setBridgeEnabled(context, enabled = true)) return false

    // The space's own home screen. Declared disabled so that the personal copy never offers the
    // app as a launcher; switched on here, where a copy is known to run inside a space.
    setComponentEnabled(context, SpaceHomeActivity::class.java, enabled = true)

    // A space cannot pause itself: quiet mode is requested by the parent user. The tile would be a
    // switch that always fails here, so it is switched off in this copy.
    setComponentEnabled(context, SpaceTileService::class.java, enabled = false)

    try {
      policy.setProfileName(admin, name)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    // The console inside the space shows this name. It is stored here because after creation the
    // two users cannot read each other's storage, and the extras of the creation are gone.
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
      putString(KEY_SPACE_NAME, name)
      if (phoneApps.isNotEmpty()) {
        putStringSet(
          KEY_PHONE_APPS,
          phoneApps.map { (packageName, label) -> packageName + PHONE_APP_SEPARATOR + label }.toSet(),
        )
      }
    }

    try {
      val filter =
        IntentFilter(BridgeContract.ACTION_AGENT_BRIDGE).apply {
          addCategory(Intent.CATEGORY_DEFAULT)
        }
      policy.clearCrossProfileIntentFilters(admin)
      policy.addCrossProfileIntentFilter(
        admin,
        filter,
        DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED,
      )
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    try {
      policy.enableSystemApp(admin, BridgeContract.PLAY_STORE)
    } catch (_: SecurityException) {
    } catch (_: IllegalArgumentException) {
    } catch (_: RuntimeException) {
    }

    try {
      policy.setProfileEnabled(admin)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    return true
  }
}
