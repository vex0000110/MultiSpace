package com.example.multispace.data.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import com.example.multispace.data.bridge.BridgeActivity
import com.example.multispace.data.bridge.BridgeContract
import com.vex.multispace.admin.MultiSpaceAdminReceiver

object ProfilePostProvisioner {
  fun adminComponent(context: Context): ComponentName {
    return ComponentName(context, MultiSpaceAdminReceiver::class.java)
  }

  fun ensureBridgeDisabledInPrimary(context: Context) {
    val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
    if (dpm.isProfileOwnerApp(context.packageName)) return
    try {
      context.packageManager.setComponentEnabledSetting(
        ComponentName(context, BridgeActivity::class.java),
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
      )
    } catch (_: RuntimeException) {
    }
  }

  fun runIdempotentSetup(context: Context, profileName: String): Boolean {
    val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
    if (!dpm.isProfileOwnerApp(context.packageName)) return false

    val admin = adminComponent(context)
    val safeName = BridgeContract.sanitizeProfileName(profileName) ?: "Work Space"

    try {
      context.packageManager.setComponentEnabledSetting(
        ComponentName(context, BridgeActivity::class.java),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
      )
    } catch (_: RuntimeException) {
    }

    try {
      dpm.setProfileName(admin, safeName)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    try {
      val filter =
        IntentFilter(BridgeContract.ACTION_AGENT_BRIDGE).apply {
          addCategory(Intent.CATEGORY_DEFAULT)
        }
      dpm.clearCrossProfileIntentFilters(admin)
      dpm.addCrossProfileIntentFilter(
        admin,
        filter,
        DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED,
      )
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    try {
      dpm.enableSystemApp(admin, BridgeContract.PLAY_STORE_PACKAGE)
    } catch (_: SecurityException) {
    } catch (_: IllegalArgumentException) {
    } catch (_: RuntimeException) {
    }

    try {
      dpm.setProfileEnabled(admin)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    return true
  }
}
