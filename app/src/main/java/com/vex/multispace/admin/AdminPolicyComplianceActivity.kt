package com.vex.multispace.admin

import android.app.Activity
import android.os.Bundle
import com.vex.multispace.R

/** The system asks the new profile owner to confirm it is ready. */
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
