package com.example.multispace.data.admin

import android.app.Activity
import android.os.Bundle
import com.example.R

class AdminPolicyComplianceActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    ProfilePostProvisioner.runIdempotentSetup(
      context = this,
      profileName = getString(R.string.default_profile_name),
    )
    setResult(RESULT_OK)
    finish()
  }
}
