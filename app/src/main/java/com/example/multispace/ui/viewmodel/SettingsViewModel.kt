package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.gateway.AdminAuthGateway
import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.model.DiagnosticsSnapshot
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.SecurityStatus
import com.example.multispace.domain.model.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SettingsFeedback {
  RENAMED,
  PIN_CHANGED,
  PAUSE_MANUAL_FALLBACK,
  DELETE_MANUAL_FALLBACK,
}

data class SettingsUiContent(
  val profileName: String,
  val isPaused: Boolean,
  val cloneCount: Int,
  val securityStatus: SecurityStatus,
  val diagnostics: DiagnosticsSnapshot,
  val feedback: SettingsFeedback? = null,
  val actionError: DomainError? = null,
  val profileDeleted: Boolean = false,
)

class SettingsViewModel(
  private val profileGateway: ProfileGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
  private val adminAuthGateway: AdminAuthGateway,
  private val diagnosticsGateway: DiagnosticsGateway,
) : ViewModel() {

  private val _uiState = MutableStateFlow<UiState<SettingsUiContent>>(UiState.Loading)
  val uiState: StateFlow<UiState<SettingsUiContent>> = _uiState.asStateFlow()

  private var feedback: SettingsFeedback? = null
  private var actionError: DomainError? = null
  private var profileDeleted: Boolean = false

  init {
    refresh(showLoading = true)
  }

  fun refresh(showLoading: Boolean = false) {
    if (showLoading) {
      _uiState.value = UiState.Loading
    }
    viewModelScope.launch {
      val present = profileGateway.isWorkProfilePresent()
      if (!present) {
        profileDeleted = true
      }
      val paused = profileGateway.isWorkProfilePaused()
      val cloneCount =
        if (present && !paused) {
          packageGateway.getWorkApps().getOrDefault(emptyList()).size
        } else {
          0
        }
      val profileStateSummary =
        when {
          !present -> "NONE"
          paused -> "PAUSED"
          else -> "ACTIVE"
        }
      val secStatus = diagnosticsGateway.getSecurityStatus()
      val diag = diagnosticsGateway.getSnapshot(profileStateSummary, secStatus)
      _uiState.value =
        UiState.Success(
          SettingsUiContent(
            profileName = profileGateway.getSavedProfileName(),
            isPaused = paused,
            cloneCount = cloneCount,
            securityStatus = secStatus,
            diagnostics = diag,
            feedback = feedback,
            actionError = actionError,
            profileDeleted = profileDeleted,
          ),
        )
    }
  }

  fun renameProfile(newName: String) {
    val trimmed = newName.trim()
    if (trimmed.isEmpty() || trimmed.length > 40) {
      actionError = DomainError.InvalidInput("profileName")
      refresh(showLoading = false)
      return
    }
    viewModelScope.launch {
      when (val res = bridge.renameProfile(trimmed)) {
        is BridgeResult.Success -> {
          profileGateway.saveProfileName(trimmed)
          diagnosticsGateway.recordEvent("PROFILE_RENAMED")
          feedback = SettingsFeedback.RENAMED
          actionError = null
        }
        is BridgeResult.Unreachable -> {
          actionError = DomainError.BridgeUnreachable
        }
        is BridgeResult.Error -> {
          actionError = res.error
        }
      }
      refresh(showLoading = false)
    }
  }

  fun togglePause(paused: Boolean) {
    viewModelScope.launch {
      val res = profileGateway.requestQuietMode(paused)
      val actualPaused = profileGateway.isWorkProfilePaused()
      if (res.isSuccess && actualPaused == paused) {
        diagnosticsGateway.recordEvent(if (paused) "PROFILE_PAUSED" else "PROFILE_RESUMED")
        feedback = null
        actionError = null
      } else {
        diagnosticsGateway.recordEvent("QUIET_MODE_FALLBACK")
        feedback = SettingsFeedback.PAUSE_MANUAL_FALLBACK
      }
      refresh(showLoading = false)
    }
  }

  fun deleteProfile() {
    viewModelScope.launch {
      val res = bridge.wipeProfile()
      val stillPresent = profileGateway.isWorkProfilePresent()
      if (!stillPresent || res is BridgeResult.Success) {
        diagnosticsGateway.recordEvent("PROFILE_WIPED")
        profileDeleted = !profileGateway.isWorkProfilePresent()
        if (profileDeleted) {
          feedback = null
          actionError = null
        } else {
          feedback = SettingsFeedback.DELETE_MANUAL_FALLBACK
        }
      } else {
        diagnosticsGateway.recordEvent("PROFILE_WIPE_FALLBACK")
        feedback = SettingsFeedback.DELETE_MANUAL_FALLBACK
      }
      refresh(showLoading = false)
    }
  }

  fun changeAdminPin(currentPin: String, newPin: String) {
    val res = adminAuthGateway.changeAdminPin(currentPin, newPin)
    if (res.isSuccess) {
      diagnosticsGateway.recordEvent("ADMIN_PIN_CHANGED")
      feedback = SettingsFeedback.PIN_CHANGED
      actionError = null
    } else {
      actionError = DomainError.SecurityDenied
    }
    refresh(showLoading = false)
  }

  fun clearMessages() {
    feedback = null
    actionError = null
    refresh(showLoading = false)
  }
}
