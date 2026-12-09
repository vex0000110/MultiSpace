package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.FreezeBatchResult
import com.example.multispace.domain.model.TokenDuration
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.DomainException
import com.example.multispace.domain.repository.TokenRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ClonesNotice {
  data class BatchFreezeDone(val result: FreezeBatchResult, val frozen: Boolean) : ClonesNotice

  data object SystemAppCannotUninstall : ClonesNotice

  data object TokenIssued : ClonesNotice

  data object TokenRevoked : ClonesNotice

  data class ExpiredEnforced(val count: Int) : ClonesNotice

  data class ActionError(val error: DomainError) : ClonesNotice
}

data class ClonesUiContent(
  val clones: List<CloneApp>,
  val selectedTokenClone: CloneApp? = null,
  val helpClone: CloneApp? = null,
  val notice: ClonesNotice? = null,
)

class ClonesViewModel(
  private val cloneRepository: CloneRepository,
  private val tokenRepository: TokenRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow<UiState<ClonesUiContent>>(UiState.Loading)
  val uiState: StateFlow<UiState<ClonesUiContent>> = _uiState.asStateFlow()

  private var currentClones: List<CloneApp> = emptyList()
  private var selectedTokenPkg: String? = null
  private var helpClonePkg: String? = null
  private var notice: ClonesNotice? = null

  init {
    viewModelScope.launch {
      cloneRepository.observeWorkChanges().collect {
        refresh(showLoading = false)
      }
    }
    refresh(showLoading = true)
  }

  fun refresh(showLoading: Boolean = true) {
    if (showLoading) {
      _uiState.value = UiState.Loading
    }
    viewModelScope.launch {
      // Enforce any expired offline tokens on refresh
      tokenRepository.enforceExpiredTokens()
      cloneRepository.loadWorkClones().fold(
        onSuccess = { list ->
          currentClones = list
          publish()
        },
        onFailure = { err ->
          val domainError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("CLONES")
          _uiState.value = UiState.Error(domainError)
        },
      )
    }
  }

  fun openClone(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.openClone(packageName)
      if (res.isFailure) {
        notice =
          ClonesNotice.ActionError(
            (res.exceptionOrNull() as? DomainException)?.domainError
              ?: DomainError.ActivityLaunchFailed(isPrimaryProfile = false),
          )
        publish()
      }
    }
  }

  fun openInPrimary(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.openInPrimaryProfile(packageName)
      if (res.isFailure) {
        notice =
          ClonesNotice.ActionError(
            (res.exceptionOrNull() as? DomainException)?.domainError
              ?: DomainError.ActivityLaunchFailed(isPrimaryProfile = true),
          )
        publish()
      }
    }
  }

  fun toggleFreeze(clone: CloneApp) {
    viewModelScope.launch {
      val targetFrozen = !clone.isSuspended
      val res = cloneRepository.setFrozen(clone.packageName, targetFrozen)
      res.fold(
        onSuccess = { batch ->
          if (batch.failedPackages.isNotEmpty()) {
            notice = ClonesNotice.BatchFreezeDone(batch, targetFrozen)
          }
          refresh(showLoading = false)
        },
        onFailure = { err ->
          notice = ClonesNotice.ActionError((err as? DomainException)?.domainError ?: DomainError.Unexpected("FREEZE"))
          publish()
        },
      )
    }
  }

  fun freezeAll(frozen: Boolean) {
    viewModelScope.launch {
      val res = cloneRepository.setAllFrozen(frozen)
      res.fold(
        onSuccess = { batch ->
          notice = ClonesNotice.BatchFreezeDone(batch, frozen)
          refresh(showLoading = false)
        },
        onFailure = { err ->
          notice = ClonesNotice.ActionError((err as? DomainException)?.domainError ?: DomainError.Unexpected("FREEZE_ALL"))
          publish()
        },
      )
    }
  }

  fun removeClone(clone: CloneApp) {
    if (clone.isSystemApp) {
      notice = ClonesNotice.SystemAppCannotUninstall
      publish()
      return
    }
    viewModelScope.launch {
      val res = cloneRepository.removeClone(clone.packageName)
      res.fold(
        onSuccess = { refresh(showLoading = false) },
        onFailure = { err ->
          val domainError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("REMOVE")
          notice =
            if (domainError == DomainError.SystemAppCannotUninstall) {
              ClonesNotice.SystemAppCannotUninstall
            } else {
              ClonesNotice.ActionError(domainError)
            }
          publish()
        },
      )
    }
  }

  fun openTokenSheet(clone: CloneApp) {
    selectedTokenPkg = clone.packageName
    publish()
  }

  fun closeTokenSheet() {
    selectedTokenPkg = null
    publish()
  }

  fun openHelpDialog(clone: CloneApp) {
    helpClonePkg = clone.packageName
    publish()
  }

  fun closeHelpDialog() {
    helpClonePkg = null
    publish()
  }

  fun issueToken(packageName: String, duration: TokenDuration) {
    viewModelScope.launch {
      val res = tokenRepository.issueAndActivateToken(packageName, duration)
      res.fold(
        onSuccess = {
          notice = ClonesNotice.TokenIssued
          refresh(showLoading = false)
        },
        onFailure = { err ->
          notice = ClonesNotice.ActionError((err as? DomainException)?.domainError ?: DomainError.Unexpected("TOKEN"))
          publish()
        },
      )
    }
  }

  fun revokeToken(packageName: String, keepGatingEnabled: Boolean) {
    viewModelScope.launch {
      val res = tokenRepository.revokeAndLock(packageName, keepGatingEnabled)
      res.fold(
        onSuccess = {
          notice = ClonesNotice.TokenRevoked
          refresh(showLoading = false)
        },
        onFailure = { err ->
          notice = ClonesNotice.ActionError((err as? DomainException)?.domainError ?: DomainError.Unexpected("REVOKE"))
          publish()
        },
      )
    }
  }

  fun enforceExpiredTokens() {
    viewModelScope.launch {
      val res = tokenRepository.enforceExpiredTokens()
      res.fold(
        onSuccess = { count ->
          notice = ClonesNotice.ExpiredEnforced(count)
          refresh(showLoading = false)
        },
        onFailure = { err ->
          notice = ClonesNotice.ActionError((err as? DomainException)?.domainError ?: DomainError.Unexpected("ENFORCE"))
          publish()
        },
      )
    }
  }

  fun clearNotice() {
    notice = null
    publish()
  }

  private fun publish() {
    if (currentClones.isEmpty()) {
      _uiState.value = UiState.Empty()
      return
    }
    val selected = selectedTokenPkg?.let { pkg -> currentClones.firstOrNull { it.packageName == pkg } }
    val help = helpClonePkg?.let { pkg -> currentClones.firstOrNull { it.packageName == pkg } }
    _uiState.value =
      UiState.Success(
        ClonesUiContent(
          clones = currentClones,
          selectedTokenClone = selected,
          helpClone = help,
          notice = notice,
        ),
      )
  }
}
