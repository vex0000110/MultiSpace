package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.Feature
import com.vex.multispace.domain.model.FeatureStatus
import com.vex.multispace.domain.repository.SetupRepository
import com.vex.multispace.fake.FakeSetupGateway
import com.vex.multispace.fake.deviceSetup
import com.vex.multispace.ui.screens.SetupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the setup screen is given: the device reading, its verdicts, and when a QR code may appear. */
class SetupViewModelTest {
  private val gateway = FakeSetupGateway()
  private val repository = SetupRepository(gateway)

  @Before
  fun setUp() {
    Dispatchers.setMain(StandardTestDispatcher())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Unconfined so the read this test triggers has already landed when the next line runs. */
  private fun viewModel() = SetupViewModel(repository, Dispatchers.Unconfined)

  @Test
  fun `the device is read as soon as the screen is created`() {
    gateway.setup = deviceSetup(isDeviceOwner = true, hasManagedProfile = true)
    val vm = viewModel()
    assertEquals("com.vex.multispace", vm.setup.value?.appPackage)
    assertTrue(vm.setup.value?.isDeviceOwner == true)
  }

  @Test
  fun `verdicts are computed from the reading`() {
    gateway.setup = deviceSetup(sdkInt = 34, hasManagedProfile = true)
    val vm = viewModel()
    val clone = vm.verdicts.value.first { it.feature == Feature.CLONE_APP }
    assertEquals(FeatureStatus.READY, clone.status)
  }

  @Test
  fun `adb command is offered only while nothing owns the phone`() {
    gateway.setup = deviceSetup()
    val vm = viewModel()
    assertEquals(
      "adb shell dpm set-device-owner com.vex.multispace/.admin.MultiSpaceAdminReceiver",
      vm.adbCommand(),
    )
  }

  @Test
  fun `a reading failure is reported instead of a blank screen`() {
    gateway.fail = true
    val vm = viewModel()
    assertNull(vm.setup.value)
    assertEquals(DomainError.Unexpected("SETUP_INSPECT"), vm.error.value)
    vm.clearError()
    assertNull(vm.error.value)
  }

  @Test
  fun `a usable link builds the qr payload with this build checksum`() {
    gateway.setup = deviceSetup(signatureChecksum = "ChecksumValue")
    val vm = viewModel()
    assertNull(vm.qrPayload.value)

    vm.setApkUrl("https://example.com/multispace.apk")
    val payload = vm.qrPayload.value
    assertNotNull(payload)
    assertTrue(payload!!.contains("ChecksumValue"))
    assertTrue(payload.contains("https://example.com/multispace.apk"))
    assertTrue(payload.contains("com.vex.multispace/com.vex.multispace.admin.MultiSpaceAdminReceiver"))
  }

  @Test
  fun `an http link never produces a qr payload`() {
    gateway.setup = deviceSetup(signatureChecksum = "ChecksumValue")
    val vm = viewModel()
    vm.setApkUrl("http://example.com/multispace.apk")
    assertNull(vm.qrPayload.value)
  }

  @Test
  fun `no checksum means no qr payload, because android would reject it`() {
    gateway.setup = deviceSetup(signatureChecksum = null)
    val vm = viewModel()
    vm.setApkUrl("https://example.com/multispace.apk")
    assertNull(vm.qrPayload.value)
  }

  @Test
  fun `refreshing picks up a phone that became device owner in the meantime`() {
    gateway.setup = deviceSetup(isDeviceOwner = false)
    val vm = viewModel()
    assertEquals(
      FeatureStatus.NEEDS_DEVICE_OWNER,
      vm.verdicts.value
        .first {
          it.feature == Feature.EXTRA_SPACES
        }.status,
    )

    gateway.setup = deviceSetup(isDeviceOwner = true)
    vm.refresh()
    assertEquals(
      FeatureStatus.READY,
      vm.verdicts.value
        .first {
          it.feature == Feature.EXTRA_SPACES
        }.status,
    )
  }
}
