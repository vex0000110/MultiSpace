package com.vex.multispace.domain.repository

import com.vex.multispace.domain.gateway.SetupGateway
import com.vex.multispace.domain.model.DeviceSetup
import com.vex.multispace.domain.model.DiagnosticsPolicy
import com.vex.multispace.domain.model.FeatureVerdict

/** Reads the device report and turns it into the per-feature verdicts the setup screen shows. */
class SetupRepository(
  private val gateway: SetupGateway,
) {
  fun load(): Result<DeviceSetup> = runCatching { gateway.readSetup() }

  fun verdicts(setup: DeviceSetup): List<FeatureVerdict> = DiagnosticsPolicy.verdicts(setup)
}
