package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceApp
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.SpaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SpaceDetailUiContent(
  val space: SpaceItem,
  val installedApps: List<SpaceApp>,
  val personalApps: List<AppEntry>,
  val filteredPersonalApps: List<AppEntry>,
  val searchQuery: String,
  val activeClonePackage: String?,
  val activeCloneLabel: String?,
  val cloneFlowState: CloneFlowState,
  val actionError: DomainError? = null,
  val switchNeedsSystemUi: Boolean = false,
  val spaceDeleted: Boolean = false,
)

class SpaceDetailViewModel(
  initialSpace: SpaceItem,
  private val spaceRepository: SpaceRepository,
  private val cloneRepository: CloneRepository,
  private val ownPackageName: String,
) : ViewModel() {

  private val _uiState = MutableStateFlow<UiState<SpaceDetailUiContent>>(UiState.Loading)
  val uiState: StateFlow<UiState<SpaceDetailUiContent>> = _uiState.asStateFlow()

  private var currentSpace: SpaceItem = initialSpace
  private var installedApps: List<SpaceApp> = emptyList()
  private var personalApps: List<AppEntry> = emptyList()
  private var searchQuery: String = ""
  private var activeClonePkg: String? = null
  private var latestFlows: Map<String, CloneFlowState> = emptyMap()
  private var actionError: DomainError? = null
  private var switchNeedsSystemUi: Boolean = false
  private var spaceDeleted: Boolean = false

  init {
    viewModelScope.launch {
      cloneRepository.cloneFlows.collect { flows ->
        latestFlows = flows
        if (_uiState.value is UiState.Success) {
          publish()
        }
      }
    }
    viewModelScope.launch {
      cloneRepository.observeManagedChanges().collect {
        if (currentSpace.type == SpaceType.MANAGED_PROFILE) {
          refresh(showLoading = false)
        }
      }
    }
    refresh(showLoading = true)
  }

  fun refresh(showLoading: Boolean = true) {
    if (showLoading) {
      _uiState.value = UiState.Loading
    }
    viewModelScope.launch {
      if (currentSpace.type == SpaceType.EXTRA_USER) {
        val spacesRes = spaceRepository.loadSpaces()
        val updated = spacesRes.getOrNull()?.firstOrNull { it.id == currentSpace.id }
        if (updated != null) {
          currentSpace = updated
        }
        publish()
        return@launch
      }

      val installedRes = cloneRepository.loadManagedApps()
      val personalRes = cloneRepository.loadPersonalApps(ownPackageName)
      installedRes.fold(
        onSuccess = { list ->
          installedApps = list
          personalApps = personalRes.getOrDefault(emptyList())
          publish()
        },
        onFailure = { err ->
          val domainErr = (err as? DomainException)?.domainError ?: DomainError.Unexpected("DETAIL")
          _uiState.value = UiState.Error(domainErr)
        },
      )
    }
  }

  fun updateSearch(query: String) {
    searchQuery = query
    publish()
  }

  fun startClone(app: AppEntry) {
    activeClonePkg = app.packageName
    actionError = null
    publish()
    viewModelScope.launch {
      val result = cloneRepository.startClone(app.packageName)
      if (result is CloneFlowState.Installed) {
        refresh(showLoading = false)
      }
    }
  }

  fun checkAgain() {
    val pkg = activeClonePkg ?: return
    viewModelScope.launch {
      val result = cloneRepository.checkAgain(pkg)
      if (result is CloneFlowState.Installed) {
        refresh(showLoading = false)
      }
    }
  }

  fun dismissCloneDialog() {
    val pkg = activeClonePkg
    activeClonePkg = null
    if (pkg != null) {
      cloneRepository.resetCloneFlow(pkg)
    }
    publish()
  }

  fun launchApp(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.launchManagedApp(packageName)
      if (res.isFailure) {
        actionError =
          (res.exceptionOrNull() as? DomainException)?.domainError ?: DomainError.ActivityLaunchFailed
        publish()
      }
    }
  }

  fun removeApp(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.removeManagedApp(packageName)
      res.fold(
        onSuccess = { refresh(showLoading = false) },
        onFailure = { err ->
          actionError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("REMOVE")
          publish()
        },
      )
    }
  }

  fun switchExtraSpace() {
    viewModelScope.launch {
      val res = spaceRepository.switchToSpace(currentSpace)
      res.fold(
        onSuccess = { active ->
          if (!active) {
            switchNeedsSystemUi = true
            publish()
          } else {
            refresh(showLoading = false)
          }
        },
        onFailure = {
          switchNeedsSystemUi = true
          publish()
        },
      )
    }
  }

  fun renameSpace(newName: String) {
    viewModelScope.launch {
      spaceRepository.renameSpace(currentSpace, newName).fold(
        onSuccess = {
          currentSpace = currentSpace.copy(name = newName.trim())
          publish()
        },
        onFailure = { err ->
          actionError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("RENAME")
          publish()
        },
      )
    }
  }

  fun deleteSpace() {
    viewModelScope.launch {
      spaceRepository.deleteSpace(currentSpace).fold(
        onSuccess = {
          spaceDeleted = true
          publish()
        },
        onFailure = { err ->
          actionError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("DELETE")
          publish()
        },
      )
    }
  }

  fun clearMessages() {
    actionError = null
    switchNeedsSystemUi = false
    publish()
  }

  private fun publish() {
    val q = searchQuery.trim()
    val filtered =
      if (q.isEmpty()) {
        personalApps
      } else {
        personalApps.filter {
          it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
      }
    val pkg = activeClonePkg
    val label = pkg?.let { p -> personalApps.firstOrNull { it.packageName == p }?.label }
    val flow = pkg?.let { latestFlows[it] } ?: CloneFlowState.Idle
    _uiState.value =
      UiState.Success(
        SpaceDetailUiContent(
          space = currentSpace,
          installedApps = installedApps,
          personalApps = personalApps,
          filteredPersonalApps = filtered,
          searchQuery = searchQuery,
          activeClonePackage = pkg,
          activeCloneLabel = label,
          cloneFlowState = flow,
          actionError = actionError,
          switchNeedsSystemUi = switchNeedsSystemUi,
          spaceDeleted = spaceDeleted,
        ),
      )
  }
}
