package com.example.multispace.domain.provisioning

import com.example.multispace.domain.model.SpaceEnvironment

enum class TargetSpaceKind {
  MANAGED_PROFILE,
  EXTRA_USER,
}

enum class BlockedReason {
  FEATURE_MANAGED_USERS_MISSING,
  PROVISIONING_DISALLOWED,
  POLICY_DISALLOW_ADD_MANAGED_PROFILE,
  FOREIGN_MANAGED_PROFILE_EXISTS,
  ALREADY_PROVISIONED_MANAGED_PROFILE,
  MANAGED_PROFILE_PAUSED,
  DEVICE_OWNER_REQUIRED,
  MAX_USERS_OR_DISABLED,
}

enum class CreationFailureReason {
  USER_CANCELLED,
  AGENT_TIMEOUT,
  FRAMEWORK_ERROR,
  USER_OPERATION_FAILED,
}

sealed interface SpaceCreationState {
  data object Checking : SpaceCreationState

  data class ReadyToChoose(val env: SpaceEnvironment) : SpaceCreationState

  data class Blocked(
    val kind: TargetSpaceKind,
    val reason: BlockedReason,
  ) : SpaceCreationState

  data object AwaitingSystemConsent : SpaceCreationState

  data object ProvisioningManagedProfile : SpaceCreationState

  data object WaitingForAgent : SpaceCreationState

  data class CreatingExtraUser(val name: String) : SpaceCreationState

  data class Created(val kind: TargetSpaceKind) : SpaceCreationState

  data class Failed(
    val kind: TargetSpaceKind,
    val reason: CreationFailureReason,
    val detailCode: String? = null,
  ) : SpaceCreationState
}

sealed interface SpaceCreationEvent {
  data object StartCheck : SpaceCreationEvent

  data class EnvironmentChecked(val env: SpaceEnvironment) : SpaceCreationEvent

  data object SelectManagedProfile : SpaceCreationEvent

  data class SelectExtraUser(val name: String) : SpaceCreationEvent

  data class SystemProvisioningResult(
    val accepted: Boolean,
    val detailCode: String? = null,
  ) : SpaceCreationEvent

  data class AgentPingResult(
    val reachable: Boolean,
    val paused: Boolean = false,
  ) : SpaceCreationEvent

  data object AgentTimedOut : SpaceCreationEvent

  data class ExtraUserCreationResult(
    val success: Boolean,
    val failureReason: CreationFailureReason? = null,
    val detailCode: String? = null,
  ) : SpaceCreationEvent

  data object Retry : SpaceCreationEvent
}

object SpaceCreationStateMachine {

  fun managedBlockedReason(env: SpaceEnvironment): BlockedReason? {
    return when {
      !env.featureManagedUsers -> BlockedReason.FEATURE_MANAGED_USERS_MISSING
      env.hasManagedProfile && env.isManagedPaused -> BlockedReason.MANAGED_PROFILE_PAUSED
      env.hasManagedProfile && env.bridgeAnswered -> BlockedReason.ALREADY_PROVISIONED_MANAGED_PROFILE
      env.hasManagedProfile && !env.bridgeAnswered -> BlockedReason.FOREIGN_MANAGED_PROFILE_EXISTS
      env.disallowAddManaged -> BlockedReason.POLICY_DISALLOW_ADD_MANAGED_PROFILE
      !env.provisioningAllowed -> BlockedReason.PROVISIONING_DISALLOWED
      else -> null
    }
  }

  fun extraUserBlockedReason(env: SpaceEnvironment): BlockedReason? {
    return when {
      !env.isDeviceOwner -> BlockedReason.DEVICE_OWNER_REQUIRED
      env.maxUsersReached -> BlockedReason.MAX_USERS_OR_DISABLED
      else -> null
    }
  }

  fun reduce(state: SpaceCreationState, event: SpaceCreationEvent): SpaceCreationState {
    return when (event) {
      is SpaceCreationEvent.StartCheck,
      is SpaceCreationEvent.Retry -> SpaceCreationState.Checking

      is SpaceCreationEvent.EnvironmentChecked -> SpaceCreationState.ReadyToChoose(event.env)

      is SpaceCreationEvent.SelectManagedProfile -> {
        if (state !is SpaceCreationState.ReadyToChoose) return state
        val blocked = managedBlockedReason(state.env)
        if (blocked != null) {
          SpaceCreationState.Blocked(TargetSpaceKind.MANAGED_PROFILE, blocked)
        } else {
          SpaceCreationState.AwaitingSystemConsent
        }
      }

      is SpaceCreationEvent.SelectExtraUser -> {
        if (state !is SpaceCreationState.ReadyToChoose) return state
        val blocked = extraUserBlockedReason(state.env)
        if (blocked != null) {
          SpaceCreationState.Blocked(TargetSpaceKind.EXTRA_USER, blocked)
        } else {
          SpaceCreationState.CreatingExtraUser(event.name.trim())
        }
      }

      is SpaceCreationEvent.SystemProvisioningResult -> {
        if (state !is SpaceCreationState.AwaitingSystemConsent &&
          state !is SpaceCreationState.ProvisioningManagedProfile
        ) {
          return state
        }
        if (event.accepted) {
          SpaceCreationState.ProvisioningManagedProfile
        } else {
          val reason =
            if (event.detailCode == null) {
              CreationFailureReason.USER_CANCELLED
            } else {
              CreationFailureReason.FRAMEWORK_ERROR
            }
          SpaceCreationState.Failed(
            kind = TargetSpaceKind.MANAGED_PROFILE,
            reason = reason,
            detailCode = event.detailCode,
          )
        }
      }

      is SpaceCreationEvent.AgentPingResult -> {
        when {
          event.paused ->
            SpaceCreationState.Blocked(
              TargetSpaceKind.MANAGED_PROFILE,
              BlockedReason.MANAGED_PROFILE_PAUSED,
            )
          event.reachable -> SpaceCreationState.Created(TargetSpaceKind.MANAGED_PROFILE)
          state is SpaceCreationState.ProvisioningManagedProfile ||
            state is SpaceCreationState.WaitingForAgent -> SpaceCreationState.WaitingForAgent
          else -> state
        }
      }

      is SpaceCreationEvent.AgentTimedOut -> {
        if (state is SpaceCreationState.ProvisioningManagedProfile ||
          state is SpaceCreationState.WaitingForAgent
        ) {
          SpaceCreationState.Failed(
            kind = TargetSpaceKind.MANAGED_PROFILE,
            reason = CreationFailureReason.AGENT_TIMEOUT,
          )
        } else {
          state
        }
      }

      is SpaceCreationEvent.ExtraUserCreationResult -> {
        if (state !is SpaceCreationState.CreatingExtraUser) return state
        if (event.success) {
          SpaceCreationState.Created(TargetSpaceKind.EXTRA_USER)
        } else {
          SpaceCreationState.Failed(
            kind = TargetSpaceKind.EXTRA_USER,
            reason = event.failureReason ?: CreationFailureReason.USER_OPERATION_FAILED,
            detailCode = event.detailCode,
          )
        }
      }
    }
  }
}
