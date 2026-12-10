package com.vex.multispace.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.domain.model.DeviceSetup
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.FeatureVerdict
import com.vex.multispace.domain.model.ProvisioningText
import com.vex.multispace.domain.repository.SetupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds one reading of the device plus the QR payload built from it. The reading is repeated only
 * when the user asks, because the owner state can change under us (adb, factory reset, profile).
 */
class SetupViewModel(
  private val repository: SetupRepository,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _setup = MutableStateFlow<DeviceSetup?>(null)
  val setup: StateFlow<DeviceSetup?> = _setup.asStateFlow()

  private val _verdicts = MutableStateFlow<List<FeatureVerdict>>(emptyList())
  val verdicts: StateFlow<List<FeatureVerdict>> = _verdicts.asStateFlow()

  private val _apkUrl = MutableStateFlow("")
  val apkUrl: StateFlow<String> = _apkUrl.asStateFlow()

  private val _qrPayload = MutableStateFlow<String?>(null)
  val qrPayload: StateFlow<String?> = _qrPayload.asStateFlow()

  private val _error = MutableStateFlow<DomainError?>(null)
  val error: StateFlow<DomainError?> = _error.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    // Reading the phone means package manager, device policy and a signature digest: not the main
    // thread's work, and the screen shows the result as soon as it lands.
    viewModelScope.launch(io) {
      repository.load().fold(
        onSuccess = { loaded ->
          _setup.value = loaded
          _verdicts.value = repository.verdicts(loaded)
          _error.value = null
          rebuildQr()
        },
        onFailure = { _error.value = DomainError.Unexpected("SETUP_INSPECT") },
      )
    }
  }

  /** The command the user copies to their computer. Null until the device has been read. */
  fun adbCommand(): String? =
    _setup.value?.let {
      ProvisioningText.adbDeviceOwnerCommand(it.appPackage, it.adminComponent)
    }

  fun setApkUrl(url: String) {
    _apkUrl.value = url
    rebuildQr()
  }

  fun clearError() {
    _error.value = null
  }

  /** A QR code is only offered when the link is usable and this build's checksum is known. */
  private fun rebuildQr() {
    val loaded = _setup.value
    val checksum = loaded?.signatureChecksum
    val url = _apkUrl.value
    _qrPayload.value =
      if (loaded != null && checksum != null && ProvisioningText.isUsableApkUrl(url)) {
        ProvisioningText.deviceOwnerQrJson(
          adminComponent = ProvisioningText.fullComponent(loaded.appPackage, loaded.adminComponent),
          apkUrl = url,
          checksum = checksum,
        )
      } else {
        null
      }
  }
}
