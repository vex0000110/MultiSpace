package com.example.multispace.domain

import com.example.multispace.domain.model.SpaceEnvironment
import com.example.multispace.domain.provisioning.BlockedReason
import com.example.multispace.domain.provisioning.CreationFailureReason
import com.example.multispace.domain.provisioning.SpaceCreationEvent
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.SpaceCreationStateMachine
import com.example.multispace.domain.provisioning.TargetSpaceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceCreationStateMachineTest {

  private fun baseEnv(
    featureManagedUsers: Boolean = true,
    hasManagedProfile: Boolean = false,
    bridgeAnswered: Boolean = false,
    isManagedPaused: Boolean = false,
    provisioningAllowed: Boolean = true,
    disallowAddManaged: Boolean = false,
    isDeviceOwner: Boolean = true,
    maxUsersReached: Boolean = false,
  ) = SpaceEnvironment(
    featureManagedUsers = featureManagedUsers,
    hasManagedProfile = hasManagedProfile,
    bridgeAnswered = bridgeAnswered,
    isManagedPaused = isManagedPaused,
    provisioningAllowed = provisioningAllowed,
    disallowAddManaged = disallowAddManaged,
    isDeviceOwner = isDeviceOwner,
    maxUsersReached = maxUsersReached,
  )

  @Test
  fun test_initialEnvironmentCheckedMovesToReadyToChoose() {
    val env = baseEnv()
    val next =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.Checking,
        SpaceCreationEvent.EnvironmentChecked(env),
      )
    assertEquals(SpaceCreationState.ReadyToChoose(env), next)
  }

  @Test
  fun test_managedBlockedWhenFeatureMissing() {
    val ready = SpaceCreationState.ReadyToChoose(baseEnv(featureManagedUsers = false))
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.FEATURE_MANAGED_USERS_MISSING,
      ),
      next,
    )
  }

  @Test
  fun test_managedBlockedWhenProvisioningDisallowed() {
    val ready = SpaceCreationState.ReadyToChoose(baseEnv(provisioningAllowed = false))
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.PROVISIONING_DISALLOWED,
      ),
      next,
    )
  }

  @Test
  fun test_managedBlockedWhenDisallowAddManagedPolicy() {
    val ready = SpaceCreationState.ReadyToChoose(baseEnv(disallowAddManaged = true))
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.POLICY_DISALLOW_ADD_MANAGED_PROFILE,
      ),
      next,
    )
  }

  @Test
  fun test_managedBlockedWhenForeignProfileExists() {
    val ready =
      SpaceCreationState.ReadyToChoose(
        baseEnv(hasManagedProfile = true, bridgeAnswered = false, isManagedPaused = false),
      )
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.FOREIGN_MANAGED_PROFILE_EXISTS,
      ),
      next,
    )
  }

  @Test
  fun test_managedBlockedWhenAlreadyProvisioned() {
    val ready =
      SpaceCreationState.ReadyToChoose(
        baseEnv(hasManagedProfile = true, bridgeAnswered = true, isManagedPaused = false),
      )
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.ALREADY_PROVISIONED_MANAGED_PROFILE,
      ),
      next,
    )
  }

  @Test
  fun test_managedBlockedWhenManagedProfilePaused() {
    val ready =
      SpaceCreationState.ReadyToChoose(
        baseEnv(hasManagedProfile = true, isManagedPaused = true),
      )
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectManagedProfile)
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.MANAGED_PROFILE,
        BlockedReason.MANAGED_PROFILE_PAUSED,
      ),
      next,
    )
  }

  @Test
  fun test_extraUserBlockedWhenDeviceOwnerMissing() {
    val ready = SpaceCreationState.ReadyToChoose(baseEnv(isDeviceOwner = false))
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectExtraUser("Test"))
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.EXTRA_USER,
        BlockedReason.DEVICE_OWNER_REQUIRED,
      ),
      next,
    )
  }

  @Test
  fun test_extraUserBlockedWhenMaxUsersReached() {
    val ready = SpaceCreationState.ReadyToChoose(baseEnv(isDeviceOwner = true, maxUsersReached = true))
    val next = SpaceCreationStateMachine.reduce(ready, SpaceCreationEvent.SelectExtraUser("Test"))
    assertEquals(
      SpaceCreationState.Blocked(
        TargetSpaceKind.EXTRA_USER,
        BlockedReason.MAX_USERS_OR_DISABLED,
      ),
      next,
    )
  }

  @Test
  fun test_managedConsentAcceptedThenAgentReachableReachesCreated() {
    val s1 =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.ReadyToChoose(baseEnv()),
        SpaceCreationEvent.SelectManagedProfile,
      )
    assertEquals(SpaceCreationState.AwaitingSystemConsent, s1)

    val s2 =
      SpaceCreationStateMachine.reduce(
        s1,
        SpaceCreationEvent.SystemProvisioningResult(accepted = true),
      )
    assertEquals(SpaceCreationState.ProvisioningManagedProfile, s2)

    val s3 =
      SpaceCreationStateMachine.reduce(
        s2,
        SpaceCreationEvent.AgentPingResult(reachable = true),
      )
    assertEquals(SpaceCreationState.Created(TargetSpaceKind.MANAGED_PROFILE), s3)
  }

  @Test
  fun test_managedConsentCancelledFailsWithUserCancelled() {
    val next =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.AwaitingSystemConsent,
        SpaceCreationEvent.SystemProvisioningResult(accepted = false, detailCode = null),
      )
    assertEquals(
      SpaceCreationState.Failed(
        kind = TargetSpaceKind.MANAGED_PROFILE,
        reason = CreationFailureReason.USER_CANCELLED,
        detailCode = null,
      ),
      next,
    )
  }

  @Test
  fun test_managedAgentUnreachableThenTimedOutFailsWithAgentTimeout() {
    val waiting =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.ProvisioningManagedProfile,
        SpaceCreationEvent.AgentPingResult(reachable = false),
      )
    assertEquals(SpaceCreationState.WaitingForAgent, waiting)

    val timedOut =
      SpaceCreationStateMachine.reduce(waiting, SpaceCreationEvent.AgentTimedOut)
    assertEquals(
      SpaceCreationState.Failed(
        kind = TargetSpaceKind.MANAGED_PROFILE,
        reason = CreationFailureReason.AGENT_TIMEOUT,
      ),
      timedOut,
    )
  }

  @Test
  fun test_extraUserSelectionThenSuccessReachesCreated() {
    val creating =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.ReadyToChoose(baseEnv(isDeviceOwner = true)),
        SpaceCreationEvent.SelectExtraUser("  Travel Space  "),
      )
    assertEquals(SpaceCreationState.CreatingExtraUser("Travel Space"), creating)

    val created =
      SpaceCreationStateMachine.reduce(
        creating,
        SpaceCreationEvent.ExtraUserCreationResult(success = true),
      )
    assertEquals(SpaceCreationState.Created(TargetSpaceKind.EXTRA_USER), created)
  }

  @Test
  fun test_extraUserCreationFailureFailsWithUserOperationFailed() {
    val failed =
      SpaceCreationStateMachine.reduce(
        SpaceCreationState.CreatingExtraUser("Work 2"),
        SpaceCreationEvent.ExtraUserCreationResult(
          success = false,
          detailCode = "MAX_USERS",
        ),
      )
    assertTrue(failed is SpaceCreationState.Failed)
    val typed = failed as SpaceCreationState.Failed
    assertEquals(TargetSpaceKind.EXTRA_USER, typed.kind)
    assertEquals(CreationFailureReason.USER_OPERATION_FAILED, typed.reason)
    assertEquals("MAX_USERS", typed.detailCode)
  }
}
