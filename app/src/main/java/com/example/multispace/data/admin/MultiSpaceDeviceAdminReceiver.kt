package com.example.multispace.data.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.example.R

class MultiSpaceDeviceAdminReceiver : DeviceAdminReceiver() {
  override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
    super.onProfileProvisioningComplete(context, intent)
    ProfilePostProvisioner.runIdempotentSetup(
      context = context,
      profileName = context.getString(R.string.default_profile_name),
    )
  }
}
