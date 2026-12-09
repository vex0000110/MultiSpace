package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.Clock
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.gateway.TokenGateway
import com.example.multispace.domain.model.AdminToken
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.FreezeBatchResult
import com.example.multispace.domain.model.TokenAccessStatus
import com.example.multispace.domain.model.TokenDuration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CloneRepository(
  private val profileGateway: ProfileGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
  private val tokenGateway: TokenGateway,
  private val clock: Clock,
  private val diagnostics: DiagnosticsGateway,
  private val apkFallbackEnabled: Boolean = false,
  private val verificationTimeoutMs: Long = 12_000L,
) {
  private val _cloneFlows = MutableStateFlow<Map<String, CloneFlowState>>(emptyMap())
  val cloneFlows: StateFlow<Map<String, CloneFlowState>> = _cloneFlows.asStateFlow()

  fun observeWorkChanges(): Flow<Unit> = packageGateway.observeWorkProfileChanges()

  suspend fun loadPrimaryApps(excludePackage: String): Result<List<AppEntry>> {
    return packageGateway.getPrimaryLaunchableApps(excludePackage)
  }

  suspend fun loadWorkClones(): Result<List<CloneApp>> {
    val rawResult = packageGateway.getWorkApps()
    return rawResult.map { clones ->
      val now = clock.nowMillis()
      clones.map { clone ->
        val token = tokenGateway.getToken(clone.packageName)
        val status = computeTokenStatus(clone.packageName, token, now)
        clone.copy(tokenStatus = status, activeToken = token)
      }
    }
  }

  suspend fun startClone(packageName: String): CloneFlowState {
    if (packageGateway.isPackageInWorkProfile(packageName)) {
      return setFlowState(packageName, CloneFlowState.Installed)
    }

    if (profileGateway.isWorkProfilePaused()) {
      diagnostics.recordEvent("CLONE_BLOCKED_PAUSED")
      return setFlowState(packageName, CloneFlowState.Failed(DomainError.ProfilePaused))
    }

    setFlowState(packageName, CloneFlowState.Requested)

    if (packageGateway.isSystemApp(packageName)) {
      return when (val res = bridge.enableSystemApp(packageName)) {
        is BridgeResult.Success -> {
          setFlowState(packageName, CloneFlowState.Verifying)
          verifyAdded(packageName)
        }
        is BridgeResult.Unreachable -> {
          setFlowState(packageName, CloneFlowState.Failed(DomainError.BridgeUnreachable))
        }
        is BridgeResult.Error -> {
          setFlowState(packageName, CloneFlowState.Failed(res.error))
        }
      }
    }

    when (val affiliated = bridge.installExistingIfAffiliated(packageName)) {
      is BridgeResult.Success -> {
        if (affiliated.value) {
          setFlowState(packageName, CloneFlowState.Verifying)
          val verified = verifyAdded(packageName)
          if (verified is CloneFlowState.Installed) return verified
        }
      }
      is BridgeResult.Unreachable -> {
        return setFlowState(packageName, CloneFlowState.Failed(DomainError.BridgeUnreachable))
      }
      is BridgeResult.Error -> Unit
    }

    return when (val playRes = bridge.openPlayStoreInWorkProfile(packageName)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent("CLONE_PLAY_STORE_OPENED")
        setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.PLAY_STORE))
      }
      is BridgeResult.Unreachable -> {
        setFlowState(packageName, CloneFlowState.Failed(DomainError.BridgeUnreachable))
      }
      is BridgeResult.Error -> {
        if (playRes.error == DomainError.PlayStoreUnavailable && apkFallbackEnabled) {
          when (val apkRes = bridge.installApkFallback(packageName)) {
            is BridgeResult.Success -> {
              diagnostics.recordEvent("CLONE_APK_FALLBACK_OPENED")
              setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.APK_INSTALLER))
            }
            is BridgeResult.Unreachable -> {
              setFlowState(packageName, CloneFlowState.Failed(DomainError.BridgeUnreachable))
            }
            is BridgeResult.Error -> {
              setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.MANUAL_FALLBACK))
            }
          }
        } else if (playRes.error == DomainError.PlayStoreUnavailable) {
          diagnostics.recordEvent("CLONE_MANUAL_FALLBACK")
          setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.MANUAL_FALLBACK))
        } else {
          setFlowState(packageName, CloneFlowState.Failed(playRes.error))
        }
      }
    }
  }

  suspend fun checkAgain(packageName: String): CloneFlowState {
    if (profileGateway.isWorkProfilePaused()) {
      return setFlowState(packageName, CloneFlowState.Failed(DomainError.ProfilePaused))
    }
    setFlowState(packageName, CloneFlowState.Verifying)
    return verifyAdded(packageName)
  }

  fun resetCloneFlow(packageName: String) {
    _cloneFlows.update { it - packageName }
  }

  suspend fun openClone(packageName: String): Result<Unit> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    return packageGateway.launchInWorkProfile(packageName)
  }

  suspend fun openInPrimaryProfile(packageName: String): Result<Unit> {
    return packageGateway.launchInPrimaryProfile(packageName)
  }

  suspend fun setFrozen(packageName: String, frozen: Boolean): Result<FreezeBatchResult> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    return when (val res = bridge.setPackagesSuspended(listOf(packageName), frozen)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent(if (frozen) "FREEZE_ONE" else "UNFREEZE_ONE")
        Result.success(res.value)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  suspend fun setAllFrozen(frozen: Boolean): Result<FreezeBatchResult> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    val clones = packageGateway.getWorkApps().getOrElse { return Result.failure(it) }
    val targets = clones.map { it.packageName }
    if (targets.isEmpty()) {
      return Result.success(FreezeBatchResult(attemptedCount = 0, succeededCount = 0, failedPackages = emptyList()))
    }
    return when (val res = bridge.setPackagesSuspended(targets, frozen)) {
      is BridgeResult.Success -> {
        diagnostics.recordEvent(if (frozen) "FREEZE_ALL" else "UNFREEZE_ALL")
        Result.success(res.value)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  suspend fun removeClone(packageName: String): Result<Boolean> {
    if (profileGateway.isWorkProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    if (packageGateway.isSystemApp(packageName)) {
      return Result.failure(DomainException(DomainError.SystemAppCannotUninstall))
    }
    return when (val res = bridge.requestUninstallInWorkProfile(packageName)) {
      is BridgeResult.Success -> {
        val removed = packageGateway.awaitPackageRemovedInWorkProfile(packageName, verificationTimeoutMs)
        if (removed) {
          tokenGateway.revokeToken(packageName)
          tokenGateway.setTokenGatingEnabled(packageName, false)
          _cloneFlows.update { it - packageName }
          diagnostics.recordEvent("CLONE_REMOVED")
        }
        Result.success(removed)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  fun computeTokenStatus(
    packageName: String,
    token: AdminToken?,
    nowMs: Long,
  ): TokenAccessStatus {
    val gated = tokenGateway.isTokenGatingEnabled(packageName)
    if (!gated) return TokenAccessStatus.UNGATED
    if (token == null) return TokenAccessStatus.REVOKED_OR_MISSING
    if (!tokenGateway.verifyTokenSignature(token)) return TokenAccessStatus.REVOKED_OR_MISSING
    val exp = token.expiresAtMs
    return if (exp != null && nowMs >= exp) {
      TokenAccessStatus.EXPIRED
    } else {
      TokenAccessStatus.ACTIVE
    }
  }

  private suspend fun verifyAdded(packageName: String): CloneFlowState {
    val added =
      packageGateway.isPackageInWorkProfile(packageName) ||
        packageGateway.awaitPackageAddedInWorkProfile(packageName, verificationTimeoutMs)
    val finalState =
      if (added) {
        diagnostics.recordEvent("CLONE_VERIFIED")
        CloneFlowState.Installed
      } else {
        diagnostics.recordEvent("CLONE_TIMEOUT")
        CloneFlowState.TimedOut
      }
    return setFlowState(packageName, finalState)
  }

  private fun setFlowState(packageName: String, state: CloneFlowState): CloneFlowState {
    _cloneFlows.update { it + (packageName to state) }
    return state
  }
}

class DomainException(val domainError: DomainError) : Exception(domainError.toString())
