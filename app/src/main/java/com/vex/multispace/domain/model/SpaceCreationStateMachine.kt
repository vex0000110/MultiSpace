package com.vex.multispace.domain.model

/** Why the device cannot offer a managed profile right now. */
enum class BlockReason {
  FEATURE_MISSING,
  PROVISIONING_DISALLOWED,
  POLICY_RESTRICTION,
  FOREIGN_PROFILE,
}

sealed interface CreationState {
  data object Checking : CreationState

  data class Blocked(
    val reason: BlockReason,
  ) : CreationState

  data object ProfilePaused : CreationState

  /** [canProvisionProfile]: no profile yet and the system allows creating one.
   *  [canCreateUser]: the app is device owner, so extra spaces are possible. */
  data class Ready(
    val canProvisionProfile: Boolean,
    val canCreateUser: Boolean,
  ) : CreationState

  data object CreatingUser : CreationState

  data class UserCreated(
    val name: String,
  ) : CreationState

  data class Failed(
    val error: DomainError,
  ) : CreationState
}

sealed interface CreationEvent {
  data object StartCheck : CreationEvent

  data class EnvironmentLoaded(
    val environment: SpaceEnvironment,
  ) : CreationEvent

  data object CreateUserRequested : CreationEvent

  data class CreateUserResult(
    val name: String?,
    val error: DomainError?,
  ) : CreationEvent

  data object Retry : CreationEvent
}

/** Pure state machine: no Android types, unit-tested on the JVM. */
object SpaceCreationStateMachine {
  fun reduce(
    state: CreationState,
    event: CreationEvent,
  ): CreationState =
    when (event) {
      CreationEvent.StartCheck, CreationEvent.Retry -> CreationState.Checking
      is CreationEvent.EnvironmentLoaded -> classify(event.environment)
      CreationEvent.CreateUserRequested ->
        if (state is CreationState.Ready && state.canCreateUser) CreationState.CreatingUser else state
      is CreationEvent.CreateUserResult -> {
        val error = event.error
        if (error != null) {
          CreationState.Failed(error)
        } else {
          val name = SpaceNames.normalize(event.name)
          if (name == null) {
            CreationState.Failed(DomainError.Unexpected("NO_NAME"))
          } else {
            CreationState.UserCreated(name)
          }
        }
      }
    }

  private fun classify(environment: SpaceEnvironment): CreationState {
    if (!environment.featureManagedUsers) {
      return CreationState.Blocked(BlockReason.FEATURE_MISSING)
    }
    if (environment.hasManagedProfile) {
      return when {
        environment.isManagedPaused -> CreationState.ProfilePaused
        environment.bridgeAnswered ->
          CreationState.Ready(
            canProvisionProfile = false,
            canCreateUser = canCreateExtraUser(environment),
          )
        // A profile exists but our agent does not answer it: another MDM's profile,
        // a private space on Android 15+, or our agent is broken.
        else -> CreationState.Blocked(BlockReason.FOREIGN_PROFILE)
      }
    }
    if (environment.disallowAddManaged) {
      return CreationState.Blocked(BlockReason.POLICY_RESTRICTION)
    }
    if (!environment.provisioningAllowed && !environment.isDeviceOwner) {
      return CreationState.Blocked(BlockReason.PROVISIONING_DISALLOWED)
    }
    return CreationState.Ready(
      canProvisionProfile = environment.provisioningAllowed,
      canCreateUser = canCreateExtraUser(environment),
    )
  }

  private fun canCreateExtraUser(environment: SpaceEnvironment): Boolean =
    environment.isDeviceOwner &&
      environment.supportsMultipleUsers &&
      environment.supportsSecondaryUserManagement &&
      !environment.disallowAddUser
}
