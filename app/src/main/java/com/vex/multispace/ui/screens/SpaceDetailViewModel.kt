package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.OperationRecord
import com.vex.multispace.domain.OperationRunner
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
  private val cloneOperations: OperationRunner<CloneState>,
  private val installOperations: OperationRunner<AppInstallState>,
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

  private val _deleted = MutableStateFlow(false)
  val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

  init {
    // The clone and the store install run in the process's own scope, so a screen that goes away
    // neither cancels them nor loses the outcome: the next screen reads the same record.
    viewModelScope.launch {
      cloneOperations.records.collect { records ->
        records[SpaceOperationKeys.clone(_space.value.id)]?.let { record ->
          _clone.value = record.state
          if (record.error != null) _error.value = record.error
        }
      }
    }
    viewModelScope.launch {
      installOperations.records.collect { records -> showInstalls(records) }
    }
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
    val key = SpaceOperationKeys.install(_space.value.id, app.packageName)
    installOperations.start(key, AppInstallState.Requested) { publish ->
      when (val opened = bridge.openPlayStore(app.packageName)) {
        is BridgeResult.Success -> Unit
        is BridgeResult.Unreachable ->
          return@start AppInstallState.Failed(DomainError.BridgeUnreachable)
        is BridgeResult.Error -> return@start AppInstallState.Failed(opened.error)
      }
      publish(AppInstallState.WaitingForUser)
      val added = packageGateway.awaitAddedInManagedProfile(app.packageName, INSTALL_TIMEOUT_MS)
      if (!added) return@start AppInstallState.TimedOut
      publish(AppInstallState.Verifying)
      loadApps()
      AppInstallState.Installed
    }
  }

  /**
   * Clones an app that is already on this phone into this space. Accepting the request is not
   * success: the app is only reported installed once it is really there.
   */
  fun cloneApp(app: SpaceApp) {
    val start = CloneStateMachine.reduce(_clone.value, CloneEvent.Requested(app.packageName))
    cloneOperations.start(SpaceOperationKeys.clone(_space.value.id), start) { publish ->
      repository.cloneIntoProfile(_space.value, app.packageName).fold(
        onSuccess = {
          val accepted = CloneStateMachine.reduce(start, CloneEvent.Accepted(app.packageName))
          publish(accepted)
          val installed = packageGateway.awaitAddedInManagedProfile(app.packageName, CLONE_TIMEOUT_MS)
          if (installed) loadApps()
          CloneStateMachine.reduce(accepted, CloneEvent.Verified(app.packageName, installed))
        },
        onFailure = { throwable ->
          val error = throwable.domainError()
          if (error == DomainError.CloneUnsupported) {
            CloneStateMachine.reduce(start, CloneEvent.Unsupported(app.packageName))
          } else {
            CloneStateMachine.reduce(start, CloneEvent.Failed(app.packageName, error))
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
    cloneOperations.forget(SpaceOperationKeys.clone(_space.value.id))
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

  fun consumeDeleted() {
    _deleted.value = false
  }

  /**
   * The installs this space has in flight or just finished. A package the phone refused is shown as
   * refused, never left at the state it was asked for.
   */
  private fun showInstalls(records: Map<String, OperationRecord<AppInstallState>>) {
    val prefix = SpaceOperationKeys.installPrefix(_space.value.id)
    val shown = mutableMapOf<String, AppInstallState>()
    for ((key, record) in records) {
      if (!key.startsWith(prefix)) continue
      val error = record.error
      // The screen asks by package name, so the space's part of the key must not leak into it.
      shown[key.removePrefix(prefix)] = if (error == null) record.state else AppInstallState.Failed(error)
    }
    _install.value = shown
  }

  private companion object {
    const val INSTALL_TIMEOUT_MS = 180_000L
    const val CLONE_TIMEOUT_MS = 90_000L
  }
}
