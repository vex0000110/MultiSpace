package com.example.multispace.data.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import com.example.multispace.data.bridge.BridgeContract

object ProfilePostProvisioner {
  fun adminComponent(context: Context): ComponentName {
    return ComponentName(context, MultiSpaceDeviceAdminReceiver::class.java)
  }

  fun runIdempotentSetup(context: Context, profileName: String): Boolean {
    val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
    if (!dpm.isProfileOwnerApp(context.packageName)) return false

    val admin = adminComponent(context)
    val safeName = BridgeContract.sanitizeProfileName(profileName) ?: "MultiSpace Work"

    try {
      dpm.setProfileName(admin, safeName)
    } catch (_: SecurityException) {
    } catch (_: RuntimeException) {
    }

    try {
      val filter = IntentFilter(BridgeContract.ACTION_AGENT_BRIDGE)
      filter.addCategory(android.content.Intent.CATEGORY_DEFAULT)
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
