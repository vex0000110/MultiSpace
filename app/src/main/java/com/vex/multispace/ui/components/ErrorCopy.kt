package com.vex.multispace.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError

/**
 * What a failure says to the person reading it: what happened, why, and the next step. Every
 * DomainError has its own entry, and a failure that carries the phone's own reason quotes it.
 */
data class ErrorCopy(
  val titleRes: Int,
  val bodyRes: Int,
  val nextRes: Int,
  val detail: String? = null,
)

/** Pure mapping so a test can prove no error falls back to a generic sentence. */
fun errorCopyOf(error: DomainError): ErrorCopy =
  when (error) {
    DomainError.BridgeUnreachable ->
      ErrorCopy(
        R.string.err_title_bridge,
        R.string.error_bridge_unreachable,
        R.string.err_next_open_profile,
      )
    DomainError.ProfilePaused ->
      ErrorCopy(
        R.string.err_title_paused,
        R.string.error_profile_paused,
        R.string.err_next_unpause,
      )
    DomainError.DeviceOwnerRequired ->
      ErrorCopy(
        R.string.err_title_owner,
        R.string.error_device_owner,
        R.string.err_next_setup,
      )
    DomainError.MaxUsersReached ->
      ErrorCopy(
        R.string.err_title_max_users,
        R.string.error_max_users,
        R.string.err_next_remove_space,
      )
    DomainError.MultiUserDisabled ->
      ErrorCopy(
        R.string.err_title_multiuser,
        R.string.error_multiuser_disabled,
        R.string.err_next_setup,
      )
    DomainError.SecurityDenied ->
      ErrorCopy(
        R.string.err_title_refused,
        R.string.error_security,
        R.string.err_next_copy_log,
      )
    is DomainError.InvalidName ->
      ErrorCopy(
        R.string.err_title_name,
        R.string.error_invalid_name,
        R.string.err_next_rename,
      )
    is DomainError.LaunchFailed ->
      ErrorCopy(
        R.string.err_title_launch,
        R.string.error_launch_failed,
        R.string.err_next_play_in_space,
        detail = error.packageName,
      )
    DomainError.SystemAppCannotUninstall ->
      ErrorCopy(
        R.string.err_title_system_app,
        R.string.error_system_app,
        R.string.err_next_none_needed,
      )
    DomainError.PlayStoreUnavailable ->
      ErrorCopy(
        R.string.err_title_store,
        R.string.error_play_store,
        R.string.err_next_play_in_space,
      )
    DomainError.UnsupportedOnThisAndroid ->
      ErrorCopy(
        R.string.err_title_android,
        R.string.error_android_too_old,
        R.string.err_next_update,
      )
    DomainError.CloneUnsupported ->
      ErrorCopy(
        R.string.err_title_clone,
        R.string.error_clone_unsupported,
        R.string.err_next_play_in_space,
      )
    DomainError.CloneTimedOut ->
      ErrorCopy(
        R.string.err_title_clone,
        R.string.error_clone_timeout,
        R.string.err_next_retry_clone,
      )
    DomainError.CloneNotAffiliated ->
      ErrorCopy(
        R.string.err_title_clone,
        R.string.error_clone_not_affiliated,
        R.string.err_next_play_in_space,
      )
    DomainError.ProfileOnly ->
      ErrorCopy(
        R.string.err_title_profile_only,
        R.string.error_profile_only,
        R.string.err_next_none_needed,
      )
    is DomainError.Unexpected ->
      ErrorCopy(
        R.string.err_title_step_failed,
        knownStepBody(error.code),
        R.string.err_next_copy_log,
        detail = error.code,
      )
  }

/**
 * The internal steps the app can fail at, each with the reason in plain words. An unknown step
 * still says exactly which one it was instead of hiding behind a generic sentence.
 */
private fun knownStepBody(code: String): Int =
  when (code) {
    "NO_SETTINGS_SCREEN" -> R.string.err_step_no_settings_screen
    "NO_USER_MANAGER", "NO_USER" -> R.string.err_step_no_user_manager
    "NO_DEVICE_POLICY" -> R.string.err_step_no_device_policy
    "NO_PROFILE" -> R.string.err_step_no_profile
    "NO_LAUNCHER_APPS" -> R.string.err_step_no_launcher
    "LIST_APPS" -> R.string.err_step_list_apps
    "SUSPEND_APPS" -> R.string.err_step_suspend
    "QUIET_MODE" -> R.string.err_step_quiet_mode
    "CREATE_USER" -> R.string.err_step_create_user
    "SWITCH_USER", "SWITCH_REFUSED" -> R.string.err_step_switch_user
    "REMOVE_USER", "REMOVE_REFUSED" -> R.string.err_step_remove_user
    "SETUP_INSPECT" -> R.string.err_step_setup_inspect
    "SUSPEND_NOTHING" -> R.string.err_step_suspend_nothing
    "BRIDGE_CLOSED" -> R.string.err_step_bridge_closed
    "USER_SERIAL" -> R.string.err_step_user_serial
    "LOAD_SPACES" -> R.string.err_step_load_spaces
    "CRASH" -> R.string.err_step_crash
    else -> R.string.err_step_unknown
  }

/** The full text a banner shows: title, reason, next step, and the phone's own detail if any. */
@Composable
fun domainErrorText(error: DomainError): String {
  val copy = errorCopyOf(error)
  val title = stringResource(copy.titleRes)
  val body = stringResource(copy.bodyRes)
  val next = stringResource(copy.nextRes)
  val detail = copy.detail
  return buildString {
    append(title)
    append('\n')
    append(body)
    append('\n')
    append(next)
    if (!detail.isNullOrBlank()) {
      append('\n')
      append(stringResource(R.string.err_detail_prefix))
      append(' ')
      append(detail)
    }
  }
}
