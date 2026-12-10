package com.vex.multispace.domain.model

/** Which kind of space a row describes. */
enum class SpaceType { MANAGED_PROFILE, EXTRA_USER }

/**
 * One space shown on the Spaces screen. [userSerial] is the stable per-device id of the
 * Android user behind the space; it is what survives a reboot, unlike the user id.
 */
data class SpaceItem(
  val id: String,
  val userSerial: Long,
  val type: SpaceType,
  val name: String,
  val isActive: Boolean,
  val isPaused: Boolean,
  val appCount: Int?,
)

data class SpaceApp(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
)

/** Everything the state machine needs to decide what this device can do. */
data class SpaceEnvironment(
  val featureManagedUsers: Boolean,
  val hasManagedProfile: Boolean,
  val bridgeAnswered: Boolean,
  val isManagedPaused: Boolean,
  val provisioningAllowed: Boolean,
  val disallowAddManaged: Boolean,
  val isDeviceOwner: Boolean,
  val supportsMultipleUsers: Boolean,
  /** Creating is possible from Android 7, but listing, switching and removing need Android 9. */
  val supportsSecondaryUserManagement: Boolean,
  val disallowAddUser: Boolean,
)

sealed interface DomainError {
  data object BridgeUnreachable : DomainError

  data object ProfilePaused : DomainError

  data object DeviceOwnerRequired : DomainError

  data object MaxUsersReached : DomainError

  data object MultiUserDisabled : DomainError

  data object SecurityDenied : DomainError

  data class InvalidName(
    val field: String,
  ) : DomainError

  data class LaunchFailed(
    val packageName: String,
  ) : DomainError

  data object SystemAppCannotUninstall : DomainError

  data object PlayStoreUnavailable : DomainError

  /** The phone runs an Android version that does not have this feature at all. */
  data object UnsupportedOnThisAndroid : DomainError

  /** Android will not copy this app into the space without going through the store. */
  data object CloneUnsupported : DomainError

  /**
   * The profile owner is allowed to install an existing package only into an affiliated user, and
   * this space is not affiliated with the device. A rule of the phone, not something to retry.
   */
  data object CloneNotAffiliated : DomainError

  /** The copy was accepted but the app never appeared in the space. */
  data object CloneTimedOut : DomainError

  /** This action only exists for the managed profile: an extra space is another Android user. */
  data object ProfileOnly : DomainError

  data class Unexpected(
    val code: String,
  ) : DomainError
}

class DomainException(
  val error: DomainError,
) : Exception(error.toString())

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>

  data object Empty : UiState<Nothing>

  data class Success<T>(
    val data: T,
  ) : UiState<T>

  data class Failure(
    val error: DomainError,
  ) : UiState<Nothing>
}

/** Progress of installing one app into the managed profile. */
sealed interface AppInstallState {
  data object Idle : AppInstallState

  data object Requested : AppInstallState

  data object WaitingForUser : AppInstallState

  data object Verifying : AppInstallState

  data object Installed : AppInstallState

  data object TimedOut : AppInstallState

  data class Failed(
    val error: DomainError,
  ) : AppInstallState
}
