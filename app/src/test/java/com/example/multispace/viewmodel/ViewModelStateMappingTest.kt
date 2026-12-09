package com.example.multispace.viewmodel

import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.ProvisioningRepository
import com.example.multispace.domain.repository.TokenRepository
import com.example.multispace.fakes.FakeAdminAuthGateway
import com.example.multispace.fakes.FakeClock
import com.example.multispace.fakes.FakeDiagnosticsGateway
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeProfileGateway
import com.example.multispace.fakes.FakeTokenGateway
import com.example.multispace.ui.viewmodel.AdminAuthViewModel
import com.example.multispace.ui.viewmodel.AdminGateUiState
import com.example.multispace.ui.viewmodel.AdminInputError
import com.example.multispace.ui.viewmodel.AppsUiContent
import com.example.multispace.ui.viewmodel.AppsViewModel
import com.example.multispace.ui.viewmodel.ClonesNotice
import com.example.multispace.ui.viewmodel.ClonesUiContent
import com.example.multispace.ui.viewmodel.ClonesViewModel
import com.example.multispace.ui.viewmodel.SettingsFeedback
import com.example.multispace.ui.viewmodel.SettingsUiContent
import com.example.multispace.ui.viewmodel.SettingsViewModel
import com.example.multispace.ui.viewmodel.SetupUiContent
import com.example.multispace.ui.viewmodel.SetupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelStateMappingTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setupMainDispatcher() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDownMainDispatcher() {
    Dispatchers.resetMain()
  }

  @Test
  fun adminAuthViewModelValidatesSetupAndUnlocksOnMatchingPin() {
    val vm = AdminAuthViewModel(FakeAdminAuthGateway(), FakeDiagnosticsGateway())
    assertTrue(vm.state.value is AdminGateUiState.SetupRequired)

    vm.setupPin("123", "123")
    assertEquals(AdminGateUiState.SetupRequired(AdminInputError.TOO_SHORT), vm.state.value)

    vm.setupPin("123456", "654321")
    assertEquals(AdminGateUiState.SetupRequired(AdminInputError.MISMATCH), vm.state.value)

    vm.setupPin("123456", "123456")
    assertEquals(AdminGateUiState.Unlocked, vm.state.value)
  }

  @Test
  fun adminAuthViewModelHandlesWrongPinAndLockoutCooldown() {
    val auth = FakeAdminAuthGateway().apply { setupAdminPin("999999") }
    val vm = AdminAuthViewModel(auth, FakeDiagnosticsGateway())
    assertEquals(AdminGateUiState.Locked(), vm.state.value)

    repeat(4) {
      vm.unlock("111111")
      assertEquals(AdminGateUiState.Locked(AdminInputError.WRONG_PIN, 0L), vm.state.value)
    }

    vm.unlock("111111")
    assertEquals(AdminGateUiState.Locked(AdminInputError.LOCKED_OUT, 30L), vm.state.value)
  }

  @Test
  fun setupViewModelTracksIntroStepsBackNavigationAndSkip() = runTest {
    val provRepo = ProvisioningRepository(FakeProfileGateway(), FakeProfileBridge(), FakeDiagnosticsGateway(), 1L, 2)
    val vm = SetupViewModel(provRepo)

    assertEquals(0, (vm.uiState.value as UiState.Success<SetupUiContent>).data.introStep)
    vm.nextIntroStep()
    assertEquals(1, (vm.uiState.value as UiState.Success<SetupUiContent>).data.introStep)
    assertTrue(vm.previousIntroStep())
    assertEquals(0, (vm.uiState.value as UiState.Success<SetupUiContent>).data.introStep)
    assertFalse(vm.previousIntroStep())

    vm.skipToPreCheck()
    advanceUntilIdle()
    val afterSkip = (vm.uiState.value as UiState.Success<SetupUiContent>).data
    assertEquals(3, afterSkip.introStep)
    assertEquals(ProvisioningState.Ready, afterSkip.provisioningState)
  }

  @Test
  fun setupViewModelMapsResumeFailureToResumeFeedbackFlag() = runTest {
    val profileGw = FakeProfileGateway().apply {
      hasManagedProfile = true
      isPaused = true
      resumeThrowsSecurity = true
    }
    val provRepo = ProvisioningRepository(profileGw, FakeProfileBridge(), FakeDiagnosticsGateway(), 1L, 2)
    val vm = SetupViewModel(provRepo)

    vm.startPreCheck()
    advanceUntilIdle()
    assertEquals(
      ProvisioningState.Paused,
      (vm.uiState.value as UiState.Success<SetupUiContent>).data.provisioningState,
    )

    vm.attemptResumePaused()
    advanceUntilIdle()
    assertTrue((vm.uiState.value as UiState.Success<SetupUiContent>).data.resumeFeedbackFailed)
  }

  @Test
  fun appsViewModelMapsEmptyAndErrorStates() = runTest {
    val pkgGw = FakePackageGateway().apply { primaryAppsResult = Result.success(emptyList()) }
    val cloneRepo = CloneRepository(FakeProfileGateway(), pkgGw, FakeProfileBridge(), FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val vm = AppsViewModel(cloneRepo, "com.example.multispace")

    advanceUntilIdle()
    assertTrue(vm.uiState.value is UiState.Empty)

    pkgGw.primaryAppsResult = Result.failure(com.example.multispace.domain.repository.DomainException(DomainError.SecurityDenied))
    vm.refreshApps(showLoading = true)
    advanceUntilIdle()
    assertEquals(UiState.Error(DomainError.SecurityDenied), vm.uiState.value)
  }

  @Test
  fun appsViewModelFiltersBySearchQuery() = runTest {
    val pkgGw = FakePackageGateway().apply {
      primaryAppsResult =
        Result.success(
          listOf(
            AppEntry("com.alpha.mail", "Alpha Mail", isSystemApp = false, isCloned = false),
            AppEntry("com.beta.notes", "Beta Notes", isSystemApp = false, isCloned = true),
          ),
        )
    }
    val cloneRepo = CloneRepository(FakeProfileGateway(), pkgGw, FakeProfileBridge(), FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val vm = AppsViewModel(cloneRepo, "com.example.multispace")

    advanceUntilIdle()
    vm.updateSearch("beta")
    val content = (vm.uiState.value as UiState.Success<AppsUiContent>).data
    assertEquals(1, content.filteredApps.size)
    assertEquals("com.beta.notes", content.filteredApps.first().packageName)
  }

  @Test
  fun clonesViewModelMapsEmptyAndPartialFreezeNotice() = runTest {
    val pkgGw = FakePackageGateway()
    val bridge = FakeProfileBridge().apply { suspendFailedPackages = listOf("com.sys.one") }
    val cloneRepo = CloneRepository(FakeProfileGateway(), pkgGw, bridge, FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val tokenRepo = TokenRepository(FakeProfileGateway(), pkgGw, bridge, FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val vm = ClonesViewModel(cloneRepo, tokenRepo)

    advanceUntilIdle()
    assertTrue(vm.uiState.value is UiState.Empty)

    pkgGw.workApps.addAll(
      listOf(
        CloneApp("com.user.one", "User One", isSystemApp = false, isSuspended = false),
        CloneApp("com.sys.one", "Sys One", isSystemApp = true, isSuspended = false),
      ),
    )
    vm.refresh(showLoading = false)
    advanceUntilIdle()
    vm.freezeAll(true)
    advanceUntilIdle()

    val notice = (vm.uiState.value as UiState.Success<ClonesUiContent>).data.notice
    assertTrue(notice is ClonesNotice.BatchFreezeDone)
    assertEquals(listOf("com.sys.one"), (notice as ClonesNotice.BatchFreezeDone).result.failedPackages)
  }

  @Test
  fun clonesViewModelFlagsSystemAppRemovalWithNotice() = runTest {
    val pkgGw = FakePackageGateway().apply {
      workApps.add(CloneApp("com.sys.cam", "Camera", isSystemApp = true, isSuspended = false))
    }
    val cloneRepo = CloneRepository(FakeProfileGateway(), pkgGw, FakeProfileBridge(), FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val tokenRepo = TokenRepository(FakeProfileGateway(), pkgGw, FakeProfileBridge(), FakeTokenGateway(), FakeClock(), FakeDiagnosticsGateway())
    val vm = ClonesViewModel(cloneRepo, tokenRepo)

    advanceUntilIdle()
    val clone = (vm.uiState.value as UiState.Success<ClonesUiContent>).data.clones.first()
    vm.removeClone(clone)

    val notice = (vm.uiState.value as UiState.Success<ClonesUiContent>).data.notice
    assertEquals(ClonesNotice.SystemAppCannotUninstall, notice)
  }

  @Test
  fun settingsViewModelMapsQuietModeRestrictionToManualFallbackAndVerifiesRealState() = runTest {
    val profileGw = FakeProfileGateway().apply {
      hasManagedProfile = true
      isPaused = false
      resumeThrowsSecurity = true
    }
    val vm =
      SettingsViewModel(
        profileGw,
        FakePackageGateway(),
        FakeProfileBridge(),
        FakeAdminAuthGateway(),
        FakeDiagnosticsGateway(),
      )

    advanceUntilIdle()
    vm.togglePause(true)
    advanceUntilIdle()

    val data = (vm.uiState.value as UiState.Success<SettingsUiContent>).data
    assertFalse(data.isPaused)
    assertEquals(SettingsFeedback.PAUSE_MANUAL_FALLBACK, data.feedback)
  }
}
