package com.vex.multispace.domain.model

/** Where a clone request for one app has got to. */
sealed interface CloneState {
  data object Idle : CloneState

  data class Requesting(
    val packageName: String,
  ) : CloneState

  /** The space accepted the request; we are watching for the app to appear. */
  data class WaitingForInstall(
    val packageName: String,
  ) : CloneState

  data class Installed(
    val packageName: String,
  ) : CloneState

  /** Android will not copy this app into the space without the store. */
  data class Unsupported(
    val packageName: String,
  ) : CloneState

  data class Failed(
    val packageName: String,
    val error: DomainError,
  ) : CloneState
}

sealed interface CloneEvent {
  data class Requested(
    val packageName: String,
  ) : CloneEvent

  data class Accepted(
    val packageName: String,
  ) : CloneEvent

  data class Unsupported(
    val packageName: String,
  ) : CloneEvent

  data class Failed(
    val packageName: String,
    val error: DomainError,
  ) : CloneEvent

  data class Verified(
    val packageName: String,
    val installed: Boolean,
  ) : CloneEvent

  data object Reset : CloneEvent
}

/**
 * Clone progress is a small explicit machine so the screen can only show states the device
 * really reached: requested, accepted, then installed or timed out.
 */
object CloneStateMachine {
  fun reduce(
    state: CloneState,
    event: CloneEvent,
  ): CloneState =
    when (event) {
      is CloneEvent.Requested -> CloneState.Requesting(event.packageName)

      is CloneEvent.Accepted ->
        if (state is CloneState.Requesting && state.packageName == event.packageName) {
          CloneState.WaitingForInstall(event.packageName)
        } else {
          state
        }

      is CloneEvent.Unsupported -> CloneState.Unsupported(event.packageName)

      is CloneEvent.Failed -> CloneState.Failed(event.packageName, event.error)

      is CloneEvent.Verified ->
        when {
          packageOf(state) != event.packageName -> state
          event.installed -> CloneState.Installed(event.packageName)
          else -> CloneState.Failed(event.packageName, DomainError.CloneTimedOut)
        }

      CloneEvent.Reset -> CloneState.Idle
    }

  fun packageOf(state: CloneState): String? =
    when (state) {
      CloneState.Idle -> null
      is CloneState.Requesting -> state.packageName
      is CloneState.WaitingForInstall -> state.packageName
      is CloneState.Installed -> state.packageName
      is CloneState.Unsupported -> state.packageName
      is CloneState.Failed -> state.packageName
    }
}
