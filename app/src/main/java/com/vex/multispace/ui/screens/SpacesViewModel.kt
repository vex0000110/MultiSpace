package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.model.UiState
import com.vex.multispace.domain.repository.SpaceRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SpacesViewModel(
  private val repository: SpaceRepository,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _state = MutableStateFlow<UiState<List<SpaceItem>>>(UiState.Loading)
  val state: StateFlow<UiState<List<SpaceItem>>> = _state.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    viewModelScope.launch(io) {
      if (_state.value !is UiState.Success) {
        _state.value = UiState.Loading
      }
      val result = repository.loadSpaces()
      _state.value =
        result.fold(
          onSuccess = { items -> if (items.isEmpty()) UiState.Empty else UiState.Success(items) },
          onFailure = { throwable ->
            UiState.Failure((throwable as? DomainException)?.error ?: DomainError.Unexpected("LOAD_SPACES"))
          },
        )
    }
  }

  fun setManagedProfilePaused(
    space: SpaceItem,
    paused: Boolean,
  ) {
    if (space.type != SpaceType.MANAGED_PROFILE) return
    viewModelScope.launch(io) {
      repository.setManagedProfilePaused(paused).fold(
        onSuccess = { refresh() },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun delete(space: SpaceItem) {
    viewModelScope.launch(io) {
      repository.deleteSpace(space).fold(
        onSuccess = { refresh() },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun switchTo(space: SpaceItem) {
    viewModelScope.launch(io) {
      repository.switchToSpace(space).fold(
        onSuccess = { _error.value = null },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun clearError() {
    _error.value = null
  }
}

internal fun Throwable.domainError(): DomainError =
  (this as? DomainException)?.error ?: DomainError.Unexpected("UNKNOWN")
