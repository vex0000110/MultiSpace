package com.example.multispace.domain

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeSpaceGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneRepositoryTest {

  private fun createSut(): Triple<CloneRepository, FakeSpaceGateway, FakePackageGateway> {
    val spaceGateway = FakeSpaceGateway()
    val packageGateway = FakePackageGateway()
    val bridge = FakeProfileBridge()
    val repo =
      CloneRepository(
        spaceGateway = spaceGateway,
        packageGateway = packageGateway,
        bridge = bridge,
        verificationTimeoutMs = 50L,
      )
    return Triple(repo, spaceGateway, packageGateway)
  }

  @Test
  fun test_startCloneReturnsInstalledImmediatelyWhenAlreadyPresent() = runTest {
    val (repo, _, packageGateway) = createSut()
    packageGateway.installedManagedPackages.add("org.example.app")

    val state = repo.startClone("org.example.app")

    assertEquals(CloneFlowState.Installed, state)
    assertEquals(CloneFlowState.Installed, repo.cloneFlows.value["org.example.app"])
  }

  @Test
  fun test_startCloneFailsWithProfilePausedWhenQuietModeOn() = runTest {
    val (repo, spaceGateway, _) = createSut()
    spaceGateway.managedPaused = true

    val state = repo.startClone("org.example.app")

    assertEquals(CloneFlowState.Failed(DomainError.ProfilePaused), state)
  }

  @Test
  fun test_startCloneEnablesSystemAppAndVerifiesInstallation() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val packageGateway = FakePackageGateway().apply {
      systemPackages.add("com.android.calculator2")
    }
    val bridge = FakeProfileBridge().apply {
      onEnableSystemApp = { pkg -> packageGateway.installedManagedPackages.add(pkg) }
    }
    val repo = CloneRepository(spaceGateway, packageGateway, bridge, verificationTimeoutMs = 50L)

    val state = repo.startClone("com.android.calculator2")

    assertEquals(CloneFlowState.Installed, state)
  }

  @Test
  fun test_startCloneLaunchesPlayStoreAndWaitsForUser() = runTest {
    val (repo, _, _) = createSut()

    val state = repo.startClone("org.example.app")

    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.PLAY_STORE), state)
  }

  @Test
  fun test_startCloneFallsBackToManualWhenPlayStoreUnavailable() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val packageGateway = FakePackageGateway()
    val bridge = FakeProfileBridge().apply {
      playStoreResult = BridgeResult.Error(DomainError.PlayStoreUnavailable)
    }
    val repo = CloneRepository(spaceGateway, packageGateway, bridge, verificationTimeoutMs = 50L)

    val state = repo.startClone("org.example.app")

    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.MANUAL_FALLBACK), state)
  }

  @Test
  fun test_checkAgainReturnsTimedOutWhenAppNeverAppears() = runTest {
    val (repo, _, packageGateway) = createSut()
    packageGateway.awaitAddedResult = false

    val waiting = repo.startClone("org.example.app")
    assertTrue(waiting is CloneFlowState.WaitingForUser)

    val afterCheck = repo.checkAgain("org.example.app")
    assertEquals(CloneFlowState.TimedOut, afterCheck)
  }

  @Test
  fun test_removeManagedAppRejectsSystemApp() = runTest {
    val (repo, _, packageGateway) = createSut()
    packageGateway.systemPackages.add("com.android.settings")

    val result = repo.removeManagedApp("com.android.settings")

    assertTrue(result.isFailure)
    val err = (result.exceptionOrNull() as DomainException).domainError
    assertEquals(DomainError.SystemAppCannotUninstall, err)
  }

  @Test
  fun test_removeManagedAppReturnsTrueOnlyWhenVerifiedRemoved() = runTest {
    val spaceGateway = FakeSpaceGateway()
    val packageGateway = FakePackageGateway().apply {
      installedManagedPackages.add("org.example.app")
      awaitRemovedResult = false
    }
    val bridge = FakeProfileBridge()
    val repo = CloneRepository(spaceGateway, packageGateway, bridge, verificationTimeoutMs = 50L)

    val notRemoved = repo.removeManagedApp("org.example.app")
    assertTrue(notRemoved.isSuccess)
    assertFalse(notRemoved.getOrThrow())
    assertEquals("org.example.app", bridge.lastUninstalledPackage)

    packageGateway.awaitRemovedResult = true
    val removed = repo.removeManagedApp("org.example.app")
    assertTrue(removed.isSuccess)
    assertTrue(removed.getOrThrow())
  }
}
