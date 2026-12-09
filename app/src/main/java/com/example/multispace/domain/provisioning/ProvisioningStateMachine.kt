package com.example.multispace.domain.provisioning

enum class UnsupportedReason {
  FEATURE_MISSING,
  PROVISIONING_DISALLOWED,
  POLICY_RESTRICTION,
}

enum class ProvisioningFailureReason {
  USER_CANCELLED,
  AGENT_TIMEOUT,
  FRAMEWORK_ERROR,
}

sealed interface ProvisioningState {
  data object Checking : ProvisioningState

  data class Unsupported(val reason: UnsupportedReason) : ProvisioningState

  data object AlreadyProvisioned : ProvisioningState

  data object ForeignProfile : ProvisioningState

  data object Paused : ProvisioningState

  data object Ready : ProvisioningState

  data object AwaitingConsent : ProvisioningState

  data object Provisioning : ProvisioningState

  data object WaitingForAgent : ProvisioningState

  data object Provisioned : ProvisioningState

  data class Failed(
    val reason: ProvisioningFailureReason,
    val detailCode: String? = null,
  ) : ProvisioningState
}

sealed interface ProvisioningEvent {
  data object StartPreCheck : ProvisioningEvent

  data class PreCheckResult(
    val featureSupported: Boolean,
    val hasManagedProfile: Boolean,
    val bridgeAnswered: Boolean,
    val isProfilePaused: Boolean,
    val provisioningAllowed: Boolean,
    val disallowAddManagedProfile: Boolean,
  ) : ProvisioningEvent

  data object LaunchSystemProvisioning : ProvisioningEvent

  data class ConsentResult(
    val accepted: Boolean,
    val detailCode: String? = null,
  ) : ProvisioningEvent

  data class AgentPingResult(
    val reachable: Boolean,
    val paused: Boolean = false,
  ) : ProvisioningEvent

  data object AgentTimedOut : ProvisioningEvent

  data class ResumeAttemptResult(val isNowActive: Boolean) : ProvisioningEvent

  data object Retry : ProvisioningEvent
}

object ProvisioningStateMachine {

  fun reduce(state: ProvisioningState, event: ProvisioningEvent): ProvisioningState {
    return when (event) {
      is ProvisioningEvent.StartPreCheck,
      is ProvisioningEvent.Retry -> ProvisioningState.Checking

      is ProvisioningEvent.PreCheckResult -> classifyPreCheck(event)

      is ProvisioningEvent.LaunchSystemProvisioning -> {
        if (state is ProvisioningState.Ready || state is ProvisioningState.Failed) {
          ProvisioningState.AwaitingConsent
        } else {
          state
        }
      }

      is ProvisioningEvent.ConsentResult -> {
        if (state !is ProvisioningState.AwaitingConsent && state !is ProvisioningState.Provisioning) {
          state
        } else if (event.accepted) {
          ProvisioningState.Provisioning
        } else {
          val reason =
            if (event.detailCode == null) {
              ProvisioningFailureReason.USER_CANCELLED
            } else {
              ProvisioningFailureReason.FRAMEWORK_ERROR
            }
          ProvisioningState.Failed(reason = reason, detailCode = event.detailCode)
        }
      }

      is ProvisioningEvent.AgentPingResult -> {
        when {
          event.paused -> ProvisioningState.Paused
          event.reachable -> ProvisioningState.Provisioned
          state is ProvisioningState.Provisioning || state is ProvisioningState.WaitingForAgent -> {
            ProvisioningState.WaitingForAgent
          }
          else -> state
        }
      }

      is ProvisioningEvent.AgentTimedOut -> {
        when (state) {
          is ProvisioningState.Provisioning,
          is ProvisioningState.WaitingForAgent -> {
            ProvisioningState.Failed(ProvisioningFailureReason.AGENT_TIMEOUT)
          }
          else -> state
        }
      }

      is ProvisioningEvent.ResumeAttemptResult -> {
        if (event.isNowActive) {
          ProvisioningState.Checking
        } else {
          ProvisioningState.Paused
        }
      }
    }
  }

  private fun classifyPreCheck(result: ProvisioningEvent.PreCheckResult): ProvisioningState {
    if (!result.featureSupported) {
      return ProvisioningState.Unsupported(UnsupportedReason.FEATURE_MISSING)
    }

    if (result.hasManagedProfile) {
      return when {
        result.isProfilePaused -> ProvisioningState.Paused
        result.bridgeAnswered -> ProvisioningState.AlreadyProvisioned
        else -> ProvisioningState.ForeignProfile
      }
    }

    if (result.disallowAddManagedProfile) {
      return ProvisioningState.Unsupported(UnsupportedReason.POLICY_RESTRICTION)
    }

    if (!result.provisioningAllowed) {
      return ProvisioningState.Unsupported(UnsupportedReason.PROVISIONING_DISALLOWED)
    }

    return ProvisioningState.Ready
  }
}
