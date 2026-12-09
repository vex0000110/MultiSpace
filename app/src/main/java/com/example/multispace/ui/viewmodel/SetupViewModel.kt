package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.domain.repository.ProvisioningRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUiContent(
  val introStep: Int, // 0, 1, 2 = intro; 3 = pre-check & provisioning flow
  val provisioningState: ProvisioningState,
  val resumeFeedbackFailed: Boolean = false,
)

class SetupViewModel(
  private val provisioningRepository: ProvisioningRepository,
) : ViewModel() {

  private val _uiState =
    MutableStateFlow<UiState<SetupUiContent>>(
      UiState.Success(
        SetupUiContent(
          introStep = 0,
          provisioningState = provisioningRepository.state.value,
        ),
      ),
    )
  val uiState: StateFlow<UiState<SetupUiContent>> = _uiState.asStateFlow()

  private var currentIntroStep: Int = 0
  private var resumeFeedbackFailed: Boolean = false

  init {
    viewModelScope.launch {
      provisioningRepository.state.collect { pState ->
        _uiState.value =
          UiState.Success(
            SetupUiContent(
              introStep = currentIntroStep,
              provisioningState = pState,
              resumeFeedbackFailed = resumeFeedbackFailed,
            ),
          )
      }
    }
  }

  fun nextIntroStep() {
    if (currentIntroStep < 2) {
      currentIntroStep += 1
      emitCurrent()
    } else {
      startPreCheck()
    }
  }

  fun previousIntroStep(): Boolean {
    if (currentIntroStep in 1..2) {
      currentIntroStep -= 1
      emitCurrent()
      return true
    }
    return false
  }

  fun skipToPreCheck() {
    startPreCheck()
  }

  fun startPreCheck() {
    currentIntroStep = 3
    resumeFeedbackFailed = false
    emitCurrent()
    viewModelScope.launch {
      try {
        provisioningRepository.runPreCheck()
      } catch (_: RuntimeException) {
        _uiState.value = UiState.Error(DomainError.Unexpected("PRECHECK"))
      }
    }
  }

  fun onLaunchProvisioningClicked() {
    provisioningRepository.onLaunchProvisioningClicked()
  }

  fun onSystemProvisioningResult(accepted: Boolean, detailCode: String? = null) {
    viewModelScope.launch {
      provisioningRepository.onSystemProvisioningResult(accepted, detailCode)
    }
  }

  fun checkAgentAgain() {
    viewModelScope.launch {
      provisioningRepository.awaitAgentActivation()
    }
  }

  fun attemptResumePaused() {
    viewModelScope.launch {
      val active = provisioningRepository.attemptResumePausedProfile()
      resumeFeedbackFailed = !active
      emitCurrent()
    }
  }

  private fun emitCurrent() {
    _uiState.update {
      UiState.Success(
        SetupUiContent(
          introStep = currentIntroStep,
          provisioningState = provisioningRepository.state.value,
          resumeFeedbackFailed = resumeFeedbackFailed,
        ),
      )
    }
  }
}
