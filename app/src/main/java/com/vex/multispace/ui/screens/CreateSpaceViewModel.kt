package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.repository.SpaceCreationRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CreateSpaceViewModel(
  private val repository: SpaceCreationRepository,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _state = MutableStateFlow<CreationState>(CreationState.Checking)
  val state: StateFlow<CreationState> = _state.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    check()
  }

  fun check() {
    viewModelScope.launch(io) {
      _error.value = null
      _state.value = CreationState.Checking
      _state.value = repository.check()
    }
  }

  fun createExtraUser(name: String) {
    viewModelScope.launch(io) {
      _state.value = CreationState.CreatingUser
      repository.createExtraUser(name).fold(
        onSuccess = { item ->
          _error.value = null
          _state.value = CreationState.UserCreated(item.name)
        },
        onFailure = { throwable ->
          val error = throwable.domainError()
          _error.value = error
          _state.value = CreationState.Failed(error)
        },
      )
    }
  }

  fun clearError() {
    _error.value = null
  }
}
