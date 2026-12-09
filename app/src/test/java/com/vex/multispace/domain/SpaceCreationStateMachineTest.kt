package com.vex.multispace.domain

import com.vex.multispace.domain.model.BlockReason
import com.vex.multispace.domain.model.CreationEvent
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.SpaceCreationStateMachine
import com.vex.multispace.domain.model.SpaceEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceCreationStateMachineTest {

  private fun env(
    featureManagedUsers: Boolean = true,
    hasManagedProfile: Boolean = false,
    bridgeAnswered: Boolean = false,
    isManagedPaused: Boolean = false,
    provisioningAllowed: Boolean = true,
    disallowAddManaged: Boolean = false,
    isDeviceOwner: Boolean = false,
    supportsMultipleUsers: Boolean = true,
    supportsSecondaryUserManagement: Boolean = true,
    disallowAddUser: Boolean = false,
  ) = SpaceEnvironment(
    featureManagedUsers = featureManagedUsers,
    hasManagedProfile = hasManagedProfile,
    bridgeAnswered = bridgeAnswered,
    isManagedPaused = isManagedPaused,
    provisioningAllowed = provisioningAllowed,
    disallowAddManaged = disallowAddManaged,
    isDeviceOwner = isDeviceOwner,
    supportsMultipleUsers = supportsMultipleUsers,
    supportsSecondaryUserManagement = supportsSecondaryUserManagement,
    disallowAddUser = disallowAddUser,
  )

  private fun classify(environment: SpaceEnvironment): CreationState =
    SpaceCreationStateMachine.reduce(
      CreationState.Checking,
      CreationEvent.EnvironmentLoaded(environment),
    )

  @Test
  fun `start check moves to checking`() {
    assertEquals(
      CreationState.Checking,
      SpaceCreationStateMachine.reduce(CreationState.Failed(DomainError.SecurityDenied), CreationEvent.StartCheck),
    )
  }

  @Test
  fun `retry moves back to checking`() {
    assertEquals(
      CreationState.Checking,
      SpaceCreationStateMachine.reduce(CreationState.Blocked(BlockReason.POLICY_RESTRICTION), CreationEvent.Retry),
    )
  }

  @Test
  fun `missing managed user feature blocks creation`() {
    assertEquals(
      CreationState.Blocked(BlockReason.FEATURE_MISSING),
      classify(env(featureManagedUsers = false)),
    )
  }

  @Test
  fun `device policy restriction blocks creation`() {
    assertEquals(
      CreationState.Blocked(BlockReason.POLICY_RESTRICTION),
      classify(env(disallowAddManaged = true)),
    )
  }

  @Test
  fun `provisioning not allowed and not owner blocks creation`() {
    assertEquals(
      CreationState.Blocked(BlockReason.PROVISIONING_DISALLOWED),
      classify(env(provisioningAllowed = false, isDeviceOwner = false)),
    )
  }

  @Test
  fun `device owner may create a user even when provisioning is not allowed`() {
    val state = classify(env(provisioningAllowed = false, isDeviceOwner = true))
    assertTrue(state is CreationState.Ready)
    state as CreationState.Ready
    assertEquals(false, state.canProvisionProfile)
    assertEquals(true, state.canCreateUser)
  }

  @Test
  fun `existing profile with answering agent is ready but cannot provision again`() {
    val state = classify(env(hasManagedProfile = true, bridgeAnswered = true))
    assertEquals(CreationState.Ready(canProvisionProfile = false, canCreateUser = false), state)
  }

  @Test
  fun `existing profile that our agent does not answer is foreign`() {
    assertEquals(
      CreationState.Blocked(BlockReason.FOREIGN_PROFILE),
      classify(env(hasManagedProfile = true, bridgeAnswered = false)),
    )
  }

  @Test
  fun `paused profile is reported as paused not foreign`() {
    assertEquals(
      CreationState.ProfilePaused,
      classify(env(hasManagedProfile = true, bridgeAnswered = false, isManagedPaused = true)),
    )
  }

  @Test
  fun `extra users need device owner multiple users and no restriction`() {
    val owner = classify(env(isDeviceOwner = true))
    assertEquals(CreationState.Ready(canProvisionProfile = true, canCreateUser = true), owner)

    val noMultiUser = classify(env(isDeviceOwner = true, supportsMultipleUsers = false))
    assertEquals(CreationState.Ready(canProvisionProfile = true, canCreateUser = false), noMultiUser)

    val restricted = classify(env(isDeviceOwner = true, disallowAddUser = true))
    assertEquals(CreationState.Ready(canProvisionProfile = true, canCreateUser = false), restricted)
  }

  @Test
  fun `extra spaces are refused below android 9 where they could not be managed`() {
    val state = classify(env(isDeviceOwner = true, supportsSecondaryUserManagement = false))
    assertEquals(CreationState.Ready(canProvisionProfile = true, canCreateUser = false), state)
  }

  @Test
  fun `create user request is ignored unless ready and allowed`() {
    val blocked = CreationState.Blocked(BlockReason.FEATURE_MISSING)
    assertEquals(blocked, SpaceCreationStateMachine.reduce(blocked, CreationEvent.CreateUserRequested))

    val readyNoUser = CreationState.Ready(canProvisionProfile = true, canCreateUser = false)
    assertEquals(readyNoUser, SpaceCreationStateMachine.reduce(readyNoUser, CreationEvent.CreateUserRequested))

    val ready = CreationState.Ready(canProvisionProfile = true, canCreateUser = true)
    assertEquals(CreationState.CreatingUser, SpaceCreationStateMachine.reduce(ready, CreationEvent.CreateUserRequested))
  }

  @Test
  fun `create user result without a name fails instead of creating an unnamed space`() {
    assertEquals(
      CreationState.Failed(DomainError.Unexpected("NO_NAME")),
      SpaceCreationStateMachine.reduce(
        CreationState.CreatingUser,
        CreationEvent.CreateUserResult(null, null),
      ),
    )
    assertEquals(
      CreationState.Failed(DomainError.Unexpected("NO_NAME")),
      SpaceCreationStateMachine.reduce(
        CreationState.CreatingUser,
        CreationEvent.CreateUserResult("   ", null),
      ),
    )
  }

  @Test
  fun `created name is cleaned before it is shown`() {
    assertEquals(
      CreationState.UserCreated("Bank"),
      SpaceCreationStateMachine.reduce(
        CreationState.CreatingUser,
        CreationEvent.CreateUserResult("  Bank  ", null),
      ),
    )
  }

  @Test
  fun `create user result lands in created or failed`() {
    assertEquals(
      CreationState.UserCreated("Bank"),
      SpaceCreationStateMachine.reduce(
        CreationState.CreatingUser,
        CreationEvent.CreateUserResult("Bank", null),
      ),
    )
    assertEquals(
      CreationState.Failed(DomainError.MaxUsersReached),
      SpaceCreationStateMachine.reduce(
        CreationState.CreatingUser,
        CreationEvent.CreateUserResult(null, DomainError.MaxUsersReached),
      ),
    )
  }
}
