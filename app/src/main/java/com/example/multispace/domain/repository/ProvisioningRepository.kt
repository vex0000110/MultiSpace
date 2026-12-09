package com.example.multispace.domain.repository

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.provisioning.ProvisioningEvent
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.domain.provisioning.ProvisioningStateMachine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ProvisioningRepository(
  private val profileGateway: ProfileGateway,
  private val bridge: ProfileBridge,
  private val diagnostics: DiagnosticsGateway,
  private val pollIntervalMs: Long = 1_000L,
  private val agentWaitMaxPolls: Int = 15,
) {
  private val _state = MutableStateFlow<ProvisioningState>(ProvisioningState.Checking)
  val state: StateFlow<ProvisioningState> = _state.asStateFlow()

  suspend fun runPreCheck(): ProvisioningState {
    dispatch(ProvisioningEvent.StartPreCheck)
    val snapshot = profileGateway.inspectEnvironment(bridge)
    val next = dispatch(ProvisioningEvent.PreCheckResult(
      featureSupported = snapshot.featureSupported,
      hasManagedProfile = snapshot.hasManagedProfile,
      bridgeAnswered = snapshot.bridgeAnswered,
      isProfilePaused = snapshot.isProfilePaused,
      provisioningAllowed = snapshot.provisioningAllowed,
      disallowAddManagedProfile = snapshot.disallowAddManagedProfile,
    ))
    diagnostics.recordEvent("PRECHECK_${next::class.simpleName}")
    if (next is ProvisioningState.AlreadyProvisioned) {
      bridge.ensurePostProvisioningSetup(profileGateway.getSavedProfileName())
    }
    return next
  }

  fun onLaunchProvisioningClicked() {
    dispatch(ProvisioningEvent.LaunchSystemProvisioning)
    diagnostics.recordEvent("PROVISION_LAUNCHED")
  }

  suspend fun onSystemProvisioningResult(accepted: Boolean, detailCode: String? = null) {
    val afterConsent = dispatch(ProvisioningEvent.ConsentResult(accepted, detailCode))
    diagnostics.recordEvent("PROVISION_CONSENT_$accepted")
    if (afterConsent !is ProvisioningState.Provisioning) return
    awaitAgentActivation()
  }

  suspend fun awaitAgentActivation() {
    repeat(agentWaitMaxPolls) {
      if (profileGateway.isWorkProfilePaused()) {
        dispatch(ProvisioningEvent.AgentPingResult(reachable = false, paused = true))
        diagnostics.recordEvent("AGENT_PAUSED")
        return
      }
      when (val ping = bridge.ping()) {
        is BridgeResult.Success -> {
          if (ping.value) {
            bridge.ensurePostProvisioningSetup(profileGateway.getSavedProfileName())
            dispatch(ProvisioningEvent.AgentPingResult(reachable = true, paused = false))
            diagnostics.recordEvent("AGENT_VERIFIED")
            return
          }
        }
        is BridgeResult.Unreachable,
        is BridgeResult.Error -> Unit
      }
      dispatch(ProvisioningEvent.AgentPingResult(reachable = false, paused = false))
      delay(pollIntervalMs)
    }
    dispatch(ProvisioningEvent.AgentTimedOut)
    diagnostics.recordEvent("AGENT_TIMEOUT")
  }

  suspend fun attemptResumePausedProfile(): Boolean {
    val activeResult = profileGateway.requestQuietMode(paused = false)
    val isNowActive = activeResult.getOrDefault(false) && !profileGateway.isWorkProfilePaused()
    dispatch(ProvisioningEvent.ResumeAttemptResult(isNowActive = isNowActive))
    diagnostics.recordEvent("RESUME_ATTEMPT_$isNowActive")
    if (isNowActive) {
      runPreCheck()
    }
    return isNowActive
  }

  private fun dispatch(event: ProvisioningEvent): ProvisioningState {
    val updated = ProvisioningStateMachine.reduce(_state.value, event)
    _state.value = updated
    return updated
  }
}
