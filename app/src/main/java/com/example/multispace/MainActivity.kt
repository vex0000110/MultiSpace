package com.example.multispace

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.multispace.di.AppContainer
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.ui.screens.AdminGateScreen
import com.example.multispace.ui.screens.AgentNoticeScreen
import com.example.multispace.ui.screens.AppsScreen
import com.example.multispace.ui.screens.ClonesScreen
import com.example.multispace.ui.screens.LimitationsScreen
import com.example.multispace.ui.screens.SettingsScreen
import com.example.multispace.ui.screens.SetupScreen
import com.example.multispace.ui.theme.MultiSpaceTheme
import com.example.multispace.ui.viewmodel.AdminAuthViewModel
import com.example.multispace.ui.viewmodel.AdminGateUiState
import com.example.multispace.ui.viewmodel.AppsViewModel
import com.example.multispace.ui.viewmodel.ClonesViewModel
import com.example.multispace.ui.viewmodel.SettingsViewModel
import com.example.multispace.ui.viewmodel.SetupViewModel

enum class MainTab {
  APPS,
  CLONES,
  SETTINGS,
}

class MainActivity : ComponentActivity() {
  private lateinit var appContainer: AppContainer

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    appContainer = AppContainer(applicationContext)

    setContent {
      MultiSpaceTheme {
        if (appContainer.isRunningAsWorkProfileAgent()) {
          AgentNoticeScreen(onClose = { finish() })
        } else {
          ControllerRoot(appContainer = appContainer)
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (::appContainer.isInitialized) {
      appContainer.activityHost.attach(this)
    }
  }

  override fun onPause() {
    if (::appContainer.isInitialized) {
      appContainer.activityHost.detach(this)
    }
    super.onPause()
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControllerRoot(appContainer: AppContainer) {
  val adminVm = remember { AdminAuthViewModel(appContainer.adminAuthGateway, appContainer.diagnosticsGateway) }
  val adminState by adminVm.state.collectAsStateWithLifecycle()

  if (adminState !is AdminGateUiState.Unlocked) {
    AdminGateScreen(
      state = adminState,
      onSetupPin = { pin, confirm -> adminVm.setupPin(pin, confirm) },
      onUnlock = { pin -> adminVm.unlock(pin) },
    )
    return
  }

  val setupVm = remember { SetupViewModel(appContainer.provisioningRepository) }
  val setupUiState by setupVm.uiState.collectAsStateWithLifecycle()
  val provisioningState by appContainer.provisioningRepository.state.collectAsStateWithLifecycle()

  var enteredWorkspace by rememberSaveable { mutableStateOf(false) }
  var showLimitations by rememberSaveable { mutableStateOf(false) }
  var selectedTab by rememberSaveable { mutableStateOf(MainTab.CLONES) }

  LaunchedEffect(Unit) {
    if (appContainer.profileGateway.isWorkProfilePresent()) {
      setupVm.startPreCheck()
    }
  }

  LaunchedEffect(provisioningState) {
    if (provisioningState is ProvisioningState.AlreadyProvisioned) {
      enteredWorkspace = true
    } else if (
      provisioningState is ProvisioningState.Paused ||
      provisioningState is ProvisioningState.ForeignProfile ||
      provisioningState is ProvisioningState.Unsupported
    ) {
      enteredWorkspace = false
    }
  }

  if (showLimitations) {
    LimitationsScreen(onBack = { showLimitations = false })
    return
  }

  if (!enteredWorkspace) {
    SetupScreen(
      uiState = setupUiState,
      viewModel = setupVm,
      onEnterApp = { enteredWorkspace = true },
      onOpenLimitations = { showLimitations = true },
    )
    return
  }

  val appsVm = remember { AppsViewModel(appContainer.cloneRepository, appContainer.appContext.packageName) }
  val clonesVm = remember { ClonesViewModel(appContainer.cloneRepository, appContainer.tokenRepository) }
  val settingsVm =
    remember {
      SettingsViewModel(
        profileGateway = appContainer.profileGateway,
        packageGateway = appContainer.packageGateway,
        bridge = appContainer.profileBridge,
        adminAuthGateway = appContainer.adminAuthGateway,
        diagnosticsGateway = appContainer.diagnosticsGateway,
      )
    }

  val appsUiState by appsVm.uiState.collectAsStateWithLifecycle()
  val clonesUiState by clonesVm.uiState.collectAsStateWithLifecycle()
  val settingsUiState by settingsVm.uiState.collectAsStateWithLifecycle()

  val settingsSuccess = (settingsUiState as? com.example.multispace.domain.model.UiState.Success)?.data
  LaunchedEffect(settingsSuccess?.profileDeleted) {
    if (settingsSuccess?.profileDeleted == true) {
      enteredWorkspace = false
      setupVm.startPreCheck()
    }
  }

  BackHandler(enabled = selectedTab != MainTab.CLONES) {
    selectedTab = MainTab.CLONES
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      topBar = {
        val titleRes =
          when (selectedTab) {
            MainTab.APPS -> R.string.apps_title
            MainTab.CLONES -> R.string.clones_title
            MainTab.SETTINGS -> R.string.settings_title
          }
        TopAppBar(title = { Text(stringResource(titleRes)) })
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar {
            MainTab.entries.forEach { tab ->
              NavigationBarItem(
                selected = selectedTab == tab,
                onClick = { selectedTab = tab },
                icon = { TabIcon(tab = tab, selected = selectedTab == tab) },
                label = { Text(tabLabel(tab)) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useRail) {
          NavigationRail {
            MainTab.entries.forEach { tab ->
              NavigationRailItem(
                selected = selectedTab == tab,
                onClick = { selectedTab = tab },
                icon = { TabIcon(tab = tab, selected = selectedTab == tab) },
                label = { Text(tabLabel(tab)) },
                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
              )
            }
          }
        }
        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          when (selectedTab) {
            MainTab.APPS ->
              AppsScreen(
                uiState = appsUiState,
                viewModel = appsVm,
                packageGateway = appContainer.packageGateway,
              )
            MainTab.CLONES ->
              ClonesScreen(
                uiState = clonesUiState,
                viewModel = clonesVm,
                packageGateway = appContainer.packageGateway,
              )
            MainTab.SETTINGS ->
              SettingsScreen(
                uiState = settingsUiState,
                viewModel = settingsVm,
                onLockAdmin = { adminVm.lockSession() },
                onOpenLimitations = { showLimitations = true },
              )
          }
        }
      }
    }
  }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean) {
  val icon =
    when (tab) {
      MainTab.APPS -> if (selected) Icons.Filled.Apps else Icons.Outlined.Apps
      MainTab.CLONES -> if (selected) Icons.Filled.Workspaces else Icons.Outlined.Workspaces
      MainTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
    }
  Icon(imageVector = icon, contentDescription = null)
}

@Composable
private fun tabLabel(tab: MainTab): String {
  return when (tab) {
    MainTab.APPS -> stringResource(R.string.nav_apps)
    MainTab.CLONES -> stringResource(R.string.nav_clones)
    MainTab.SETTINGS -> stringResource(R.string.nav_settings)
  }
}
