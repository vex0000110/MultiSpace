package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PermissionRow
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PermissionState
import com.vex.multispace.domain.repository.PermissionsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the console shows, and the only place a permission state changes. */
class PermissionsViewModel(
  private val repository: PermissionsRepository,
) : ViewModel() {
  private val _rows = MutableStateFlow<List<PermissionRow>>(emptyList())
  val rows: StateFlow<List<PermissionRow>> = _rows.asStateFlow()

  /** The permission the last dialog was about, so the screen can say what the answer meant. */
  private val _lastAnswer = MutableStateFlow<PermissionAnswer?>(null)
  val lastAnswer: StateFlow<PermissionAnswer?> = _lastAnswer.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    _rows.value = repository.load()
  }

  /** Called with the system's answer. The ask is recorded either way, so a denial is remembered. */
  fun onRequestResult(
    permission: String,
    granted: Boolean,
  ) {
    repository.markAsked(permission)
    refresh()
    _lastAnswer.value =
      PermissionAnswer(
        permission = permission,
        granted = granted,
        blocked = repository.stateOf(permission) == PermissionState.BLOCKED,
      )
  }

  fun openSpecial(spec: PermissionSpec) {
    repository.openSpecial(spec).onFailure { _error.value = it.domainError() }
  }

  /** After the user comes back from a Settings screen, the state has to be re-read. */
  fun onReturnedFromSettings() {
    refresh()
  }

  fun clearAnswer() {
    _lastAnswer.value = null
  }

  fun clearError() {
    _error.value = null
  }
}

/** The outcome of one dialog, phrased for the user rather than as a raw boolean. */
data class PermissionAnswer(
  val permission: String,
  val granted: Boolean,
  val blocked: Boolean,
)
