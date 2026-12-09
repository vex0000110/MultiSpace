package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.Clock
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.gateway.TokenGateway
import com.example.multispace.domain.model.AdminToken
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.TokenDuration

class TokenRepository(
  private val profileGateway: ProfileGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
  private val tokenGateway: TokenGateway,
  private val clock: Clock,
  private val diagnostics: DiagnosticsGateway,
) {
  suspend fun issueAndActivateToken(
    packageName: String,
    duration: TokenDuration,
  ): Result<AdminToken> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    val security = diagnostics.getSecurityStatus()
    if (!security.isIntegrityValid) {
      diagnostics.recordEvent("TOKEN_BLOCKED_INTEGRITY")
      return Result.failure(DomainException(DomainError.SecurityDenied))
    }

    val tokenResult = tokenGateway.issueToken(packageName, duration, clock.nowMillis())
    val token = tokenResult.getOrElse { return Result.failure(it) }
    tokenGateway.setTokenGatingEnabled(packageName, true)

    return when (val res = bridge.setPackagesSuspended(listOf(packageName), suspended = false)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent("TOKEN_ISSUED")
        Result.success(token)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  suspend fun revokeAndLock(packageName: String, keepGatingEnabled: Boolean = true): Result<Unit> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    tokenGateway.revokeToken(packageName)
    tokenGateway.setTokenGatingEnabled(packageName, keepGatingEnabled)

    val suspendNeeded = keepGatingEnabled
    return when (val res = bridge.setPackagesSuspended(listOf(packageName), suspended = suspendNeeded)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent(if (keepGatingEnabled) "TOKEN_REVOKED_LOCKED" else "TOKEN_GATING_DISABLED")
        Result.success(Unit)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  suspend fun enforceExpiredTokens(): Result<Int> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    val workApps = packageGateway.getWorkApps().getOrElse { return Result.failure(it) }
    val now = clock.nowMillis()
    val toSuspend =
      workApps.mapNotNull { clone ->
        if (!tokenGateway.isTokenGatingEnabled(clone.packageName)) return@mapNotNull null
        val token = tokenGateway.getToken(clone.packageName)
        val valid =
          token != null &&
            tokenGateway.verifyTokenSignature(token) &&
            (token.expiresAtMs == null || now < token.expiresAtMs)
        if (!valid && !clone.isSuspended) clone.packageName else null
      }

    if (toSuspend.isEmpty()) return Result.success(0)

    return when (val res = bridge.setPackagesSuspended(toSuspend, suspended = true)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent("TOKENS_EXPIRED_ENFORCED_${res.value.succeededCount}")
        Result.success(res.value.succeededCount)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }
}
