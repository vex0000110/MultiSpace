package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.gateway.SpaceConsoleGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceConsoleState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The screen a copy inside a space shows. It reports that space's own state, and it does the two
 * things only the inside can do: bring the store in, and make the space read as its own phone.
 */
class SpaceConsoleViewModel(
  private val gateway: SpaceConsoleGateway,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _state = MutableStateFlow<SpaceConsoleState?>(null)
  val state: StateFlow<SpaceConsoleState?> = _state.asStateFlow()

  private val _busy = MutableStateFlow(false)
  val busy: StateFlow<Boolean> = _busy.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    viewModelScope.launch(io) {
      // A space should come with its store without being asked for it. Switching it on is
      // idempotent, so doing it on every open costs nothing and repairs a space that lost it.
      gateway.enableStore()
      load()
    }
  }

  fun refresh() {
    viewModelScope.launch(io) { load() }
  }

  fun useSpaceHome() = act { gateway.useSpaceHome() }

  /** Brings one app from the phone into this space. */
  fun bringIn(packageName: String) = act { gateway.bringIn(packageName) }

  /** Freezes or unfreezes one app in this space. */
  fun setFrozen(
    packageName: String,
    frozen: Boolean,
  ) = act { gateway.setFrozen(packageName, frozen) }

  fun clearError() {
    _error.value = null
  }

  private fun act(block: suspend () -> Result<*>) {
    viewModelScope.launch(io) {
      _busy.value = true
      block().fold(
        onSuccess = {
          _error.value = null
          load()
        },
        onFailure = { throwable ->
          _error.value =
            (throwable as? DomainException)?.error ?: DomainError.Unexpected("SPACE_CONSOLE")
        },
      )
      _busy.value = false
    }
  }

  private suspend fun load() {
    _state.value =
      SpaceConsoleState(
        name = gateway.spaceName(),
        storeInstalled = gateway.isStoreInstalled(),
        isSpaceHome = gateway.isSpaceHome(),
        appCount = gateway.appCount(),
        phoneApps = gateway.phoneAppsToBring(),
        apps = gateway.apps(),
        received = gateway.receivedFiles(),
      )
  }
}
