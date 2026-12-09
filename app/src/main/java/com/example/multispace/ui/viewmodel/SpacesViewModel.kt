package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.repository.SpaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SpacesNotice {
  data object SwitchNeedsSystemUi : SpacesNotice

  data object PauseNeedsSystemUi : SpacesNotice

  data class ActionError(val error: DomainError) : SpacesNotice
}

data class SpacesUiContent(
  val spaces: List<SpaceItem>,
  val notice: SpacesNotice? = null,
)

class SpacesViewModel(
  private val spaceRepository: SpaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow<UiState<SpacesUiContent>>(UiState.Loading)
  val uiState: StateFlow<UiState<SpacesUiContent>> = _uiState.asStateFlow()

  private var currentSpaces: List<SpaceItem> = emptyList()
  private var notice: SpacesNotice? = null

  init {
    refresh(showLoading = true)
  }

  fun refresh(showLoading: Boolean = true) {
    if (showLoading) {
      _uiState.value = UiState.Loading
    }
    viewModelScope.launch {
      spaceRepository.loadSpaces().fold(
        onSuccess = { list ->
          currentSpaces = list
          publish()
        },
        onFailure = { err ->
          val domainError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("SPACES")
          _uiState.value = UiState.Error(domainError)
        },
      )
    }
  }

  fun renameSpace(space: SpaceItem, newName: String) {
    viewModelScope.launch {
      spaceRepository.renameSpace(space, newName).fold(
        onSuccess = { refresh(showLoading = false) },
        onFailure = { err ->
          notice =
            SpacesNotice.ActionError(
              (err as? DomainException)?.domainError ?: DomainError.Unexpected("RENAME"),
            )
          publish()
        },
      )
    }
  }

  fun switchToSpace(space: SpaceItem) {
    viewModelScope.launch {
      val result = spaceRepository.switchToSpace(space)
      result.fold(
        onSuccess = { verifiedActive ->
          if (!verifiedActive) {
            notice = SpacesNotice.SwitchNeedsSystemUi
            publish()
          } else {
            refresh(showLoading = false)
          }
        },
        onFailure = {
          notice = SpacesNotice.SwitchNeedsSystemUi
          publish()
        },
      )
    }
  }

  fun toggleManagedPause(currentlyPaused: Boolean) {
    viewModelScope.launch {
      val targetPaused = !currentlyPaused
      val result = spaceRepository.setManagedProfilePaused(targetPaused)
      result.fold(
        onSuccess = { actualPaused ->
          if (actualPaused != targetPaused) {
            notice = SpacesNotice.PauseNeedsSystemUi
          }
          refresh(showLoading = false)
        },
        onFailure = {
          notice = SpacesNotice.PauseNeedsSystemUi
          publish()
        },
      )
    }
  }

  fun deleteSpace(space: SpaceItem) {
    viewModelScope.launch {
      spaceRepository.deleteSpace(space).fold(
        onSuccess = { refresh(showLoading = false) },
        onFailure = { err ->
          notice =
            SpacesNotice.ActionError(
              (err as? DomainException)?.domainError ?: DomainError.Unexpected("DELETE"),
            )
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
    if (currentSpaces.isEmpty()) {
      _uiState.value = UiState.Empty()
    } else {
      _uiState.value = UiState.Success(SpacesUiContent(spaces = currentSpaces, notice = notice))
    }
  }
}
