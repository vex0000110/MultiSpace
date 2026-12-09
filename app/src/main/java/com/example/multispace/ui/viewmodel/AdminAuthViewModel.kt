package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.multispace.domain.gateway.AdminAuthGateway
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.model.AdminVerifyResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AdminInputError {
  TOO_SHORT,
  MISMATCH,
  WRONG_PIN,
  LOCKED_OUT,
}

sealed interface AdminGateUiState {
  data class SetupRequired(val error: AdminInputError? = null) : AdminGateUiState

  data class Locked(
    val error: AdminInputError? = null,
    val lockoutSeconds: Long = 0L,
  ) : AdminGateUiState

  data object Unlocked : AdminGateUiState
}

class AdminAuthViewModel(
  private val adminAuthGateway: AdminAuthGateway,
  private val diagnostics: DiagnosticsGateway,
) : ViewModel() {

  private val _state =
    MutableStateFlow<AdminGateUiState>(
      if (adminAuthGateway.isAdminConfigured()) {
        AdminGateUiState.Locked()
      } else {
        AdminGateUiState.SetupRequired()
      },
    )
  val state: StateFlow<AdminGateUiState> = _state.asStateFlow()

  fun setupPin(pin: String, confirmPin: String) {
    if (pin.length < 6) {
      _state.value = AdminGateUiState.SetupRequired(AdminInputError.TOO_SHORT)
      return
    }
    if (pin != confirmPin) {
      _state.value = AdminGateUiState.SetupRequired(AdminInputError.MISMATCH)
      return
    }
    val res = adminAuthGateway.setupAdminPin(pin)
    if (res.isSuccess) {
      diagnostics.recordEvent("ADMIN_PIN_CREATED")
      _state.value = AdminGateUiState.Unlocked
    } else {
      _state.value = AdminGateUiState.SetupRequired(AdminInputError.TOO_SHORT)
    }
  }

  fun unlock(pin: String) {
    when (val res = adminAuthGateway.verifyAdminPin(pin)) {
      is AdminVerifyResult.Success -> {
        diagnostics.recordEvent("ADMIN_UNLOCKED")
        _state.value = AdminGateUiState.Unlocked
      }
      is AdminVerifyResult.WrongPin -> {
        diagnostics.recordEvent("ADMIN_PIN_FAILED")
        _state.value = AdminGateUiState.Locked(AdminInputError.WRONG_PIN)
      }
      is AdminVerifyResult.LockedOut -> {
        diagnostics.recordEvent("ADMIN_LOCKED_OUT")
        _state.value =
          AdminGateUiState.Locked(
            error = AdminInputError.LOCKED_OUT,
            lockoutSeconds = res.remainingSeconds,
          )
      }
    }
  }

  fun lockSession() {
    if (adminAuthGateway.isAdminConfigured()) {
      diagnostics.recordEvent("ADMIN_LOCKED")
      _state.value = AdminGateUiState.Locked()
    }
  }
}
