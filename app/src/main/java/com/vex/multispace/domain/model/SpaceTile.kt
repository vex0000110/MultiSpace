package com.vex.multispace.domain.model

/**
 * What the quick-settings tile shows. Every value is decided from what the phone reports at that
 * moment, so the tile cannot disagree with the system the way a stored flag would.
 */
enum class SpaceTileState {
  /** The tile API exists from Android 7, but pausing a profile needs quiet mode, which is 9. */
  UNSUPPORTED,

  /** No managed profile on this phone yet: there is nothing to pause. */
  NO_PROFILE,

  RUNNING,
  PAUSED,
}

object SpaceTilePolicy {
  fun stateOf(
    hasProfile: Boolean,
    paused: Boolean,
    sdkInt: Int,
  ): SpaceTileState =
    when {
      sdkInt < DiagnosticsPolicy.QUIET_MODE_SDK -> SpaceTileState.UNSUPPORTED
      !hasProfile -> SpaceTileState.NO_PROFILE
      paused -> SpaceTileState.PAUSED
      else -> SpaceTileState.RUNNING
    }

  /** A tile that can act is switchable; the rest stay unavailable and a tap opens the app. */
  fun isSwitchable(state: SpaceTileState): Boolean =
    when (state) {
      SpaceTileState.RUNNING, SpaceTileState.PAUSED -> true
      SpaceTileState.NO_PROFILE, SpaceTileState.UNSUPPORTED -> false
    }

  /** What a tap asks the phone for, or null when a tap cannot change anything. */
  fun pausedAfterTap(state: SpaceTileState): Boolean? =
    when (state) {
      SpaceTileState.RUNNING -> true
      SpaceTileState.PAUSED -> false
      SpaceTileState.NO_PROFILE, SpaceTileState.UNSUPPORTED -> null
    }
}
