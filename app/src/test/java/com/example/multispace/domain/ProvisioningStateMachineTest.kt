package com.example.multispace.domain

import com.example.multispace.domain.provisioning.ProvisioningEvent
import com.example.multispace.domain.provisioning.ProvisioningFailureReason
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.domain.provisioning.ProvisioningStateMachine
import com.example.multispace.domain.provisioning.UnsupportedReason
import org.junit.Assert.assertEquals
import org.junit.Test

class ProvisioningStateMachineTest {

  @Test
  fun preCheckMissingFeatureTransitionsToUnsupportedFeatureMissing() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = false,
          hasManagedProfile = false,
          bridgeAnswered = false,
          isProfilePaused = false,
          provisioningAllowed = false,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.Unsupported(UnsupportedReason.FEATURE_MISSING), result)
  }

  @Test
  fun preCheckDisallowPolicyTransitionsToUnsupportedPolicyRestriction() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = false,
          bridgeAnswered = false,
          isProfilePaused = false,
          provisioningAllowed = true,
          disallowAddManagedProfile = true,
        ),
      )
    assertEquals(ProvisioningState.Unsupported(UnsupportedReason.POLICY_RESTRICTION), result)
  }

  @Test
  fun preCheckDisallowedByOemTransitionsToUnsupportedProvisioningDisallowed() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = false,
          bridgeAnswered = false,
          isProfilePaused = false,
          provisioningAllowed = false,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.Unsupported(UnsupportedReason.PROVISIONING_DISALLOWED), result)
  }

  @Test
  fun preCheckPausedProfileTransitionsToPausedEvenWhenBridgeSilent() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = true,
          bridgeAnswered = false,
          isProfilePaused = true,
          provisioningAllowed = false,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.Paused, result)
  }

  @Test
  fun preCheckActiveProfileAnsweringBridgeTransitionsToAlreadyProvisioned() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = true,
          bridgeAnswered = true,
          isProfilePaused = false,
          provisioningAllowed = false,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.AlreadyProvisioned, result)
  }

  @Test
  fun preCheckActiveProfileSilentBridgeTransitionsToForeignProfile() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = true,
          bridgeAnswered = false,
          isProfilePaused = false,
          provisioningAllowed = false,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.ForeignProfile, result)
  }

  @Test
  fun preCheckAllClearTransitionsToReady() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Checking,
        ProvisioningEvent.PreCheckResult(
          featureSupported = true,
          hasManagedProfile = false,
          bridgeAnswered = false,
          isProfilePaused = false,
          provisioningAllowed = true,
          disallowAddManagedProfile = false,
        ),
      )
    assertEquals(ProvisioningState.Ready, result)
  }

  @Test
  fun launchProvisioningFromReadyTransitionsToAwaitingConsent() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Ready,
        ProvisioningEvent.LaunchSystemProvisioning,
      )
    assertEquals(ProvisioningState.AwaitingConsent, result)
  }

  @Test
  fun consentRefusedTransitionsToFailedUserCancelled() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.AwaitingConsent,
        ProvisioningEvent.ConsentResult(accepted = false, detailCode = null),
      )
    assertEquals(
      ProvisioningState.Failed(ProvisioningFailureReason.USER_CANCELLED, null),
      result,
    )
  }

  @Test
  fun consentErrorWithDetailCodeTransitionsToFailedFrameworkError() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.AwaitingConsent,
        ProvisioningEvent.ConsentResult(accepted = false, detailCode = "NO_PROVISIONER"),
      )
    assertEquals(
      ProvisioningState.Failed(ProvisioningFailureReason.FRAMEWORK_ERROR, "NO_PROVISIONER"),
      result,
    )
  }

  @Test
  fun consentAcceptedTransitionsToProvisioning() {
    val result =
      ProvisioningStateMachine.reduce(
        ProvisioningState.AwaitingConsent,
        ProvisioningEvent.ConsentResult(accepted = true),
      )
    assertEquals(ProvisioningState.Provisioning, result)
  }

  @Test
  fun agentPingReachableTransitionsIdempotentlyToProvisioned() {
    val fromProvisioning =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Provisioning,
        ProvisioningEvent.AgentPingResult(reachable = true),
      )
    val fromWaiting =
      ProvisioningStateMachine.reduce(
        ProvisioningState.WaitingForAgent,
        ProvisioningEvent.AgentPingResult(reachable = true),
      )
    val idempotent =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Provisioned,
        ProvisioningEvent.AgentPingResult(reachable = true),
      )
    assertEquals(ProvisioningState.Provisioned, fromProvisioning)
    assertEquals(ProvisioningState.Provisioned, fromWaiting)
    assertEquals(ProvisioningState.Provisioned, idempotent)
  }

  @Test
  fun agentUnreachableThenTimeoutTransitionsToWaitingThenFailedTimeout() {
    val waiting =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Provisioning,
        ProvisioningEvent.AgentPingResult(reachable = false),
      )
    assertEquals(ProvisioningState.WaitingForAgent, waiting)
    val timedOut = ProvisioningStateMachine.reduce(waiting, ProvisioningEvent.AgentTimedOut)
    assertEquals(
      ProvisioningState.Failed(ProvisioningFailureReason.AGENT_TIMEOUT),
      timedOut,
    )
  }

  @Test
  fun resumeAttemptResultTransitionsActiveToCheckingAndStillPausedToPaused() {
    val active =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Paused,
        ProvisioningEvent.ResumeAttemptResult(isNowActive = true),
      )
    val stillPaused =
      ProvisioningStateMachine.reduce(
        ProvisioningState.Paused,
        ProvisioningEvent.ResumeAttemptResult(isNowActive = false),
      )
    assertEquals(ProvisioningState.Checking, active)
    assertEquals(ProvisioningState.Paused, stillPaused)
  }
}
