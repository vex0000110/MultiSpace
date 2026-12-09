package com.example.multispace.data.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle

class ProvisioningModeActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val result =
      Intent().apply {
        putExtra(
          DevicePolicyManager.EXTRA_PROVISIONING_MODE,
          DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE,
        )
      }
    setResult(RESULT_OK, result)
    finish()
  }
}
