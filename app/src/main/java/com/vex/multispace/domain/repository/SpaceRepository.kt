package com.vex.multispace.domain.repository

import com.vex.multispace.bridge.BridgeContract
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SpaceGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceNames
import com.vex.multispace.domain.model.SpaceType

class SpaceRepository(
  private val spaceGateway: SpaceGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
) {
  suspend fun loadSpaces(): Result<List<SpaceItem>> = spaceGateway.listSpaces(bridge, packageGateway)

  suspend fun renameSpace(
    space: SpaceItem,
    newName: String,
  ): Result<Unit> {
    val trimmed =
      SpaceNames.normalize(newName)
        ?: return Result.failure(DomainException(DomainError.InvalidName("name")))
    return when (space.type) {
      SpaceType.MANAGED_PROFILE ->
        when (val result = bridge.renameProfile(trimmed)) {
          is BridgeResult.Success -> {
            spaceGateway.saveManagedProfileName(trimmed)
            Result.success(Unit)
          }
          is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
          is BridgeResult.Error -> Result.failure(DomainException(result.error))
        }
      SpaceType.EXTRA_USER -> {
        spaceGateway.renameExtraUserLabel(space.userSerial, trimmed)
        Result.success(Unit)
      }
    }
  }

  suspend fun switchToSpace(space: SpaceItem): Result<Unit> {
    if (space.type != SpaceType.EXTRA_USER) {
      return Result.failure(DomainException(DomainError.Unexpected("NOT_A_USER")))
    }
    return spaceGateway.switchToExtraUser(space.userSerial)
  }

  suspend fun setManagedProfilePaused(paused: Boolean): Result<Boolean> = spaceGateway.setManagedProfilePaused(paused)

  /** Opens one app inside the managed profile, through the copy that runs there. */
  suspend fun openInProfile(packageName: String): Result<Unit> =
    when (val result = bridge.openApp(packageName)) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }

  suspend fun deleteSpace(space: SpaceItem): Result<Unit> =
    when (space.type) {
      SpaceType.MANAGED_PROFILE -> {
        val result = bridge.wipeProfile()
        when (result) {
          is BridgeResult.Success -> Result.success(Unit)
          is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
          is BridgeResult.Error -> Result.failure(DomainException(result.error))
        }
      }
      SpaceType.EXTRA_USER -> spaceGateway.removeExtraUser(space.userSerial)
    }

  /**
   * Clones an app that is already on this phone into a space. Only the managed profile can take
   * a copy this way: Android has no public way to install into a secondary user from outside it.
   */
  suspend fun cloneIntoProfile(
    space: SpaceItem,
    packageName: String,
  ): Result<Unit> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.CloneUnsupported))
    }
    return when (val result = bridge.cloneExistingPackage(packageName)) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  /**
   * Turns on Google Play inside a space. Only the managed profile can be set up from here:
   * device policy calls act on the admin's own user, and an extra space is a different user.
   */
  suspend fun setUpGoogle(space: SpaceItem): Result<Boolean> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.ProfileOnly))
    }
    return when (val result = bridge.enableGooglePlay()) {
      is BridgeResult.Success -> Result.success(result.value)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  /** Opens the system account screen inside the profile. The user adds their own account. */
  suspend fun openGoogleAccountSetup(space: SpaceItem): Result<Unit> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.ProfileOnly))
    }
    return when (val result = bridge.openAddAccount()) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  /** Applies one isolation control inside the managed profile. */
  suspend fun applyIsolation(
    space: SpaceItem,
    control: IsolationControl,
    enabled: Boolean,
  ): Result<Unit> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.ProfileOnly))
    }
    return when (val result = bridge.applyIsolation(control.name, enabled)) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  suspend fun setSpaceTimeZone(
    space: SpaceItem,
    zoneId: String,
  ): Result<Unit> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.ProfileOnly))
    }
    return when (val result = bridge.setSpaceTimeZone(zoneId)) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  suspend fun setSpaceHome(space: SpaceItem): Result<Unit> {
    if (space.type != SpaceType.MANAGED_PROFILE) {
      return Result.failure(DomainException(DomainError.ProfileOnly))
    }
    return when (val result = bridge.setSpaceHome()) {
      is BridgeResult.Success -> Result.success(Unit)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
  }

  /** Suspends every personal app except ours, so only the space is live. Device owner only. */
  suspend fun setPersonalAppsSuspended(suspended: Boolean): Result<Int> {
    val apps =
      packageGateway.listPrimaryApps(excludePackage = "").getOrElse { throwable ->
        // Suspending an empty list would report "done" while nothing on the phone changed.
        return Result.failure(
          throwable as? DomainException ?: DomainException(DomainError.Unexpected("LIST_APPS")),
        )
      }
    return spaceGateway.setPersonalAppsSuspended(apps.map { it.packageName }, suspended)
  }

  suspend fun isPlayStoreInProfile(): Boolean = packageGateway.isInManagedProfile(BridgeContract.PLAY_STORE)

  suspend fun loadManagedApps(): Result<List<SpaceApp>> = packageGateway.listManagedApps()

  suspend fun loadPrimaryApps(ownPackage: String): Result<List<SpaceApp>> = packageGateway.listPrimaryApps(ownPackage)
}
