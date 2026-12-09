package com.vex.multispace.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent

object ProvisioningIntents {

  /** The system screen that creates the managed profile with this app as its owner. */
  fun managedProfile(context: Context): Intent {
    return Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
      putExtra(
        DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
        ProfilePostProvisioner.adminComponent(context),
      )
    }
  }
}
