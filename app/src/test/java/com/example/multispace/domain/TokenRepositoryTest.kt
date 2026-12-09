package com.example.multispace.domain

import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.SecurityStatus
import com.example.multispace.domain.model.TokenAccessStatus
import com.example.multispace.domain.model.TokenDuration
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.DomainException
import com.example.multispace.domain.repository.TokenRepository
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

class TokenRepositoryTest {

  @Test
  fun issueAndActivateTokenEnablesGatingAndUnsuspendsApp() = runTest {
    val bridge = FakeProfileBridge()
    val tokenGw = FakeTokenGateway()
    val clock = FakeClock(10_000L)
    val repo =
      TokenRepository(
        FakeProfileGateway(),
        FakePackageGateway(),
        bridge,
        tokenGw,
        clock,
        FakeDiagnosticsGateway(),
      )

    val token = repo.issueAndActivateToken("com.app.one", TokenDuration.ONE_HOUR).getOrThrow()
    assertTrue(tokenGw.isTokenGatingEnabled("com.app.one"))
    assertEquals(10_000L + 3_600_000L, token.expiresAtMs)
    assertEquals(listOf("com.app.one") to false, bridge.suspendedCalls.last())
  }

  @Test
  fun issueTokenBlockedWhenIntegrityCheckFails() = runTest {
    val diag = FakeDiagnosticsGateway().apply {
      currentSecurityStatus = SecurityStatus(isIntegrityValid = false, isDebuggerAttached = true, warningCode = "DEBUGGER")
    }
    val repo =
      TokenRepository(
        FakeProfileGateway(),
        FakePackageGateway(),
        FakeProfileBridge(),
        FakeTokenGateway(),
        FakeClock(),
        diag,
      )

    val res = repo.issueAndActivateToken("com.app.one", TokenDuration.FIFTEEN_MINUTES)
    assertTrue(res.isFailure)
    assertEquals(
      DomainError.SecurityDenied,
      (res.exceptionOrNull() as DomainException).domainError,
    )
  }

  @Test
  fun revokeAndLockRemovesTokenAndSuspendsClone() = runTest {
    val bridge = FakeProfileBridge()
    val tokenGw = FakeTokenGateway()
    val repo =
      TokenRepository(
        FakeProfileGateway(),
        FakePackageGateway(),
        bridge,
        tokenGw,
        FakeClock(),
        FakeDiagnosticsGateway(),
      )

    repo.issueAndActivateToken("com.app.one", TokenDuration.ONE_HOUR)
    repo.revokeAndLock("com.app.one", keepGatingEnabled = true).getOrThrow()

    assertNull(tokenGw.getToken("com.app.one"))
    assertTrue(tokenGw.isTokenGatingEnabled("com.app.one"))
    assertEquals(listOf("com.app.one") to true, bridge.suspendedCalls.last())
  }

  @Test
  fun enforceExpiredTokensSuspendsOnlyExpiredGatedApps() = runTest {
    val pkgGw = FakePackageGateway().apply {
      workApps.addAll(
        listOf(
          CloneApp("com.app.expired", "Expired", isSystemApp = false, isSuspended = false),
          CloneApp("com.app.valid", "Valid", isSystemApp = false, isSuspended = false),
          CloneApp("com.app.open", "Open", isSystemApp = false, isSuspended = false),
        ),
      )
    }
    val tokenGw = FakeTokenGateway()
    val clock = FakeClock(1_000L)
    val bridge = FakeProfileBridge()
    val repo =
      TokenRepository(FakeProfileGateway(), pkgGw, bridge, tokenGw, clock, FakeDiagnosticsGateway())

    repo.issueAndActivateToken("com.app.expired", TokenDuration.FIFTEEN_MINUTES)
    repo.issueAndActivateToken("com.app.valid", TokenDuration.TWENTY_FOUR_HOURS)

    clock.currentMs = 1_000L + 20L * 60L * 1000L // 20 min later
    val enforced = repo.enforceExpiredTokens().getOrThrow()

    assertEquals(1, enforced)
    assertEquals(listOf("com.app.expired") to true, bridge.suspendedCalls.last())
  }

  @Test
  fun computeTokenStatusDistinguishesAllFourStates() {
    val tokenGw = FakeTokenGateway()
    val clock = FakeClock(5_000L)
    val cloneRepo =
      CloneRepository(
        FakeProfileGateway(),
        FakePackageGateway(),
        FakeProfileBridge(),
        tokenGw,
        clock,
        FakeDiagnosticsGateway(),
      )

    assertEquals(TokenAccessStatus.UNGATED, cloneRepo.computeTokenStatus("com.a", null, 5_000L))

    tokenGw.setTokenGatingEnabled("com.a", true)
    assertEquals(
      TokenAccessStatus.REVOKED_OR_MISSING,
      cloneRepo.computeTokenStatus("com.a", null, 5_000L),
    )

    val tok = tokenGw.issueToken("com.a", TokenDuration.FIFTEEN_MINUTES, 5_000L).getOrThrow()
    assertEquals(TokenAccessStatus.ACTIVE, cloneRepo.computeTokenStatus("com.a", tok, 6_000L))
    assertEquals(
      TokenAccessStatus.EXPIRED,
      cloneRepo.computeTokenStatus("com.a", tok, 5_000L + 16L * 60L * 1000L),
    )
    assertFalse(false)
  }
}
