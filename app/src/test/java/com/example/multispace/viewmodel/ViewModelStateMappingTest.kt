package com.example.multispace.viewmodel

import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceApp
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.BlockedReason
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.TargetSpaceKind
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.SpaceCreationRepository
import com.example.multispace.domain.repository.SpaceRepository
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeSpaceGateway
import com.example.multispace.ui.viewmodel.CreateSpaceViewModel
import com.example.multispace.ui.viewmodel.SpaceDetailUiContent
import com.example.multispace.ui.viewmodel.SpaceDetailViewModel
import com.example.multispace.ui.viewmodel.SpacesNotice
import com.example.multispace.ui.viewmodel.SpacesUiContent
import com.example.multispace.ui.viewmodel.SpacesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelStateMappingTest {

  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setup() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun test_spacesViewModelMapsEmptyAndSuccessStates() = runTest(dispatcher) {
    val spaceGateway = FakeSpaceGateway().apply {
      spacesResult = Result.success(emptyList())
    }
    val vm = SpacesViewModel(SpaceRepository(spaceGateway, FakePackageGateway(), FakeProfileBridge()))
    advanceUntilIdle()
    assertTrue(vm.uiState.value is UiState.Empty)

    val space =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
        appCount = 4,
      )
    spaceGateway.spacesResult = Result.success(listOf(space))
    vm.refresh()
    advanceUntilIdle()

    val state = vm.uiState.value
    assertTrue(state is UiState.Success)
    assertEquals(listOf(space), (state as UiState.Success<SpacesUiContent>).data.spaces)
  }

  @Test
  fun test_spacesViewModelSurfacesErrorOnLoadFailure() = runTest(dispatcher) {
    val spaceGateway = FakeSpaceGateway().apply {
      spacesResult = Result.failure(DomainException(DomainError.SecurityDenied))
    }
    val vm = SpacesViewModel(SpaceRepository(spaceGateway, FakePackageGateway(), FakeProfileBridge()))
    advanceUntilIdle()

    assertEquals(UiState.Error(DomainError.SecurityDenied), vm.uiState.value)
  }

  @Test
  fun test_spacesViewModelSetsSwitchNoticeWhenSwitchUnverified() = runTest(dispatcher) {
    val extra =
      SpaceItem(
        id = "user_12",
        userSerial = 12L,
        type = SpaceType.EXTRA_USER,
        name = "Second Space",
        isActive = false,
      )
    val spaceGateway = FakeSpaceGateway().apply {
      spacesResult = Result.success(listOf(extra))
      switchResultOverride = Result.success(false)
    }
    val vm = SpacesViewModel(SpaceRepository(spaceGateway, FakePackageGateway(), FakeProfileBridge()))
    advanceUntilIdle()

    vm.switchToSpace(extra)
    advanceUntilIdle()

    val content = (vm.uiState.value as UiState.Success<SpacesUiContent>).data
    assertEquals(SpacesNotice.SwitchNeedsSystemUi, content.notice)
  }

  @Test
  fun test_spacesViewModelSetsPauseNoticeWhenQuietModeDiffersFromTarget() = runTest(dispatcher) {
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
        isPaused = false,
      )
    val spaceGateway = FakeSpaceGateway().apply {
      spacesResult = Result.success(listOf(managed))
      quietModeResultOverride = Result.success(false) // tried to pause (target=true), still false
    }
    val vm = SpacesViewModel(SpaceRepository(spaceGateway, FakePackageGateway(), FakeProfileBridge()))
    advanceUntilIdle()

    vm.toggleManagedPause(currentlyPaused = false)
    advanceUntilIdle()

    val content = (vm.uiState.value as UiState.Success<SpacesUiContent>).data
    assertEquals(SpacesNotice.PauseNeedsSystemUi, content.notice)
  }

  @Test
  fun test_createSpaceViewModelMapsDeviceOwnerBlockedState() = runTest(dispatcher) {
    val spaceGateway = FakeSpaceGateway().apply {
      environment = environment.copy(isDeviceOwner = false)
    }
    val repo = SpaceCreationRepository(spaceGateway, FakeProfileBridge(), pollIntervalMs = 1L)
    val vm = CreateSpaceViewModel(repo)
    vm.startCheck()
    advanceUntilIdle()

    vm.createExtraSpace("Personal 2")
    advanceUntilIdle()

    val state = vm.uiState.value
    assertTrue(state is UiState.Success)
    assertEquals(
      SpaceCreationState.Blocked(TargetSpaceKind.EXTRA_USER, BlockedReason.DEVICE_OWNER_REQUIRED),
      (state as UiState.Success<SpaceCreationState>).data,
    )
  }

  @Test
  fun test_spaceDetailViewModelFiltersPersonalAppsBySearchQuery() = runTest(dispatcher) {
    val spaceGateway = FakeSpaceGateway()
    val packageGateway = FakePackageGateway().apply {
      managedAppsResult =
        Result.success(listOf(SpaceApp("org.signal", "Signal", isSystemApp = false)))
      primaryAppsResult =
        Result.success(
          listOf(
            AppEntry("com.whatsapp", "WhatsApp", isSystemApp = false, isCloned = false),
            AppEntry("org.telegram", "Telegram", isSystemApp = false, isCloned = false),
          ),
        )
    }
    val bridge = FakeProfileBridge()
    val spaceRepo = SpaceRepository(spaceGateway, packageGateway, bridge)
    val cloneRepo = CloneRepository(spaceGateway, packageGateway, bridge, verificationTimeoutMs = 50L)
    val space =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val vm = SpaceDetailViewModel(space, spaceRepo, cloneRepo, "com.vex.multispace")
    advanceUntilIdle()

    vm.updateSearch("tele")
    advanceUntilIdle()

    val content = (vm.uiState.value as UiState.Success<SpaceDetailUiContent>).data
    assertEquals(1, content.installedApps.size)
    assertEquals(1, content.filteredPersonalApps.size)
    assertEquals("org.telegram", content.filteredPersonalApps.first().packageName)
  }
}
