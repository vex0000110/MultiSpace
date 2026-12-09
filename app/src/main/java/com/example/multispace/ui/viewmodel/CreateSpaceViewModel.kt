package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.repository.SpaceCreationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CreateSpaceViewModel(
  private val creationRepository: SpaceCreationRepository,
) : ViewModel() {

  private val _uiState =
    MutableStateFlow<UiState<SpaceCreationState>>(UiState.Success(creationRepository.state.value))
  val uiState: StateFlow<UiState<SpaceCreationState>> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      creationRepository.state.collect { state ->
        _uiState.value = UiState.Success(state)
      }
    }
  }

  fun startCheck() {
    viewModelScope.launch {
      try {
        creationRepository.checkEnvironment()
      } catch (_: RuntimeException) {
        _uiState.value = UiState.Error(DomainError.Unexpected("CHECK"))
      }
    }
  }

  fun selectManagedProfile(): SpaceCreationState {
    return creationRepository.selectManagedProfile()
  }

  fun onSystemProvisioningResult(accepted: Boolean, detailCode: String? = null) {
    viewModelScope.launch {
      creationRepository.onSystemProvisioningResult(accepted, detailCode)
    }
  }

  fun checkAgentAgain() {
    viewModelScope.launch {
      creationRepository.awaitAgentActivation()
    }
  }

  fun createExtraSpace(name: String) {
    viewModelScope.launch {
      creationRepository.createExtraSpace(name)
    }
  }
}
