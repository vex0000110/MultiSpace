package com.example.multispace.domain

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceEnvironment
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceNameRules
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.SpaceCreationEvent
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.SpaceCreationStateMachine
import com.example.multispace.domain.repository.SpaceCreationRepository
import com.example.multispace.domain.repository.SpaceRepository
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeSpaceGateway
import com.example.multispace.ui.viewmodel.SpaceDetailUiContent
import com.example.multispace.ui.viewmodel.SpaceDetailViewModel
import com.example.multispace.ui.viewmodel.SpacesViewModel
import com.example.multispace.domain.repository.CloneRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuditRegressionTest {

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
  fun test_spaceNameRulesStripsControlAndBidiCharsAndPreservesArabic() {
    val dirty = "  \u202Eمساحة\n\tالعمل\u200F  "
    assertEquals("مساحة العمل", SpaceNameRules.sanitize(dirty))
    assertNull(SpaceNameRules.sanitize("\u202E\u200F\n\t"))
    assertNull(SpaceNameRules.sanitize("م".repeat(SpaceNameRules.MAX_LENGTH + 1)))
  }

  @Test
  fun test_agentPingResultIgnoredOutsideProvisioningStates() {
    val env =
      SpaceEnvironment(
        featureManagedUsers = true,
        hasManagedProfile = false,
        bridgeAnswered = false,
        isManagedPaused = false,
        provisioningAllowed = true,
        disallowAddManaged = false,
        isDeviceOwner = true,
        maxUsersReached = false,
      )

    val fromChecking =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.Checking,
        SpaceCreationEvent.AgentPingResult(reachable = true),
      )
    assertEquals(SpaceCreationState.Checking, fromChecking)

    val fromReady =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.ReadyToChoose(env),
        SpaceCreationEvent.AgentPingResult(reachable = true),
      )
    assertEquals(SpaceCreationState.ReadyToChoose(env), fromReady)

    val fromExtra =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.CreatingExtraUser("Second"),
        SpaceCreationEvent.AgentPingResult(reachable = true),
      )
    assertEquals(SpaceCreationState.CreatingExtraUser("Second"), fromExtra)
  }

  @Test
  fun test_deleteManagedSpaceSucceedsWhenWipeKillsBridgeAndProfileDisappears() = runTest {
    val spaceGateway = FakeSpaceGateway().apply { managedPresent = false }
    val bridge = FakeProfileBridge().apply { wipeResult = BridgeResult.Unreachable }
    val repo =
      SpaceRepository(
        spaceGateway = spaceGateway,
        packageGateway = FakePackageGateway(),
        bridge = bridge,
        wipeVerifyAttempts = 3,
        wipeVerifyDelayMs = 1L,
      )
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val result = repo.deleteSpace(managed)
    assertTrue(result.isSuccess)
  }

  @Test
  fun test_deleteManagedSpaceFailsWhenWipeUnreachableAndProfileStillPresent() = runTest {
    val spaceGateway = FakeSpaceGateway().apply { managedPresent = true }
    val bridge = FakeProfileBridge().apply { wipeResult = BridgeResult.Unreachable }
    val repo =
      SpaceRepository(
        spaceGateway = spaceGateway,
        packageGateway = FakePackageGateway(),
        bridge = bridge,
        wipeVerifyAttempts = 2,
        wipeVerifyDelayMs = 1L,
      )
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val result = repo.deleteSpace(managed)
    assertTrue(result.isFailure)
    assertEquals(
      DomainError.BridgeUnreachable,
      (result.exceptionOrNull() as DomainException).domainError,
    )
  }

  @Test
  fun test_spacesViewModelClearNoticeDoesNotOverwriteErrorState() = runTest(dispatcher) {
    val spaceGateway = FakeSpaceGateway().apply {
      spacesResult = Result.failure(DomainException(DomainError.SecurityDenied))
    }
    val vm = SpacesViewModel(SpaceRepository(spaceGateway, FakePackageGateway(), FakeProfileBridge()))
    advanceUntilIdle()
    assertEquals(UiState.Error(DomainError.SecurityDenied), vm.uiState.value)

    vm.clearNotice()
    advanceUntilIdle()
    assertEquals(UiState.Error(DomainError.SecurityDenied), vm.uiState.value)
  }

  @Test
  fun test_spaceDetailViewModelDetectsExternallyDeletedExtraUser() = runTest(dispatcher) {
    val extra =
      SpaceItem(
        id = "user_15",
        userSerial = 15L,
        type = SpaceType.EXTRA_USER,
        name = "Travel",
        isActive = false,
      )
    val spaceGateway = FakeSpaceGateway().apply { spacesResult = Result.success(emptyList()) }
    val pkgGateway = FakePackageGateway()
    val bridge = FakeProfileBridge()
    val vm =
      SpaceDetailViewModel(
        initialSpace = extra,
        spaceRepository = SpaceRepository(spaceGateway, pkgGateway, bridge),
        cloneRepository = CloneRepository(spaceGateway, pkgGateway, bridge, verificationTimeoutMs = 50L),
        ownPackageName = "com.vex.multispace",
      )
    advanceUntilIdle()

    val state = vm.uiState.value as UiState.Success<SpaceDetailUiContent>
    assertTrue(state.data.spaceDeleted)
  }

  @Test
  fun test_spaceDetailViewModelRenameStoresSanitizedName() = runTest(dispatcher) {
    val extra =
      SpaceItem(
        id = "user_16",
        userSerial = 16L,
        type = SpaceType.EXTRA_USER,
        name = "Old",
        isActive = false,
      )
    val spaceGateway = FakeSpaceGateway().apply { spacesResult = Result.success(listOf(extra)) }
    val pkgGateway = FakePackageGateway()
    val bridge = FakeProfileBridge()
    val vm =
      SpaceDetailViewModel(
        initialSpace = extra,
        spaceRepository = SpaceRepository(spaceGateway, pkgGateway, bridge),
        cloneRepository = CloneRepository(spaceGateway, pkgGateway, bridge, verificationTimeoutMs = 50L),
        ownPackageName = "com.vex.multispace",
      )
    advanceUntilIdle()

    vm.renameSpace("  \u202EWork\t\n2\u200F  ")
    advanceUntilIdle()

    val state = vm.uiState.value as UiState.Success<SpaceDetailUiContent>
    assertEquals("Work 2", state.data.space.name)
    assertEquals("Work 2", spaceGateway.extraUserLabels[16L])
  }

  @Test
  fun test_createExtraSpaceRejectsControlOnlyName() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val creationRepo =
      SpaceCreationRepository(
        spaceGateway = spaceGateway,
        bridge = FakeProfileBridge(),
        pollIntervalMs = 1L,
        agentWaitMaxPolls = 2,
      )
    creationRepo.checkEnvironment()

    val state = creationRepo.createExtraSpace("\u202E\u200F\n\t")

    assertTrue(state is SpaceCreationState.Failed)
    assertEquals("INVALID_NAME", (state as SpaceCreationState.Failed).detailCode)
    assertTrue(spaceGateway.createdExtraUsers.isEmpty())
  }
}
