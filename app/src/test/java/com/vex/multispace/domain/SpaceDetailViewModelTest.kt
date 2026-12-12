package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.model.AppInstallState
import com.vex.multispace.domain.model.CloneState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.GoogleSetup
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.model.UiState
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
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceDetailViewModelTest {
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

  private val mail = SpaceApp("com.example.mail", "Mail", false)

  private fun runVmTest(block: suspend TestScope.() -> Unit) =
    runTest {
      Dispatchers.setMain(StandardTestDispatcher(testScheduler))
      try {
        block()
      } finally {
        Dispatchers.resetMain()
      }
    }

  /** The clone and install records live in these, so two screens can share them. */
  private class Runners(
    val clone: OperationRunner<CloneState>,
    val install: OperationRunner<AppInstallState>,
  )

  private fun TestScope.runners() =
    Runners(
      clone = OperationRunner(CoroutineScope(StandardTestDispatcher(testScheduler))),
      install = OperationRunner(CoroutineScope(StandardTestDispatcher(testScheduler))),
    )

  private fun TestScope.viewModel(runners: Runners = runners()) =
    SpaceDetailViewModel(
      managed,
      repository,
      bridge,
      packages,
      runners.clone,
      runners.install,
      StandardTestDispatcher(testScheduler),
    )

  @Test
  fun `pausing with nothing to pause is reported instead of shown as on`() =
    runVmTest {
      val vm = viewModel()
      advanceUntilIdle()
      spaces.suspendResult = Result.success(0)
      vm.setPersonalAppsSuspended(true)
      advanceUntilIdle()
      assertFalse(vm.isolation.value.contains(IsolationControl.SUSPEND_PERSONAL_APPS))
      assertEquals(DomainError.Unexpected("SUSPEND_NOTHING"), vm.isolationError.value)
    }

  @Test
  fun `a rename shows the name the phone stored`() =
    runVmTest {
      val vm = viewModel()
      advanceUntilIdle()
      var done = false
      vm.rename("  Office  ") { done = true }
      advanceUntilIdle()
      assertTrue(done)
      assertEquals("Office", vm.space.value.name)
    }

  @Test
  fun `apps load when the screen opens`() =
    runVmTest {
      packages.managedApps = listOf(mail)
      val vm = viewModel()
      advanceUntilIdle()
      val apps = vm.apps.value
      assertTrue(apps is UiState.Success)
      assertEquals(listOf(mail), (apps as UiState.Success).data)
    }

  @Test
  fun `adding an app ends installed once the profile has it`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val vm = viewModel()
      advanceUntilIdle()

      vm.addApp(mail)
      advanceUntilIdle()

      assertEquals(AppInstallState.Installed, vm.install.value[mail.packageName])
      assertTrue(bridge.enabledSystemApps.isEmpty())
    }

  @Test
  fun `adding an app reports a timed out install honestly`() =
    runVmTest {
      packages.addedInProfile = false
      val vm = viewModel()
      advanceUntilIdle()

      vm.addApp(mail)
      advanceUntilIdle()

      assertEquals(AppInstallState.TimedOut, vm.install.value[mail.packageName])
    }

  @Test
  fun `adding an app fails when the profile does not answer`() =
    runVmTest {
      bridge.answers = false
      val vm = viewModel()
      advanceUntilIdle()

      vm.addApp(mail)
      advanceUntilIdle()

      assertEquals(
        AppInstallState.Failed(DomainError.BridgeUnreachable),
        vm.install.value[mail.packageName],
      )
    }

  @Test
  fun `cloning reports installed only once the app is really in the space`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val vm = viewModel()
      advanceUntilIdle()

      vm.cloneApp(mail)
      advanceUntilIdle()

      assertEquals(CloneState.Installed(mail.packageName), vm.clone.value)
      assertEquals(listOf(mail.packageName), bridge.clonedPackages)
    }

  @Test
  fun `cloning that never lands is reported as a timeout`() =
    runVmTest {
      packages.addedInProfile = false
      val vm = viewModel()
      advanceUntilIdle()

      vm.cloneApp(mail)
      advanceUntilIdle()

      assertEquals(
        CloneState.Failed(mail.packageName, DomainError.CloneTimedOut),
        vm.clone.value,
      )
    }

  @Test
  fun `a clone android refuses is reported as unsupported`() =
    runVmTest {
      bridge.cloneResult =
        com.vex.multispace.domain.gateway.BridgeResult
          .Error(DomainError.CloneUnsupported)
      val vm = viewModel()
      advanceUntilIdle()

      vm.cloneApp(mail)
      advanceUntilIdle()

      assertEquals(CloneState.Unsupported(mail.packageName), vm.clone.value)
    }

  @Test
  fun `google setup reports the store ready when the space takes it`() =
    runVmTest {
      bridge.enableGoogleResult =
        com.vex.multispace.domain.gateway.BridgeResult
          .Success(true)
      val vm = viewModel()
      advanceUntilIdle()

      vm.setUpGoogle()
      advanceUntilIdle()

      assertEquals(GoogleSetup.StoreReady, vm.google.value)
    }

  @Test
  fun `google setup reports a missing store when the phone has none`() =
    runVmTest {
      bridge.enableGoogleResult =
        com.vex.multispace.domain.gateway.BridgeResult
          .Success(false)
      val vm = viewModel()
      advanceUntilIdle()

      vm.setUpGoogle()
      advanceUntilIdle()

      assertEquals(GoogleSetup.StoreMissing, vm.google.value)
    }

  @Test
  fun `google setup reports a failure when the profile does not answer`() =
    runVmTest {
      bridge.answers = false
      val vm = viewModel()
      advanceUntilIdle()

      vm.setUpGoogle()
      advanceUntilIdle()

      assertEquals(
        GoogleSetup.Failed(DomainError.BridgeUnreachable),
        vm.google.value,
      )
    }

  @Test
  fun `pausing the profile follows the state the device reports`() =
    runVmTest {
      spaces.pausedResult = Result.success(true)
      val vm = viewModel()
      advanceUntilIdle()

      vm.setPaused(true)
      advanceUntilIdle()

      assertTrue(vm.space.value.isPaused)
      assertEquals(false, vm.space.value.isActive)
      assertEquals(UiState.Success(emptyList<SpaceApp>()), vm.apps.value)
    }

  @Test
  fun `a refused wipe keeps the space and shows the error`() =
    runVmTest {
      bridge.wipeResult = BridgeResult.Error(DomainError.SecurityDenied)
      val vm = viewModel()
      advanceUntilIdle()

      vm.delete()
      advanceUntilIdle()

      assertEquals(false, vm.deleted.value)
      assertEquals(DomainError.SecurityDenied, vm.error.value)
    }

  @Test
  fun `the switches show what the space reports back`() =
    runVmTest {
      bridge.isolationState =
        setOf(IsolationControl.CONTACT_SEARCH.name, IsolationControl.CALLER_ID.name)
      val vm = viewModel()
      advanceUntilIdle()
      assertEquals(
        setOf(IsolationControl.CONTACT_SEARCH, IsolationControl.CALLER_ID),
        vm.isolation.value,
      )
    }

  @Test
  fun `a space that cannot answer keeps the switches empty`() =
    runVmTest {
      bridge.answers = false
      val vm = viewModel()
      advanceUntilIdle()
      assertTrue(vm.isolation.value.isEmpty())
    }

  @Test
  fun `the install record itself carries the end state`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val runners = runners()
      val vm = viewModel(runners)
      advanceUntilIdle()

      vm.addApp(mail)
      advanceUntilIdle()

      // The key the screen files an install under: the space, then the package.
      val key = "install:${managed.id}:${mail.packageName}"
      assertEquals(OperationRecord(AppInstallState.Installed, finished = true), runners.install.record(key))
      assertEquals(AppInstallState.Installed, vm.install.value[mail.packageName])
    }

  @Test
  fun `an install that lands while the screen is gone is shown when the screen comes back`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val runners = runners()
      val first = viewModel(runners)
      advanceUntilIdle()

      first.addApp(mail)
      advanceUntilIdle()

      // The user left the screen; a new one reads the same record instead of showing nothing.
      val second = viewModel(runners)
      advanceUntilIdle()
      assertEquals(AppInstallState.Installed, second.install.value[mail.packageName])
    }

  @Test
  fun `a clone that finished is shown to the next screen that opens`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val runners = runners()
      val first = viewModel(runners)
      advanceUntilIdle()

      first.cloneApp(mail)
      advanceUntilIdle()

      val second = viewModel(runners)
      advanceUntilIdle()
      assertEquals(CloneState.Installed(mail.packageName), second.clone.value)
    }

  @Test
  fun `forgetting a finished clone clears the row`() =
    runVmTest {
      packages.addedInProfile = true
      packages.managedApps = listOf(mail)
      val vm = viewModel()
      advanceUntilIdle()

      vm.cloneApp(mail)
      advanceUntilIdle()
      vm.resetClone()
      advanceUntilIdle()

      assertEquals(CloneState.Idle, vm.clone.value)
    }
}
