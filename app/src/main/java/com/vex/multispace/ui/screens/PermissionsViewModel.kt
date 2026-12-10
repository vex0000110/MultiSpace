package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PermissionRow
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PermissionState
import com.vex.multispace.domain.repository.PermissionsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the console shows, and the only place a permission state changes. */
class PermissionsViewModel(
  private val repository: PermissionsRepository,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _rows = MutableStateFlow<List<PermissionRow>>(emptyList())
  val rows: StateFlow<List<PermissionRow>> = _rows.asStateFlow()

  /**
   * False until the first read of the phone lands. An empty list before that means "not read yet",
   * not "this phone has no permissions", and the screen must not show the two the same way.
   */
  private val _loaded = MutableStateFlow(false)
  val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

  /** The permission the last dialog was about, so the screen can say what the answer meant. */
  private val _lastAnswer = MutableStateFlow<PermissionAnswer?>(null)
  val lastAnswer: StateFlow<PermissionAnswer?> = _lastAnswer.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    // Each row asks the system about one permission: app ops, settings and package manager calls.
    viewModelScope.launch(io) {
      _rows.value = repository.load()
      _loaded.value = true
    }
  }

  /** Called with the system's answer. The ask is recorded either way, so a denial is remembered. */
  fun onRequestResult(
    permission: String,
    granted: Boolean,
  ) {
    repository.markAsked(permission)
    // One read of the phone for both the rows and the answer, and never on the main thread.
    viewModelScope.launch(io) {
      val rows = repository.load()
      _rows.value = rows
      _loaded.value = true
      val blocked =
        rows.firstOrNull { it.spec.permission == permission }?.state == PermissionState.BLOCKED
      _lastAnswer.value = PermissionAnswer(permission = permission, granted = granted, blocked = blocked)
    }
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
