package com.vex.multispace.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import com.vex.multispace.R
import com.vex.multispace.bridge.BridgeActivity
import com.vex.multispace.bridge.BridgeContract

object ProfilePostProvisioner {
  fun adminComponent(context: Context): ComponentName = ComponentName(context, MultiSpaceAdminReceiver::class.java)

  /** Called by the primary copy on every launch: its bridge must stay closed. */
  fun ensureBridgeClosedInPrimary(context: Context) {
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return
    if (policy.isProfileOwnerApp(context.packageName)) return
    setBridgeEnabled(context, enabled = false)
  }

  fun setBridgeEnabled(
    context: Context,
    enabled: Boolean,
  ) {
    try {
      context.packageManager.setComponentEnabledSetting(
        ComponentName(context, BridgeActivity::class.java),
        if (enabled) {
          PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
          PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        },
        PackageManager.DONT_KILL_APP,
      )
    } catch (_: RuntimeException) {
    }
  }

  /** Runs inside the managed profile. Safe to call more than once. */
  fun runIdempotentSetup(
    context: Context,
    profileName: String,
  ): Boolean {
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return false
    if (!policy.isProfileOwnerApp(context.packageName)) return false

    val admin = adminComponent(context)
    val name =
      BridgeContract.sanitizeName(profileName)
        ?: context.getString(R.string.default_profile_name)

    setBridgeEnabled(context, enabled = true)

    try {
      policy.setProfileName(admin, name)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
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
      policy.enableSystemApp(admin, BridgeContract.PLAY_STORE_PACKAGE)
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
