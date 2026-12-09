package com.example.multispace.domain

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.DomainException
import com.example.multispace.fakes.FakeClock
import com.example.multispace.fakes.FakeDiagnosticsGateway
import com.example.multispace.fakes.FakePackageGateway
import com.example.multispace.fakes.FakeProfileBridge
import com.example.multispace.fakes.FakeProfileGateway
import com.example.multispace.fakes.FakeTokenGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneRepositoryTest {

  private fun createRepo(
    profileGateway: FakeProfileGateway = FakeProfileGateway(),
    packageGateway: FakePackageGateway = FakePackageGateway(),
    bridge: FakeProfileBridge = FakeProfileBridge(),
    tokenGateway: FakeTokenGateway = FakeTokenGateway(),
    clock: FakeClock = FakeClock(),
    diagnostics: FakeDiagnosticsGateway = FakeDiagnosticsGateway(),
    apkFallbackEnabled: Boolean = false,
  ): CloneRepository {
    return CloneRepository(
      profileGateway = profileGateway,
      packageGateway = packageGateway,
      bridge = bridge,
      tokenGateway = tokenGateway,
      clock = clock,
      diagnostics = diagnostics,
      apkFallbackEnabled = apkFallbackEnabled,
      verificationTimeoutMs = 50L,
    )
  }

  @Test
  fun cloneAlreadyInWorkProfileReturnsInstalledImmediately() = runTest {
    val pkgGateway = FakePackageGateway().apply {
      workApps.add(CloneApp("com.app.chat", "Chat", isSystemApp = false, isSuspended = false))
    }
    val repo = createRepo(packageGateway = pkgGateway)

    val state = repo.startClone("com.app.chat")
    assertEquals(CloneFlowState.Installed, state)
  }

  @Test
  fun cloneWhenProfilePausedFailsWithProfilePaused() = runTest {
    val profile = FakeProfileGateway().apply { isPaused = true }
    val repo = createRepo(profileGateway = profile)

    val state = repo.startClone("com.app.chat")
    assertEquals(CloneFlowState.Failed(DomainError.ProfilePaused), state)
  }

  @Test
  fun cloneSystemAppEnablesViaBridgeAndVerifiesViaLauncherApps() = runTest {
    val pkgGateway = FakePackageGateway().apply { systemPackages.add("com.android.camera") }
    val bridge = FakeProfileBridge().apply {
      onEnableSystemApp = { pkg ->
        pkgGateway.workApps.add(CloneApp(pkg, "Camera", isSystemApp = true, isSuspended = false))
      }
    }
    val repo = createRepo(packageGateway = pkgGateway, bridge = bridge)

    val state = repo.startClone("com.android.camera")
    assertEquals(CloneFlowState.Installed, state)
  }

  @Test
  fun cloneNormalAppOpensPlayStoreAndWaitsForUser() = runTest {
    val repo = createRepo()
    val state = repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.PLAY_STORE), state)
  }

  @Test
  fun clonePackageNeverAppearsInLauncherAppsReturnsTimedOutNotSuccess() = runTest {
    val pkgGateway = FakePackageGateway().apply { awaitAddResult = false }
    val repo = createRepo(packageGateway = pkgGateway)

    val waiting = repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.PLAY_STORE), waiting)

    val checkResult = repo.checkAgain("com.example.notes")
    assertEquals(CloneFlowState.TimedOut, checkResult)
  }

  @Test
  fun cloneSucceedsOnlyAfterLauncherAppsReportsPackageOnCheckAgain() = runTest {
    val pkgGateway = FakePackageGateway()
    val repo = createRepo(packageGateway = pkgGateway)

    repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.TimedOut, repo.checkAgain("com.example.notes"))

    pkgGateway.workApps.add(CloneApp("com.example.notes", "Notes", isSystemApp = false, isSuspended = false))
    assertEquals(CloneFlowState.Installed, repo.checkAgain("com.example.notes"))
  }

  @Test
  fun cloneWhenBridgeUnreachableReturnsBridgeUnreachable() = runTest {
    val bridge = FakeProfileBridge().apply {
      affiliatedResult = BridgeResult.Unreachable
    }
    val repo = createRepo(bridge = bridge)

    val state = repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.Failed(DomainError.BridgeUnreachable), state)
  }

  @Test
  fun cloneWhenPlayStoreDisabledAndFallbackOffShowsManualFallback() = runTest {
    val bridge = FakeProfileBridge().apply {
      playStoreResult = BridgeResult.Error(DomainError.PlayStoreUnavailable)
    }
    val repo = createRepo(bridge = bridge, apkFallbackEnabled = false)

    val state = repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.MANUAL_FALLBACK), state)
  }

  @Test
  fun cloneWhenPlayStoreDisabledAndFallbackOnUsesApkInstaller() = runTest {
    val bridge = FakeProfileBridge().apply {
      playStoreResult = BridgeResult.Error(DomainError.PlayStoreUnavailable)
    }
    val repo = createRepo(bridge = bridge, apkFallbackEnabled = true)

    val state = repo.startClone("com.example.notes")
    assertEquals(CloneFlowState.WaitingForUser(CloneMethod.APK_INSTALLER), state)
  }

  @Test
  fun cloneAffiliatedFastPathVerifiesViaLauncherApps() = runTest {
    val pkgGateway = FakePackageGateway()
    val bridge = FakeProfileBridge().apply {
      affiliatedResult = BridgeResult.Success(true)
    }
    pkgGateway.workApps.add(CloneApp("com.fast.app", "Fast", isSystemApp = false, isSuspended = false))
    val repo = createRepo(packageGateway = pkgGateway, bridge = bridge)

    val state = repo.startClone("com.fast.app")
    assertEquals(CloneFlowState.Installed, state)
  }

  @Test
  fun removeCloneRefusesSystemApp() = runTest {
    val pkgGateway = FakePackageGateway().apply { systemPackages.add("com.android.settings") }
    val repo = createRepo(packageGateway = pkgGateway)

    val res = repo.removeClone("com.android.settings")
    assertTrue(res.isFailure)
    assertEquals(
      DomainError.SystemAppCannotUninstall,
      (res.exceptionOrNull() as DomainException).domainError,
    )
  }

  @Test
  fun removeCloneVerifiesViaLauncherAppsAndClearsToken() = runTest {
    val pkgGateway = FakePackageGateway().apply {
      workApps.add(CloneApp("com.app.one", "One", isSystemApp = false, isSuspended = false))
    }
    val tokenGw = FakeTokenGateway().apply {
      setTokenGatingEnabled("com.app.one", true)
    }
    val bridge = FakeProfileBridge().apply {
      onRequestUninstall = { pkg ->
        pkgGateway.workApps.removeAll { it.packageName == pkg }
      }
    }
    val repo = createRepo(packageGateway = pkgGateway, bridge = bridge, tokenGateway = tokenGw)

    val res = repo.removeClone("com.app.one")
    assertEquals(Result.success(true), res)
    assertFalse(tokenGw.isTokenGatingEnabled("com.app.one"))
    assertNull(tokenGw.getToken("com.app.one"))
  }

  @Test
  fun freezeAllReportsPartialFailurePackagesAccurately() = runTest {
    val pkgGateway = FakePackageGateway().apply {
      workApps.addAll(
        listOf(
          CloneApp("com.app.a", "A", isSystemApp = false, isSuspended = false),
          CloneApp("com.app.b", "B", isSystemApp = false, isSuspended = false),
          CloneApp("com.sys.dialer", "Dialer", isSystemApp = true, isSuspended = false),
        ),
      )
    }
    val bridge = FakeProfileBridge().apply {
      suspendFailedPackages = listOf("com.sys.dialer")
    }
    val repo = createRepo(packageGateway = pkgGateway, bridge = bridge)

    val res = repo.setAllFrozen(true).getOrThrow()
    assertEquals(3, res.attemptedCount)
    assertEquals(2, res.succeededCount)
    assertEquals(listOf("com.sys.dialer"), res.failedPackages)
  }

  @Test
  fun unfreezeSingleAppFailsCleanlyWhenBridgeUnreachable() = runTest {
    val bridge = FakeProfileBridge().apply {
      suspendBridgeOverride = BridgeResult.Unreachable
    }
    val repo = createRepo(bridge = bridge)

    val res = repo.setFrozen("com.app.a", false)
    assertTrue(res.isFailure)
    assertEquals(
      DomainError.BridgeUnreachable,
      (res.exceptionOrNull() as DomainException).domainError,
    )
  }
}
