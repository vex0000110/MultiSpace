package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.FileShuttleGateway
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.model.AppInstallState
import com.vex.multispace.domain.model.CloneEvent
import com.vex.multispace.domain.model.CloneState
import com.vex.multispace.domain.model.CloneStateMachine
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.GoogleSetup
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.IsolationReadback
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceNames
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.model.UiState
import com.vex.multispace.domain.repository.SpaceRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SpaceDetailViewModel(
  initialSpace: SpaceItem,
  private val repository: SpaceRepository,
  private val bridge: ProfileBridge,
  private val packageGateway: PackageGateway,
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val fileShuttle: FileShuttleGateway? = null,
) : ViewModel() {
  private val _space = MutableStateFlow(initialSpace)
  val space: StateFlow<SpaceItem> = _space.asStateFlow()

  private val _apps = MutableStateFlow<UiState<List<SpaceApp>>>(UiState.Loading)
  val apps: StateFlow<UiState<List<SpaceApp>>> = _apps.asStateFlow()

  private val _primaryApps = MutableStateFlow<List<SpaceApp>>(emptyList())
  val primaryApps: StateFlow<List<SpaceApp>> = _primaryApps.asStateFlow()

  private val _install = MutableStateFlow<Map<String, AppInstallState>>(emptyMap())
  val install: StateFlow<Map<String, AppInstallState>> = _install.asStateFlow()

  private val _clone = MutableStateFlow<CloneState>(CloneState.Idle)
  val clone: StateFlow<CloneState> = _clone.asStateFlow()

  private val _isolation = MutableStateFlow<Set<IsolationControl>>(emptySet())
  val isolation: StateFlow<Set<IsolationControl>> = _isolation.asStateFlow()

  private val _isolationError = MutableStateFlow<DomainError?>(null)
  val isolationError: StateFlow<DomainError?> = _isolationError.asStateFlow()

  private val _google = MutableStateFlow<GoogleSetup>(GoogleSetup.Unknown)
  val google: StateFlow<GoogleSetup> = _google.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  /** Where the space put a file that just arrived. One shot: a replay would announce it twice. */
  private val _shuttleSent = MutableSharedFlow<String>(extraBufferCapacity = 1)
  val shuttleSent: SharedFlow<String> = _shuttleSent.asSharedFlow()

  private var installJob: Job? = null

  private val _deleted = MutableStateFlow(false)
  val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

  init {
    loadApps()
    loadIsolation()
  }

  /**
   * Seeds the switches from what the space reports about itself, so a restart cannot show a
   * hardened space as unprotected. A space that cannot answer keeps the switches as they are.
   */
  fun loadIsolation() {
    if (_space.value.type != SpaceType.MANAGED_PROFILE) return
    viewModelScope.launch(io) {
      val answer = bridge.readIsolation()
      if (answer is BridgeResult.Success) {
        _isolation.value = IsolationReadback.controlsFrom(answer.value)
      }
    }
  }

  fun loadApps() {
    viewModelScope.launch(io) {
      if (_space.value.type == SpaceType.EXTRA_USER) {
        // An extra user is a separate Android user: this copy cannot read its app list.
        _apps.value = UiState.Success(emptyList())
        return@launch
      }
      _apps.value = UiState.Loading
      repository.loadManagedApps().fold(
        onSuccess = { apps -> _apps.value = UiState.Success(apps) },
        onFailure = { _apps.value = UiState.Failure(it.domainError()) },
      )
    }
  }

  fun loadPrimaryApps(ownPackage: String) {
    viewModelScope.launch(io) {
      repository.loadPrimaryApps(ownPackage).onSuccess { _primaryApps.value = it }
    }
  }

  fun openApp(app: SpaceApp) {
    viewModelScope.launch(io) {
      packageGateway.launchInManagedProfile(app.packageName).fold(
        onSuccess = { _error.value = null },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun addApp(app: SpaceApp) {
    installJob?.cancel()
    installJob =
      viewModelScope.launch(io) {
        updateInstall(app.packageName, AppInstallState.Requested)
        when (val opened = bridge.openPlayStore(app.packageName)) {
          is BridgeResult.Success -> Unit
          is BridgeResult.Unreachable -> {
            updateInstall(app.packageName, AppInstallState.Failed(DomainError.BridgeUnreachable))
            return@launch
          }
          is BridgeResult.Error -> {
            updateInstall(app.packageName, AppInstallState.Failed(opened.error))
            return@launch
          }
        }
        updateInstall(app.packageName, AppInstallState.WaitingForUser)
        val added = packageGateway.awaitAddedInManagedProfile(app.packageName, INSTALL_TIMEOUT_MS)
        if (added) {
          updateInstall(app.packageName, AppInstallState.Verifying)
          loadApps()
          updateInstall(app.packageName, AppInstallState.Installed)
        } else {
          updateInstall(app.packageName, AppInstallState.TimedOut)
        }
      }
  }

  /**
   * Clones an app that is already on this phone into this space. Accepting the request is not
   * success: the app is only reported installed once it is really there.
   */
  fun cloneApp(app: SpaceApp) {
    installJob?.cancel()
    installJob =
      viewModelScope.launch(io) {
        _clone.value = CloneStateMachine.reduce(_clone.value, CloneEvent.Requested(app.packageName))
        repository.cloneIntoProfile(_space.value, app.packageName).fold(
          onSuccess = {
            _clone.value = CloneStateMachine.reduce(_clone.value, CloneEvent.Accepted(app.packageName))
            val installed = packageGateway.awaitAddedInManagedProfile(app.packageName, CLONE_TIMEOUT_MS)
            _clone.value =
              CloneStateMachine.reduce(
                _clone.value,
                CloneEvent.Verified(app.packageName, installed),
              )
            if (installed) loadApps()
          },
          onFailure = { throwable ->
            val error = throwable.domainError()
            _clone.value =
              if (error == DomainError.CloneUnsupported) {
                CloneStateMachine.reduce(_clone.value, CloneEvent.Unsupported(app.packageName))
              } else {
                CloneStateMachine.reduce(_clone.value, CloneEvent.Failed(app.packageName, error))
              }
          },
        )
      }
  }

  /** Reads whether this space already has a Play Store. */
  fun checkGoogle() {
    viewModelScope.launch(io) {
      if (_space.value.type != SpaceType.MANAGED_PROFILE) {
        _google.value = GoogleSetup.StoreMissing
        return@launch
      }
      // A profile that was read and has no store is a fact, not an unknown state.
      _google.value =
        if (repository.isPlayStoreInProfile()) {
          GoogleSetup.StoreReady
        } else {
          GoogleSetup.StoreMissing
        }
    }
  }

  /** Turns on Play Store, Play services and the Google services framework in this space. */
  fun setUpGoogle() {
    viewModelScope.launch(io) {
      _google.value = GoogleSetup.Working
      repository.setUpGoogle(_space.value).fold(
        onSuccess = { storeReady ->
          _google.value = if (storeReady) GoogleSetup.StoreReady else GoogleSetup.StoreMissing
        },
        onFailure = { _google.value = GoogleSetup.Failed(it.domainError()) },
      )
    }
  }

  /** Opens the system screen where the user adds their own Google account to this space. */
  fun openGoogleAccount() {
    viewModelScope.launch(io) {
      repository.openGoogleAccountSetup(_space.value).onFailure {
        _error.value = it.domainError()
      }
    }
  }

  /** Switches one isolation control, and only records it once the space confirmed it. */
  fun setIsolation(
    control: IsolationControl,
    enabled: Boolean,
  ) {
    viewModelScope.launch(io) {
      repository.applyIsolation(_space.value, control, enabled).fold(
        onSuccess = {
          _isolationError.value = null
          _isolation.value = if (enabled) _isolation.value + control else _isolation.value - control
        },
        onFailure = { _isolationError.value = it.domainError() },
      )
    }
  }

  fun useSpaceHome() {
    viewModelScope.launch(io) {
      repository.setSpaceHome(_space.value).fold(
        onSuccess = {
          _isolationError.value = null
          _isolation.value = _isolation.value + IsolationControl.SPACE_HOME
        },
        onFailure = { _isolationError.value = it.domainError() },
      )
    }
  }

  fun applySpaceTimeZone(zoneId: String) {
    viewModelScope.launch(io) {
      repository.setSpaceTimeZone(_space.value, zoneId).fold(
        onSuccess = {
          _isolationError.value = null
          _isolation.value = _isolation.value + IsolationControl.SPACE_TIMEZONE
        },
        onFailure = { _isolationError.value = it.domainError() },
      )
    }
  }

  fun setPersonalAppsSuspended(suspended: Boolean) {
    viewModelScope.launch(io) {
      repository.setPersonalAppsSuspended(suspended).fold(
        onSuccess = { count ->
          if (suspended && count == 0) {
            // Nothing was paused, so the switch must not claim it was.
            _isolation.value = _isolation.value - IsolationControl.SUSPEND_PERSONAL_APPS
            _isolationError.value = DomainError.Unexpected("SUSPEND_NOTHING")
          } else {
            _isolationError.value = null
            _isolation.value =
              if (suspended) {
                _isolation.value + IsolationControl.SUSPEND_PERSONAL_APPS
              } else {
                _isolation.value - IsolationControl.SUSPEND_PERSONAL_APPS
              }
          }
        },
        onFailure = { _isolationError.value = it.domainError() },
      )
    }
  }

  fun clearIsolationError() {
    _isolationError.value = null
  }

  fun resetClone() {
    _clone.value = CloneState.Idle
  }

  fun rename(
    newName: String,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch(io) {
      repository.renameSpace(_space.value, newName).fold(
        onSuccess = {
          // Show the name the phone really stored, not the raw text that was typed.
          _space.value = _space.value.copy(name = SpaceNames.normalize(newName) ?: _space.value.name)
          _error.value = null
          onDone()
        },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun delete() {
    viewModelScope.launch(io) {
      repository.deleteSpace(_space.value).fold(
        onSuccess = { _deleted.value = true },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun switchTo() {
    viewModelScope.launch(io) {
      repository.switchToSpace(_space.value).fold(
        onSuccess = { _error.value = null },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  fun setPaused(paused: Boolean) {
    viewModelScope.launch(io) {
      repository.setManagedProfilePaused(paused).fold(
        onSuccess = { isPaused ->
          _space.value = _space.value.copy(isPaused = isPaused, isActive = !isPaused)
          if (isPaused) _apps.value = UiState.Success(emptyList()) else loadApps()
        },
        onFailure = { _error.value = it.domainError() },
      )
    }
  }

  /** Sends one document into this space, piece by piece. */
  fun sendFile(uri: String) {
    val shuttle = fileShuttle ?: return
    viewModelScope.launch(io) {
      shuttle.send(uri).fold(
        onSuccess = { path ->
          _error.value = null
          _shuttleSent.tryEmit(path)
        },
        onFailure = { throwable -> _error.value = throwable.domainError() },
      )
    }
  }

  fun clearError() {
    _error.value = null
  }

  /** Called when the screen goes away: stop waiting for an install nobody is watching. */
  fun stopWatching() {
    installJob?.cancel()
    installJob = null
  }

  fun consumeDeleted() {
    _deleted.value = false
  }

  private fun updateInstall(
    packageName: String,
    state: AppInstallState,
  ) {
    _install.value = _install.value + (packageName to state)
  }

  private companion object {
    const val INSTALL_TIMEOUT_MS = 180_000L
    const val CLONE_TIMEOUT_MS = 90_000L
  }
}
