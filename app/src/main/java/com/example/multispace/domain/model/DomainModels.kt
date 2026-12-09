package com.example.multispace.domain.model

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>

  data class Empty(val reason: String? = null) : UiState<Nothing>

  data class Success<T>(val data: T) : UiState<T>

  data class Error(val error: DomainError) : UiState<Nothing>
}

sealed interface DomainError {
  data object BridgeUnreachable : DomainError

  data object SecurityDenied : DomainError

  data object DeviceOwnerRequired : DomainError

  data object MaxUsersReached : DomainError

  data object ProfilePaused : DomainError

  data object ForeignProfileExists : DomainError

  data object ProvisioningDisallowed : DomainError

  data object PlayStoreUnavailable : DomainError

  data object SystemAppCannotUninstall : DomainError

  data object ActivityLaunchFailed : DomainError

  data object UserSwitchFailed : DomainError

  data class InvalidInput(val field: String) : DomainError

  data class Unexpected(val code: String) : DomainError
}

enum class SpaceType {
  MANAGED_PROFILE,
  EXTRA_USER,
}

data class SpaceItem(
  val id: String,
  val userSerial: Long,
  val type: SpaceType,
  val name: String,
  val isActive: Boolean,
  val isPaused: Boolean = false,
  val appCount: Int? = null,
)

data class SpaceEnvironment(
  val featureManagedUsers: Boolean,
  val hasManagedProfile: Boolean,
  val bridgeAnswered: Boolean,
  val isManagedPaused: Boolean,
  val provisioningAllowed: Boolean,
  val disallowAddManaged: Boolean,
  val isDeviceOwner: Boolean,
  val maxUsersReached: Boolean,
)

data class AppEntry(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
  val isCloned: Boolean,
)

data class SpaceApp(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
)

enum class CloneMethod {
  SYSTEM_APP,
  PLAY_STORE,
  MANUAL_FALLBACK,
}

sealed interface CloneFlowState {
  data object Idle : CloneFlowState

  data object Requested : CloneFlowState

  data class WaitingForUser(val method: CloneMethod) : CloneFlowState

  data object Verifying : CloneFlowState

  data object Installed : CloneFlowState

  data object TimedOut : CloneFlowState

  data class Failed(val error: DomainError) : CloneFlowState
}

class DomainException(val domainError: DomainError) : Exception(domainError.toString())
