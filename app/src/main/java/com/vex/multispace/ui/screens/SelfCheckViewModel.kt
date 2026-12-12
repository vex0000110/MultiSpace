package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.SelfCheckRunner
import com.vex.multispace.domain.model.SelfCheckLine
import com.vex.multispace.domain.model.SelfCheckReport
import com.vex.multispace.domain.model.waitingSelfCheckLines
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the self-check. The steps run one after another on the IO dispatcher and the screen
 * follows them as they land, so a step that hangs is visible as the step that is running.
 */
class SelfCheckViewModel(
  private val runner: SelfCheckRunner,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  // The steps are on screen before anything runs: the screen says what it will do, not just that it
  // can do something.
  private val _lines = MutableStateFlow(waitingSelfCheckLines())
  val lines: StateFlow<List<SelfCheckLine>> = _lines.asStateFlow()

  private val _running = MutableStateFlow(false)
  val running: StateFlow<Boolean> = _running.asStateFlow()

  private val _report = MutableStateFlow<SelfCheckReport?>(null)
  val report: StateFlow<SelfCheckReport?> = _report.asStateFlow()

  fun run() {
    if (_running.value) return
    viewModelScope.launch(io) {
      _running.value = true
      _lines.value = waitingSelfCheckLines()
      _report.value = runner.run { progress -> _lines.value = progress }
      _running.value = false
    }
  }
}
