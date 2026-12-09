package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.SpaceGateway
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType

class SpaceRepository(
  private val spaceGateway: SpaceGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
) {
  suspend fun loadSpaces(): Result<List<SpaceItem>> {
    return spaceGateway.listSpaces(bridge, packageGateway)
  }

  suspend fun renameSpace(space: SpaceItem, newName: String): Result<Unit> {
    val trimmed = newName.trim()
    if (trimmed.isEmpty() || trimmed.length > 40) {
      return Result.failure(DomainException(DomainError.InvalidInput("name")))
    }
    return when (space.type) {
      SpaceType.MANAGED_PROFILE -> {
        when (val res = bridge.renameProfile(trimmed)) {
          is BridgeResult.Success -> {
            spaceGateway.saveManagedProfileName(trimmed)
            Result.success(Unit)
          }
          is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
          is BridgeResult.Error -> Result.failure(DomainException(res.error))
        }
      }
      SpaceType.EXTRA_USER -> {
        spaceGateway.renameExtraUserLabel(space.userSerial, trimmed)
        Result.success(Unit)
      }
    }
  }

  suspend fun switchToSpace(space: SpaceItem): Result<Boolean> {
    if (space.type != SpaceType.EXTRA_USER) {
      return Result.failure(DomainException(DomainError.UserSwitchFailed))
    }
    return spaceGateway.switchToExtraUser(space.userSerial)
  }

  suspend fun setManagedProfilePaused(paused: Boolean): Result<Boolean> {
    return spaceGateway.requestManagedQuietMode(paused)
  }

  suspend fun deleteSpace(space: SpaceItem): Result<Unit> {
    return when (space.type) {
      SpaceType.MANAGED_PROFILE -> {
        val res = bridge.wipeProfile()
        if (!spaceGateway.isManagedProfilePresent() || res is BridgeResult.Success) {
          Result.success(Unit)
        } else if (res is BridgeResult.Unreachable) {
          Result.failure(DomainException(DomainError.BridgeUnreachable))
        } else {
          Result.failure(DomainException((res as BridgeResult.Error).error))
        }
      }
      SpaceType.EXTRA_USER -> {
        spaceGateway.removeExtraUser(space.userSerial)
      }
    }
  }
}
