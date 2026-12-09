package com.example.multispace.domain

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.provisioning.BlockedReason
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.TargetSpaceKind
import com.example.multispace.domain.repository.SpaceCreationRepository
import com.example.multispace.domain.repository.SpaceRepository
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeSpaceGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceRepositoryAndCreationTest {

  @Test
  fun test_renameManagedSpaceUpdatesGatewayOnlyAfterBridgeSuccess() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val bridge = FakeProfileBridge().apply {
      renameResult = BridgeResult.Unreachable
    }
    val repo = SpaceRepository(spaceGateway, FakePackageGateway(), bridge)
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val failed = repo.renameSpace(managed, "Isolated")
    assertTrue(failed.isFailure)
    assertEquals("MultiSpace", spaceGateway.managedName)

    bridge.renameResult = BridgeResult.Success(Unit)
    val succeeded = repo.renameSpace(managed, "  Isolated  ")
    assertTrue(succeeded.isSuccess)
    assertEquals("Isolated", spaceGateway.managedName)
    assertEquals("Isolated", bridge.lastRenamedTo)
  }

  @Test
  fun test_renameSpaceRejectsBlankOrOverlongNames() = runTest {
    val repo = SpaceRepository(FakeSpaceGateway(), FakePackageGateway(), FakeProfileBridge())
    val extra =
      SpaceItem(
        id = "user_11",
        userSerial = 11L,
        type = SpaceType.EXTRA_USER,
        name = "Travel",
        isActive = false,
      )

    val blank = repo.renameSpace(extra, "   ")
    assertEquals(
      DomainError.InvalidInput("name"),
      (blank.exceptionOrNull() as DomainException).domainError,
    )

    val overlong = repo.renameSpace(extra, "A".repeat(41))
    assertEquals(
      DomainError.InvalidInput("name"),
      (overlong.exceptionOrNull() as DomainException).domainError,
    )
    assertNull(FakeSpaceGateway().extraUserLabels[11L])
  }

  @Test
  fun test_switchToSpaceRejectsManagedProfileWithUserSwitchFailed() = runTest {
    val repo = SpaceRepository(FakeSpaceGateway(), FakePackageGateway(), FakeProfileBridge())
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val res = repo.switchToSpace(managed)
    assertTrue(res.isFailure)
    assertEquals(
      DomainError.UserSwitchFailed,
      (res.exceptionOrNull() as DomainException).domainError,
    )
  }

  @Test
  fun test_deleteManagedSpaceReturnsBridgeUnreachableWhenWipeBlocked() = runTest {
    val spaceGateway = FakeSpaceGateway().apply { managedPresent = true }
    val bridge = FakeProfileBridge().apply { wipeResult = BridgeResult.Unreachable }
    val repo = SpaceRepository(spaceGateway, FakePackageGateway(), bridge)
    val managed =
      SpaceItem(
        id = "managed_profile",
        userSerial = 10L,
        type = SpaceType.MANAGED_PROFILE,
        name = "Work",
        isActive = true,
      )

    val res = repo.deleteSpace(managed)
    assertTrue(res.isFailure)
    assertEquals(
      DomainError.BridgeUnreachable,
      (res.exceptionOrNull() as DomainException).domainError,
    )
  }

  @Test
  fun test_createExtraSpaceTrimsNameAndSucceedsForDeviceOwner() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val creationRepo =
      SpaceCreationRepository(
        spaceGateway = spaceGateway,
        bridge = FakeProfileBridge(),
        pollIntervalMs = 1L,
        agentWaitMaxPolls = 2,
      )
    creationRepo.checkEnvironment()

    val state = creationRepo.createExtraSpace("  Finance  ")

    assertEquals(SpaceCreationState.Created(TargetSpaceKind.EXTRA_USER), state)
    assertEquals(1, spaceGateway.createdExtraUsers.size)
    assertEquals("Finance", spaceGateway.createdExtraUsers.first().name)
  }

  @Test
  fun test_createExtraSpaceReturnsBlockedWhenDeviceOwnerMissing() = runTest {
    val spaceGateway = FakeSpaceGateway().apply {
      environment = environment.copy(isDeviceOwner = false)
    }
    val creationRepo =
      SpaceCreationRepository(
        spaceGateway = spaceGateway,
        bridge = FakeProfileBridge(),
        pollIntervalMs = 1L,
        agentWaitMaxPolls = 2,
      )
    creationRepo.checkEnvironment()

    val state = creationRepo.createExtraSpace("Finance")

    assertEquals(
      SpaceCreationState.Blocked(TargetSpaceKind.EXTRA_USER, BlockedReason.DEVICE_OWNER_REQUIRED),
      state,
    )
    assertTrue(spaceGateway.createdExtraUsers.isEmpty())
  }

  @Test
  fun test_awaitAgentActivationRunsPostSetupAndCompletesOnPing() = runTest {
    val spaceGateway = FakeSpaceGateway().apply { managedName = "Work" }
    val bridge = FakeProfileBridge().apply { pingResult = BridgeResult.Success(true) }
    val creationRepo =
      SpaceCreationRepository(
        spaceGateway = spaceGateway,
        bridge = bridge,
        pollIntervalMs = 1L,
        agentWaitMaxPolls = 3,
      )
    creationRepo.checkEnvironment()
    creationRepo.selectManagedProfile()

    creationRepo.onSystemProvisioningResult(accepted = true)

    assertEquals(SpaceCreationState.Created(TargetSpaceKind.MANAGED_PROFILE), creationRepo.state.value)
    assertEquals(1, bridge.postSetupCalls)
  }
}
