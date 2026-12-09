package com.vex.multispace.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle

/** Answers Android 10+ provisioning: we only ever create a managed profile. */
class ProvisioningModeActivity : Activity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      setResult(RESULT_CANCELED)
      finish()
      return
    }
    setResult(
      RESULT_OK,
      Intent().putExtra(
        DevicePolicyManager.EXTRA_PROVISIONING_MODE,
        DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE,
      ),
    )
    finish()
  }
}
