package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.repository.SpaceRepository
import com.vex.multispace.fake.FakePackageGateway
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSpaceGateway
import com.vex.multispace.ui.screens.SpaceDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the isolation screen shows after each switch: only what the space confirmed. */
class IsolationViewModelTest {
  private val spaces = FakeSpaceGateway()
  private val packages = FakePackageGateway()
  private val bridge = FakeProfileBridge()
  private val repository = SpaceRepository(spaces, packages, bridge)

  private val managed =
    SpaceItem(
      id = "managed_profile",
      userSerial = 0L,
      type = SpaceType.MANAGED_PROFILE,
      name = "Work",
      isActive = true,
      isPaused = false,
      appCount = 1,
    )

  private fun runVmTest(block: suspend TestScope.() -> Unit) =
    runTest {
      Dispatchers.setMain(StandardTestDispatcher(testScheduler))
      try {
        block()
      } finally {
        Dispatchers.resetMain()
      }
    }

  private fun TestScope.viewModel(): SpaceDetailViewModel {
    val dispatcher = StandardTestDispatcher(testScheduler)
    return SpaceDetailViewModel(
      managed,
      repository,
      bridge,
      packages,
      OperationRunner(CoroutineScope(dispatcher)),
      OperationRunner(CoroutineScope(dispatcher)),
      dispatcher,
    )
  }

  @Test
  fun `a confirmed switch is shown as on`() =
    runVmTest {
      val vm = viewModel()
      vm.setIsolation(IsolationControl.SCREEN_CAPTURE, true)
      advanceUntilIdle()
      assertTrue(vm.isolation.value.contains(IsolationControl.SCREEN_CAPTURE))
      assertNull(vm.isolationError.value)
    }

  @Test
  fun `a refused switch stays off and shows the error`() =
    runVmTest {
      bridge.answers = false
      val vm = viewModel()
      vm.setIsolation(IsolationControl.SCREEN_CAPTURE, true)
      advanceUntilIdle()
      assertFalse(vm.isolation.value.contains(IsolationControl.SCREEN_CAPTURE))
      assertEquals(DomainError.BridgeUnreachable, vm.isolationError.value)
    }

  @Test
  fun `switching a control back off clears it`() =
    runVmTest {
      val vm = viewModel()
      vm.setIsolation(IsolationControl.CONTACT_SEARCH, true)
      advanceUntilIdle()
      vm.setIsolation(IsolationControl.CONTACT_SEARCH, false)
      advanceUntilIdle()
      assertFalse(vm.isolation.value.contains(IsolationControl.CONTACT_SEARCH))
    }

  @Test
  fun `space home is recorded only when the profile accepted it`() =
    runVmTest {
      val vm = viewModel()
      vm.useSpaceHome()
      advanceUntilIdle()
      assertTrue(vm.isolation.value.contains(IsolationControl.SPACE_HOME))

      val failing = viewModel()
      bridge.spaceHomeResult =
        com.vex.multispace.domain.gateway.BridgeResult.Error(
          DomainError.UnsupportedOnThisAndroid,
        )
      failing.useSpaceHome()
      advanceUntilIdle()
      assertFalse(failing.isolation.value.contains(IsolationControl.SPACE_HOME))
      assertEquals(DomainError.UnsupportedOnThisAndroid, failing.isolationError.value)
    }

  @Test
  fun `time zone is recorded only when the profile accepted it`() =
    runVmTest {
      val vm = viewModel()
      vm.applySpaceTimeZone("Africa/Cairo")
      advanceUntilIdle()
      assertTrue(vm.isolation.value.contains(IsolationControl.SPACE_TIMEZONE))
    }

  @Test
  fun `suspending personal apps is tracked as a toggle`() =
    runVmTest {
      packages.primaryApps =
        listOf(
          com.vex.multispace.domain.model
            .SpaceApp("com.example.mail", "Mail", false),
        )
      val vm = viewModel()
      vm.setPersonalAppsSuspended(true)
      advanceUntilIdle()
      assertTrue(vm.isolation.value.contains(IsolationControl.SUSPEND_PERSONAL_APPS))

      vm.setPersonalAppsSuspended(false)
      advanceUntilIdle()
      assertFalse(vm.isolation.value.contains(IsolationControl.SUSPEND_PERSONAL_APPS))
    }

  @Test
  fun `a failed suspend keeps the old state`() =
    runVmTest {
      spaces.suspendResult =
        Result.failure(
          com.vex.multispace.domain.model
            .DomainException(DomainError.DeviceOwnerRequired),
        )
      val vm = viewModel()
      vm.setPersonalAppsSuspended(true)
      advanceUntilIdle()
      assertFalse(vm.isolation.value.contains(IsolationControl.SUSPEND_PERSONAL_APPS))
      assertEquals(DomainError.DeviceOwnerRequired, vm.isolationError.value)
    }

  @Test
  fun `dismissing the error clears it`() =
    runVmTest {
      bridge.answers = false
      val vm = viewModel()
      vm.setIsolation(IsolationControl.SCREEN_CAPTURE, true)
      advanceUntilIdle()
      vm.clearIsolationError()
      assertNull(vm.isolationError.value)
    }
}
