package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.OperationRecord
import com.vex.multispace.domain.OperationRunner
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.repository.SpaceCreationRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CreateSpaceViewModel(
  private val repository: SpaceCreationRepository,
  private val operations: OperationRunner<CreationState>,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _state = MutableStateFlow<CreationState>(CreationState.Checking)
  val state: StateFlow<CreationState> = _state.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    // A creation started on an earlier visit may still be running, or may have finished while this
    // screen was gone. The runner keeps that, so the screen shows what the phone did.
    viewModelScope.launch {
      operations.records.collect { records -> records[CREATE_KEY]?.let(::show) }
    }
    if (operations.record(CREATE_KEY) == null) check()
  }

  fun check() {
    viewModelScope.launch(io) {
      // A creation in flight owns the screen: re-reading the device would only overwrite it.
      if (operations.record(CREATE_KEY) != null) return@launch
      _error.value = null
      _state.value = CreationState.Checking
      val checked = repository.check()
      if (operations.record(CREATE_KEY) == null) _state.value = checked
    }
  }

  fun createExtraUser(name: String) {
    operations.start(CREATE_KEY, CreationState.CreatingUser) { publish ->
      publish(CreationState.CreatingUser)
      repository.createExtraUser(name).fold(
        onSuccess = { item -> CreationState.UserCreated(item.name) },
        onFailure = { throwable -> CreationState.Failed(throwable.domainError()) },
      )
    }
  }

  /** Called once the user has seen the outcome: the next visit checks the device again. */
  fun acknowledgeOutcome() {
    val record = operations.record(CREATE_KEY)
    if (record == null || record.finished) {
      operations.forget(CREATE_KEY)
      check()
    }
  }

  fun clearError() {
    _error.value = null
  }

  private fun show(record: OperationRecord<CreationState>) {
    _state.value = if (record.error == null) record.state else CreationState.Failed(record.error)
  }

  private companion object {
    const val CREATE_KEY = "create-space"
  }
}
