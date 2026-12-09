package com.example.multispace

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.multispace.data.admin.ProfilePostProvisioner
import com.example.multispace.di.AppContainer
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.ui.screens.AgentNoticeScreen
import com.example.multispace.ui.screens.CreateSpaceScreen
import com.example.multispace.ui.screens.LimitationsScreen
import com.example.multispace.ui.screens.SpaceDetailScreen
import com.example.multispace.ui.screens.SpacesScreen
import com.example.multispace.ui.theme.MultiSpaceTheme
import com.example.multispace.ui.viewmodel.CreateSpaceViewModel
import com.example.multispace.ui.viewmodel.SpaceDetailViewModel
import com.example.multispace.ui.viewmodel.SpacesViewModel

private sealed interface RootRoute {
  data object Spaces : RootRoute

  data object CreateSpace : RootRoute

  data class Detail(val space: SpaceItem) : RootRoute

  data object Limitations : RootRoute
}

class MainActivity : ComponentActivity() {
  private lateinit var appContainer: AppContainer

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    appContainer = AppContainer(applicationContext)

    if (!appContainer.isRunningAsWorkProfileAgent()) {
      ProfilePostProvisioner.ensureBridgeDisabledInPrimary(applicationContext)
    }

    setContent {
      MultiSpaceTheme {
        if (appContainer.isRunningAsWorkProfileAgent()) {
          AgentNoticeScreen(onClose = { finish() })
        } else {
          ControllerNavRoot(appContainer = appContainer)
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

@Composable
private fun ControllerNavRoot(appContainer: AppContainer) {
  val spacesVm = remember { SpacesViewModel(appContainer.spaceRepository) }
  val spacesUiState by spacesVm.uiState.collectAsStateWithLifecycle()

  var route by remember { mutableStateOf<RootRoute>(RootRoute.Spaces) }

  when (val current = route) {
    RootRoute.Spaces -> {
      SpacesScreen(
        uiState = spacesUiState,
        viewModel = spacesVm,
        onOpenSpace = { space -> route = RootRoute.Detail(space) },
        onCreateSpace = { route = RootRoute.CreateSpace },
        onOpenLimitations = { route = RootRoute.Limitations },
      )
    }

    RootRoute.CreateSpace -> {
      val createVm = remember { CreateSpaceViewModel(appContainer.spaceCreationRepository) }
      val createState by createVm.uiState.collectAsStateWithLifecycle()
      CreateSpaceScreen(
        uiState = createState,
        viewModel = createVm,
        onDone = {
          spacesVm.refresh(showLoading = false)
          route = RootRoute.Spaces
        },
        onBack = {
          spacesVm.refresh(showLoading = false)
          route = RootRoute.Spaces
        },
      )
    }

    is RootRoute.Detail -> {
      val detailVm =
        remember(current.space.id) {
          SpaceDetailViewModel(
            initialSpace = current.space,
            spaceRepository = appContainer.spaceRepository,
            cloneRepository = appContainer.cloneRepository,
            ownPackageName = appContainer.appContext.packageName,
          )
        }
      val detailState by detailVm.uiState.collectAsStateWithLifecycle()
      SpaceDetailScreen(
        uiState = detailState,
        viewModel = detailVm,
        packageGateway = appContainer.packageGateway,
        onBack = {
          spacesVm.refresh(showLoading = false)
          route = RootRoute.Spaces
        },
      )
    }

    RootRoute.Limitations -> {
      LimitationsScreen(onBack = { route = RootRoute.Spaces })
    }
  }
}
