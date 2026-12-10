package com.vex.multispace.domain

import com.vex.multispace.domain.model.DiagnosticsPolicy
import com.vex.multispace.domain.model.Feature
import com.vex.multispace.domain.model.FeatureStatus
import com.vex.multispace.fake.deviceSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The per-device verdict matrix: every claim the setup screen makes has a case here. */
class DiagnosticsPolicyTest {
  @Test
  fun `the summary counts what works and what each remaining feature waits for`() {
    val setup = deviceSetup()
    val verdicts = DiagnosticsPolicy.verdicts(setup)
    val summary = DiagnosticsPolicy.summary(verdicts)
    assertEquals(verdicts.size, summary.total)
    assertEquals(verdicts.count { it.status == FeatureStatus.READY }, summary.ready)
    assertEquals(
      verdicts.count { it.status == FeatureStatus.NEEDS_DEVICE_OWNER },
      summary.needsDeviceOwner,
    )
    assertEquals(
      summary.ready +
        summary.needsDeviceOwner +
        summary.needsAndroidVersion +
        summary.needsManagedProfile +
        summary.blockedByThisPhone,
      summary.total,
    )
  }

  private fun status(
    feature: Feature,
    setup: com.vex.multispace.domain.model.DeviceSetup,
  ) = DiagnosticsPolicy.verdict(feature, setup).status

  @Test
  fun `a fresh phone with nothing set up can still create a work profile`() {
    val setup = deviceSetup()
    assertEquals(
      FeatureStatus.READY,
      status(Feature.MANAGED_PROFILE, setup),
    )
    assertEquals(
      FeatureStatus.NEEDS_DEVICE_OWNER,
      status(Feature.EXTRA_SPACES, setup),
    )
    assertEquals(
      FeatureStatus.NEEDS_MANAGED_PROFILE,
      status(Feature.CLONE_APP, setup),
    )
  }

  @Test
  fun `a phone without the managed users feature cannot host a profile at all`() {
    val setup = deviceSetup(supportsManagedUsers = false)
    assertEquals(
      FeatureStatus.NOT_SUPPORTED_BY_DEVICE,
      status(Feature.MANAGED_PROFILE, setup),
    )
  }

  @Test
  fun `a phone that refuses provisioning is reported as blocked, not ready`() {
    val setup = deviceSetup(provisioningAllowedManagedProfile = false)
    assertEquals(
      FeatureStatus.BLOCKED_BY_DEVICE_POLICY,
      status(Feature.MANAGED_PROFILE, setup),
    )
  }

  @Test
  fun `an existing profile counts as ready even when provisioning is now closed`() {
    val setup = deviceSetup(hasManagedProfile = true, provisioningAllowedManagedProfile = false)
    assertEquals(FeatureStatus.READY, status(Feature.MANAGED_PROFILE, setup))
  }

  @Test
  fun `extra spaces need android 9 before anything else matters`() {
    val setup = deviceSetup(sdkInt = 27, isDeviceOwner = true)
    val verdict = DiagnosticsPolicy.verdict(Feature.EXTRA_SPACES, setup)
    assertEquals(FeatureStatus.NEEDS_ANDROID_VERSION, verdict.status)
    assertEquals(28, verdict.requiredSdk)
  }

  @Test
  fun `extra spaces are blocked when the phone forbids adding users`() {
    val setup = deviceSetup(isDeviceOwner = true, disallowAddUser = true)
    assertEquals(
      FeatureStatus.BLOCKED_BY_DEVICE_POLICY,
      status(Feature.EXTRA_SPACES, setup),
    )
  }

  @Test
  fun `a phone without multi user support cannot hold extra spaces`() {
    val setup = deviceSetup(supportsMultipleUsers = false, isDeviceOwner = true)
    assertEquals(
      FeatureStatus.NOT_SUPPORTED_BY_DEVICE,
      status(Feature.EXTRA_SPACES, setup),
    )
  }

  @Test
  fun `device owner on android 9 makes extra spaces ready`() {
    val setup = deviceSetup(sdkInt = 28, isDeviceOwner = true)
    assertEquals(FeatureStatus.READY, status(Feature.EXTRA_SPACES, setup))
  }

  @Test
  fun `cloning needs android 9 and a profile`() {
    assertEquals(
      FeatureStatus.NEEDS_ANDROID_VERSION,
      status(Feature.CLONE_APP, deviceSetup(sdkInt = 26, hasManagedProfile = true)),
    )
    assertEquals(
      FeatureStatus.NEEDS_MANAGED_PROFILE,
      status(Feature.CLONE_APP, deviceSetup(sdkInt = 34)),
    )
    assertEquals(
      FeatureStatus.READY,
      status(Feature.CLONE_APP, deviceSetup(sdkInt = 34, hasManagedProfile = true)),
    )
  }

  @Test
  fun `play in a space is impossible on a phone without the store`() {
    assertEquals(
      FeatureStatus.NOT_SUPPORTED_BY_DEVICE,
      status(Feature.PLAY_IN_SPACE, deviceSetup(playStorePresent = false)),
    )
    assertEquals(
      FeatureStatus.NEEDS_MANAGED_PROFILE,
      status(Feature.PLAY_IN_SPACE, deviceSetup()),
    )
    assertEquals(
      FeatureStatus.READY,
      status(Feature.PLAY_IN_SPACE, deviceSetup(hasManagedProfile = true)),
    )
  }

  @Test
  fun `quiet mode needs a profile and android 9`() {
    assertEquals(
      FeatureStatus.NEEDS_MANAGED_PROFILE,
      status(Feature.QUIET_MODE, deviceSetup(sdkInt = 34)),
    )
    assertEquals(
      FeatureStatus.NEEDS_ANDROID_VERSION,
      status(Feature.QUIET_MODE, deviceSetup(sdkInt = 26, hasManagedProfile = true)),
    )
    assertEquals(
      FeatureStatus.READY,
      status(Feature.QUIET_MODE, deviceSetup(sdkInt = 28, hasManagedProfile = true)),
    )
  }

  @Test
  fun `isolation controls follow the profile`() {
    assertEquals(
      FeatureStatus.NEEDS_MANAGED_PROFILE,
      status(Feature.ISOLATION, deviceSetup()),
    )
    assertEquals(
      FeatureStatus.READY,
      status(Feature.ISOLATION, deviceSetup(hasManagedProfile = true)),
    )
  }

  @Test
  fun `every feature gets a verdict and the list keeps a stable order`() {
    val verdicts = DiagnosticsPolicy.verdicts(deviceSetup(hasManagedProfile = true))
    assertEquals(Feature.entries.size, verdicts.size)
    assertEquals(Feature.entries, verdicts.map { it.feature })
  }

  @Test
  fun `only the version verdicts carry a required sdk`() {
    val verdicts = DiagnosticsPolicy.verdicts(deviceSetup(sdkInt = 26))
    for (verdict in verdicts) {
      if (verdict.status == FeatureStatus.NEEDS_ANDROID_VERSION) {
        assertTrue(verdict.feature.name, verdict.requiredSdk > 0)
      } else {
        assertEquals(verdict.feature.name, 0, verdict.requiredSdk)
      }
    }
  }
}
