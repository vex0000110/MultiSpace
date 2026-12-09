package com.example.multispace.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.DomainException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AppsUiContent(
  val allApps: List<AppEntry>,
  val filteredApps: List<AppEntry>,
  val searchQuery: String,
  val activeClonePackage: String?,
  val activeCloneLabel: String?,
  val cloneFlowState: CloneFlowState,
  val actionError: DomainError? = null,
)

class AppsViewModel(
  private val cloneRepository: CloneRepository,
  private val ownPackageName: String,
) : ViewModel() {

  private val _uiState = MutableStateFlow<UiState<AppsUiContent>>(UiState.Loading)
  val uiState: StateFlow<UiState<AppsUiContent>> = _uiState.asStateFlow()

  private var cachedApps: List<AppEntry> = emptyList()
  private var searchQuery: String = ""
  private var activeClonePackage: String? = null
  private var latestFlows: Map<String, CloneFlowState> = emptyMap()
  private var actionError: DomainError? = null

  init {
    viewModelScope.launch {
      cloneRepository.cloneFlows.collect { flows ->
        latestFlows = flows
        if (cachedApps.isNotEmpty()) {
          publishContent()
        }
      }
    }
    viewModelScope.launch {
      cloneRepository.observeWorkChanges().collect {
        refreshApps(showLoading = false)
      }
    }
    refreshApps(showLoading = true)
  }

  fun refreshApps(showLoading: Boolean = true) {
    if (showLoading) {
      _uiState.value = UiState.Loading
    }
    viewModelScope.launch {
      val result = cloneRepository.loadPrimaryApps(ownPackageName)
      result.fold(
        onSuccess = { list ->
          cachedApps = list
          publishContent()
        },
        onFailure = { err ->
          val domainErr = (err as? DomainException)?.domainError ?: DomainError.Unexpected("APPS")
          _uiState.value = UiState.Error(domainErr)
        },
      )
    }
  }

  fun updateSearch(query: String) {
    searchQuery = query
    if (cachedApps.isNotEmpty() || _uiState.value is UiState.Empty) {
      publishContent()
    }
  }

  fun startClone(app: AppEntry) {
    activeClonePackage = app.packageName
    actionError = null
    publishContent()
    viewModelScope.launch {
      val resultState = cloneRepository.startClone(app.packageName)
      if (resultState is CloneFlowState.Installed) {
        refreshApps(showLoading = false)
      }
    }
  }

  fun checkAgain() {
    val pkg = activeClonePackage ?: return
    viewModelScope.launch {
      val resultState = cloneRepository.checkAgain(pkg)
      if (resultState is CloneFlowState.Installed) {
        refreshApps(showLoading = false)
      }
    }
  }

  fun dismissCloneDialog() {
    val pkg = activeClonePackage
    activeClonePackage = null
    if (pkg != null) {
      cloneRepository.resetCloneFlow(pkg)
    }
    publishContent()
  }

  fun openClone(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.openClone(packageName)
      if (res.isFailure) {
        actionError = (res.exceptionOrNull() as? DomainException)?.domainError
          ?: DomainError.ActivityLaunchFailed(isPrimaryProfile = false)
        publishContent()
      }
    }
  }

  fun openInPrimary(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.openInPrimaryProfile(packageName)
      if (res.isFailure) {
        actionError = (res.exceptionOrNull() as? DomainException)?.domainError
          ?: DomainError.ActivityLaunchFailed(isPrimaryProfile = true)
        publishContent()
      }
    }
  }

  fun removeClone(packageName: String) {
    viewModelScope.launch {
      val res = cloneRepository.removeClone(packageName)
      res.fold(
        onSuccess = { refreshApps(showLoading = false) },
        onFailure = { err ->
          actionError = (err as? DomainException)?.domainError ?: DomainError.Unexpected("REMOVE")
          publishContent()
        },
      )
    }
  }

  fun clearActionError() {
    actionError = null
    publishContent()
  }

  private fun publishContent() {
    val q = searchQuery.trim()
    val filtered =
      if (q.isEmpty()) {
        cachedApps
      } else {
        cachedApps.filter {
          it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
      }
    if (cachedApps.isEmpty()) {
      _uiState.value = UiState.Empty()
      return
    }
    val activePkg = activeClonePackage
    val activeLabel = activePkg?.let { p -> cachedApps.firstOrNull { it.packageName == p }?.label }
    val flow = activePkg?.let { latestFlows[it] } ?: CloneFlowState.Idle
    _uiState.value =
      UiState.Success(
        AppsUiContent(
          allApps = cachedApps,
          filteredApps = filtered,
          searchQuery = searchQuery,
          activeClonePackage = activePkg,
          activeCloneLabel = activeLabel,
          cloneFlowState = flow,
          actionError = actionError,
        ),
      )
  }
}
