package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.SpaceGateway
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CloneRepository(
  private val spaceGateway: SpaceGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
  private val verificationTimeoutMs: Long = 10_000L,
) {
  private val _cloneFlows = MutableStateFlow<Map<String, CloneFlowState>>(emptyMap())
  val cloneFlows: StateFlow<Map<String, CloneFlowState>> = _cloneFlows.asStateFlow()

  fun observeManagedChanges(): Flow<Unit> = packageGateway.observeManagedProfileChanges()

  suspend fun loadPersonalApps(excludePackage: String): Result<List<AppEntry>> {
    return packageGateway.getPrimaryLaunchableApps(excludePackage)
  }

  suspend fun loadManagedApps(): Result<List<SpaceApp>> {
    return packageGateway.getManagedProfileApps()
  }

  suspend fun startClone(packageName: String): CloneFlowState {
    if (packageGateway.isPackageInManagedProfile(packageName)) {
      return setFlowState(packageName, CloneFlowState.Installed)
    }

    if (spaceGateway.isManagedProfilePaused()) {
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

    return when (val playRes = bridge.openPlayStoreInWorkProfile(packageName)) {
      is BridgeResult.Success -> {
        setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.PLAY_STORE))
      }
      is BridgeResult.Unreachable -> {
        setFlowState(packageName, CloneFlowState.Failed(DomainError.BridgeUnreachable))
      }
      is BridgeResult.Error -> {
        if (playRes.error == DomainError.PlayStoreUnavailable) {
          setFlowState(packageName, CloneFlowState.WaitingForUser(CloneMethod.MANUAL_FALLBACK))
        } else {
          setFlowState(packageName, CloneFlowState.Failed(playRes.error))
        }
      }
    }
  }

  suspend fun checkAgain(packageName: String): CloneFlowState {
    if (spaceGateway.isManagedProfilePaused()) {
      return setFlowState(packageName, CloneFlowState.Failed(DomainError.ProfilePaused))
    }
    setFlowState(packageName, CloneFlowState.Verifying)
    return verifyAdded(packageName)
  }

  fun resetCloneFlow(packageName: String) {
    _cloneFlows.update { it - packageName }
  }

  suspend fun launchManagedApp(packageName: String): Result<Unit> {
    if (spaceGateway.isManagedProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    return packageGateway.launchInManagedProfile(packageName)
  }

  suspend fun removeManagedApp(packageName: String): Result<Boolean> {
    if (spaceGateway.isManagedProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }
    if (packageGateway.isSystemApp(packageName)) {
      return Result.failure(DomainException(DomainError.SystemAppCannotUninstall))
    }
    return when (val res = bridge.requestUninstallInWorkProfile(packageName)) {
      is BridgeResult.Success -> {
        val removed = packageGateway.awaitPackageRemovedInManagedProfile(packageName, verificationTimeoutMs)
        if (removed) {
          _cloneFlows.update { it - packageName }
        }
        Result.success(removed)
      }
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(res.error))
    }
  }

  private suspend fun verifyAdded(packageName: String): CloneFlowState {
    val added =
      packageGateway.isPackageInManagedProfile(packageName) ||
        packageGateway.awaitPackageAddedInManagedProfile(packageName, verificationTimeoutMs)
    val next = if (added) CloneFlowState.Installed else CloneFlowState.TimedOut
    return setFlowState(packageName, next)
  }

  private fun setFlowState(packageName: String, state: CloneFlowState): CloneFlowState {
    _cloneFlows.update { it + (packageName to state) }
    return state
  }
}
