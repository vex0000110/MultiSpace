package com.vex.multispace.domain.repository

import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SpaceGateway
import com.vex.multispace.domain.model.CreationEvent
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceCreationStateMachine
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceNames

class SpaceCreationRepository(
  private val spaceGateway: SpaceGateway,
  private val bridge: ProfileBridge,
) {
  /** Reads the device and returns what it is allowed to do. */
  suspend fun check(): CreationState {
    val environment = spaceGateway.inspectEnvironment(bridge)
    return SpaceCreationStateMachine.reduce(
      CreationState.Checking,
      CreationEvent.EnvironmentLoaded(environment),
    )
  }

  suspend fun createExtraUser(name: String): Result<SpaceItem> {
    val trimmed =
      SpaceNames.normalize(name)
        ?: return Result.failure(DomainException(DomainError.InvalidName("name")))
    if (!spaceGateway.isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    return spaceGateway.createExtraUser(trimmed)
  }
}
