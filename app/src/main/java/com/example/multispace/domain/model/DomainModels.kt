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

  data object ProfilePaused : DomainError

  data object PlayStoreUnavailable : DomainError

  data object SystemAppCannotUninstall : DomainError

  data class ActivityLaunchFailed(val isPrimaryProfile: Boolean) : DomainError

  data class InstallFailed(val code: String) : DomainError

  data class InvalidInput(val field: String) : DomainError

  data class Unexpected(val code: String) : DomainError
}

enum class TokenAccessStatus {
  UNGATED,
  ACTIVE,
  EXPIRED,
  REVOKED_OR_MISSING,
}

enum class TokenDuration(val millis: Long?) {
  FIFTEEN_MINUTES(15L * 60L * 1000L),
  ONE_HOUR(60L * 60L * 1000L),
  TWENTY_FOUR_HOURS(24L * 60L * 60L * 1000L),
  UNLIMITED(null),
}

data class AdminToken(
  val tokenId: String,
  val packageName: String,
  val issuedAtMs: Long,
  val expiresAtMs: Long?,
  val signedPayload: String,
)

data class AppEntry(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
  val isCloned: Boolean,
  val isCloneSuspended: Boolean = false,
)

data class CloneApp(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
  val isSuspended: Boolean,
  val tokenStatus: TokenAccessStatus = TokenAccessStatus.UNGATED,
  val activeToken: AdminToken? = null,
)

enum class CloneMethod {
  AFFILIATED_FAST_PATH,
  SYSTEM_APP,
  PLAY_STORE,
  MANUAL_FALLBACK,
  APK_INSTALLER,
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

data class FreezeBatchResult(
  val attemptedCount: Int,
  val succeededCount: Int,
  val failedPackages: List<String>,
)

data class SecurityStatus(
  val isIntegrityValid: Boolean,
  val isDebuggerAttached: Boolean,
  val warningCode: String? = null,
)

data class DiagnosticsSnapshot(
  val androidRelease: String,
  val sdkInt: Int,
  val manufacturer: String,
  val model: String,
  val profileStateSummary: String,
  val securitySummary: String,
  val recentEvents: List<String>,
)

sealed interface AdminVerifyResult {
  data object Success : AdminVerifyResult

  data object WrongPin : AdminVerifyResult

  data class LockedOut(val remainingSeconds: Long) : AdminVerifyResult
}
