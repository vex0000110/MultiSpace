package com.vex.multispace.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.vex.multispace.R

class MultiSpaceAdminReceiver : DeviceAdminReceiver() {
  /**
   * Runs in every user this app is an admin of, including a space the device owner just created.
   * The affiliation id arrives in the extras of that creation, and setting it here is what lets
   * the space receive a package that already exists on the phone.
   */
  override fun onEnabled(
    context: Context,
    intent: Intent,
  ) {
    super.onEnabled(context, intent)
    affiliate(context, AdminExtras.affiliationId(intent))
    ProfilePostProvisioner.runIdempotentSetup(
      context = context,
      profileName = AdminExtras.spaceName(intent) ?: context.getString(R.string.default_profile_name),
      phoneApps = AdminExtras.phoneApps(intent),
    )
  }

  private fun affiliate(
    context: Context,
    affiliationId: String?,
  ) {
    if (affiliationId.isNullOrBlank()) return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return
    try {
      policy.setAffiliationIds(ProfilePostProvisioner.adminComponent(context), setOf(affiliationId))
    } catch (_: SecurityException) {
      // Not the admin of this user: nothing to affiliate.
    } catch (_: RuntimeException) {
      // Same: the setup below still runs.
    }
  }

  override fun onProfileProvisioningComplete(
    context: Context,
    intent: Intent,
  ) {
    super.onProfileProvisioningComplete(context, intent)
    ProfilePostProvisioner.runIdempotentSetup(
      context = context,
      profileName = context.getString(R.string.default_profile_name),
    )
  }
}
