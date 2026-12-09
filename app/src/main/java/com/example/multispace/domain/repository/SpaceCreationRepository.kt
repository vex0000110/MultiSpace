package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.SpaceGateway
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.provisioning.CreationFailureReason
import com.example.multispace.domain.provisioning.SpaceCreationEvent
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.SpaceCreationStateMachine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SpaceCreationRepository(
  private val spaceGateway: SpaceGateway,
  private val bridge: ProfileBridge,
  private val pollIntervalMs: Long = 1_000L,
  private val agentWaitMaxPolls: Int = 15,
) {
  private val _state = MutableStateFlow<SpaceCreationState>(SpaceCreationState.Checking)
  val state: StateFlow<SpaceCreationState> = _state.asStateFlow()

  suspend fun checkEnvironment(): SpaceCreationState {
    dispatch(SpaceCreationEvent.StartCheck)
    val env = spaceGateway.inspectEnvironment(bridge)
    return dispatch(SpaceCreationEvent.EnvironmentChecked(env))
  }

  fun selectManagedProfile(): SpaceCreationState {
    return dispatch(SpaceCreationEvent.SelectManagedProfile)
  }

  suspend fun onSystemProvisioningResult(accepted: Boolean, detailCode: String? = null) {
    val next = dispatch(SpaceCreationEvent.SystemProvisioningResult(accepted, detailCode))
    if (next is SpaceCreationState.ProvisioningManagedProfile) {
      awaitAgentActivation()
    }
  }

  suspend fun awaitAgentActivation() {
    repeat(agentWaitMaxPolls) {
      if (spaceGateway.isManagedProfilePaused()) {
        dispatch(SpaceCreationEvent.AgentPingResult(reachable = false, paused = true))
        return
      }
      when (val ping = bridge.ping()) {
        is BridgeResult.Success -> {
          if (ping.value) {
            bridge.ensurePostProvisioningSetup(spaceGateway.getManagedProfileName())
            dispatch(SpaceCreationEvent.AgentPingResult(reachable = true, paused = false))
            return
          }
        }
        is BridgeResult.Unreachable,
        is BridgeResult.Error -> Unit
      }
      dispatch(SpaceCreationEvent.AgentPingResult(reachable = false, paused = false))
      delay(pollIntervalMs)
    }
    dispatch(SpaceCreationEvent.AgentTimedOut)
  }

  suspend fun createExtraSpace(name: String): SpaceCreationState {
    val trimmed = name.trim()
    val next = dispatch(SpaceCreationEvent.SelectExtraUser(trimmed))
    if (next !is SpaceCreationState.CreatingExtraUser) return next
    if (trimmed.isEmpty() || trimmed.length > 40) {
      return dispatch(
        SpaceCreationEvent.ExtraUserCreationResult(
          success = false,
          failureReason = CreationFailureReason.USER_OPERATION_FAILED,
          detailCode = "INVALID_NAME",
        ),
      )
    }

    val result = spaceGateway.createExtraUser(trimmed)
    return result.fold(
      onSuccess = {
        dispatch(SpaceCreationEvent.ExtraUserCreationResult(success = true))
      },
      onFailure = { err ->
        val domainError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("USER")
        val code =
          when (domainError) {
            DomainError.DeviceOwnerRequired -> "DEVICE_OWNER_REQUIRED"
            DomainError.MaxUsersReached -> "MAX_USERS"
            DomainError.SecurityDenied -> "SECURITY"
            is DomainError.Unexpected -> domainError.code
            else -> "FAILED"
          }
        dispatch(
          SpaceCreationEvent.ExtraUserCreationResult(
            success = false,
            failureReason = CreationFailureReason.USER_OPERATION_FAILED,
            detailCode = code,
          ),
        )
      },
    )
  }

  private fun dispatch(event: SpaceCreationEvent): SpaceCreationState {
    val updated = SpaceCreationStateMachine.reduce(_state.value, event)
    _state.value = updated
    return updated
  }
}
