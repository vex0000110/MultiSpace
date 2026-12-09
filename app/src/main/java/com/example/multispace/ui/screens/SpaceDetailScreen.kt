package com.example.multispace.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.SpaceApp
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.model.UiState
import com.example.multispace.ui.components.AppIconView
import com.example.multispace.ui.components.StateEmptyView
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.domainErrorMessage
import com.example.multispace.ui.viewmodel.SpaceDetailUiContent
import com.example.multispace.ui.viewmodel.SpaceDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpaceDetailScreen(
  uiState: UiState<SpaceDetailUiContent>,
  viewModel: SpaceDetailViewModel,
  packageGateway: AndroidPackageGateway,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var showRefusedHelp by remember { mutableStateOf(false) }
  var showRenameDialog by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }

  val successContent = (uiState as? UiState.Success)?.data
  LaunchedEffect(successContent?.spaceDeleted) {
    if (successContent?.spaceDeleted == true) {
      onBack()
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(successContent?.space?.name ?: stringResource(R.string.spaces_title)) },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("detail_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          if (successContent != null) {
            IconButton(
              onClick = { showRenameDialog = true },
              modifier = Modifier.size(48.dp).testTag("detail_rename_button"),
            ) {
              Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.space_action_rename))
            }
            IconButton(
              onClick = { showDeleteDialog = true },
              modifier = Modifier.size(48.dp).testTag("detail_delete_button"),
            ) {
              Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.space_action_delete),
                tint = MaterialTheme.colorScheme.error,
              )
            }
          }
        },
      )
    },
  ) { innerPadding ->
    UiStateHost(
      state = uiState,
      emptyTitle = stringResource(R.string.detail_empty_installed_title),
      emptyBody = stringResource(R.string.detail_empty_installed_body),
      onRetry = { viewModel.refresh(showLoading = true) },
      modifier = Modifier.padding(innerPadding).fillMaxSize(),
    ) { content ->
      if (content.space.type == SpaceType.EXTRA_USER) {
        ExtraUserDetailBody(
          content = content,
          onSwitch = { viewModel.switchExtraSpace() },
          onDelete = { showDeleteDialog = true },
          onOpenSystemSwitcher = {
            try {
              context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
            } catch (_: RuntimeException) {
            }
          },
        )
      } else {
        Column(
          modifier = Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
              Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.detail_installed_tab)) },
                modifier = Modifier.testTag("detail_tab_installed"),
              )
              Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.detail_clone_tab)) },
                modifier = Modifier.testTag("detail_tab_clone"),
              )
            }

            if (content.actionError != null) {
              Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = domainErrorMessage(content.actionError),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(onClick = { viewModel.clearMessages() }) {
                    Text(stringResource(R.string.state_close))
                  }
                }
              }
            }

            if (selectedTab == 0) {
              if (content.installedApps.isEmpty()) {
                StateEmptyView(
                  title = stringResource(R.string.detail_empty_installed_title),
                  body = stringResource(R.string.detail_empty_installed_body),
                  action = {
                    Button(onClick = { selectedTab = 1 }) {
                      Text(stringResource(R.string.detail_clone_tab))
                    }
                  },
                )
              } else {
                LazyColumn(
                  contentPadding = PaddingValues(16.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                  modifier = Modifier.fillMaxSize().testTag("detail_installed_list"),
                ) {
                  items(content.installedApps, key = { it.packageName }) { app ->
                    ManagedAppRow(
                      app = app,
                      packageGateway = packageGateway,
                      onLaunch = { viewModel.launchApp(app.packageName) },
                      onRemove = { viewModel.removeApp(app.packageName) },
                      onHelp = { showRefusedHelp = true },
                    )
                  }
                }
              }
            } else {
              OutlinedTextField(
                value = content.searchQuery,
                onValueChange = { viewModel.updateSearch(it) },
                placeholder = { Text(stringResource(R.string.detail_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.cd_search)) },
                trailingIcon = {
                  if (content.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearch("") }) {
                      Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                    }
                  }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("detail_search_input"),
              )
              if (content.filteredPersonalApps.isEmpty()) {
                StateEmptyView(
                  title = stringResource(R.string.detail_empty_personal_title),
                  body = stringResource(R.string.detail_empty_personal_body),
                )
              } else {
                LazyColumn(
                  contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                  modifier = Modifier.fillMaxSize().testTag("detail_personal_list"),
                ) {
                  items(content.filteredPersonalApps, key = { it.packageName }) { app ->
                    PersonalAppRow(
                      app = app,
                      packageGateway = packageGateway,
                      onClone = { viewModel.startClone(app) },
                      onLaunch = { viewModel.launchApp(app.packageName) },
                    )
                  }
                }
              }
            }
          }
        }
      }

      val activePkg = content.activeClonePackage
      if (activePkg != null) {
        CloneFlowModal(
          appLabel = content.activeCloneLabel ?: activePkg,
          flowState = content.cloneFlowState,
          onCheckAgain = { viewModel.checkAgain() },
          onOpenApp = {
            viewModel.dismissCloneDialog()
            viewModel.launchApp(activePkg)
          },
          onRefusedHelp = {
            viewModel.dismissCloneDialog()
            showRefusedHelp = true
          },
          onDismiss = { viewModel.dismissCloneDialog() },
        )
      }

      if (showRenameDialog) {
        RenameSpaceDialog(
          initialName = content.space.name,
          onSave = {
            showRenameDialog = false
            viewModel.renameSpace(it)
          },
          onDismiss = { showRenameDialog = false },
        )
      }

      if (showDeleteDialog) {
        DeleteSpaceDialog(
          space = content.space,
          onConfirm = {
            showDeleteDialog = false
            viewModel.deleteSpace()
          },
          onDismiss = { showDeleteDialog = false },
        )
      }

      if (showRefusedHelp) {
        AlertDialog(
          onDismissRequest = { showRefusedHelp = false },
          title = { Text(stringResource(R.string.clone_refused_title)) },
          text = { Text(stringResource(R.string.clone_refused_body)) },
          confirmButton = {
            TextButton(onClick = { showRefusedHelp = false }) {
              Text(stringResource(R.string.state_close))
            }
          },
        )
      }
    }
  }
}

@Composable
private fun ExtraUserDetailBody(
  content: SpaceDetailUiContent,
  onSwitch: () -> Unit,
  onDelete: () -> Unit,
  onOpenSystemSwitcher: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      tonalElevation = 2.dp,
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(stringResource(R.string.detail_extra_title), style = MaterialTheme.typography.titleLarge)
        Text(
          stringResource(R.string.detail_extra_body),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (content.switchNeedsSystemUi) {
          Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(stringResource(R.string.space_switch_system_hint), style = MaterialTheme.typography.bodyMedium)
              OutlinedButton(onClick = onOpenSystemSwitcher, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.space_open_user_switcher))
              }
            }
          }
        }
        Button(
          onClick = onSwitch,
          modifier = Modifier.fillMaxWidth().testTag("detail_switch_extra_button"),
        ) {
          Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.detail_switch_now))
        }
        Button(
          onClick = onDelete,
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.fillMaxWidth().testTag("detail_delete_extra_button"),
        ) {
          Text(stringResource(R.string.space_action_delete))
        }
      }
    }
  }
}

@Composable
private fun ManagedAppRow(
  app: SpaceApp,
  packageGateway: AndroidPackageGateway,
  onLaunch: () -> Unit,
  onRemove: () -> Unit,
  onHelp: () -> Unit,
) {
  Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      AppIconView(
        packageName = app.packageName,
        appLabel = app.label,
        inManagedProfile = true,
        packageGateway = packageGateway,
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (app.isSystemApp) {
          AssistChip(onClick = {}, label = { Text(stringResource(R.string.detail_badge_system)) })
        }
      }
      IconButton(onClick = onHelp, modifier = Modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = stringResource(R.string.clone_refused_title))
      }
      FilledTonalButton(onClick = onLaunch, modifier = Modifier.testTag("detail_launch_${app.packageName}")) {
        Text(stringResource(R.string.detail_action_launch))
      }
      if (!app.isSystemApp) {
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).testTag("detail_remove_${app.packageName}")) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.detail_action_remove))
        }
      }
    }
  }
}

@Composable
private fun PersonalAppRow(
  app: AppEntry,
  packageGateway: AndroidPackageGateway,
  onClone: () -> Unit,
  onLaunch: () -> Unit,
) {
  Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      AppIconView(
        packageName = app.packageName,
        appLabel = app.label,
        inManagedProfile = false,
        packageGateway = packageGateway,
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (app.isSystemApp) AssistChip(onClick = {}, label = { Text(stringResource(R.string.detail_badge_system)) })
          if (app.isCloned) AssistChip(onClick = {}, label = { Text(stringResource(R.string.detail_badge_cloned)) })
        }
      }
      if (app.isCloned) {
        FilledTonalButton(onClick = onLaunch) {
          Text(stringResource(R.string.detail_action_launch))
        }
      } else {
        Button(onClick = onClone, modifier = Modifier.testTag("detail_clone_${app.packageName}")) {
          Text(stringResource(R.string.detail_action_clone))
        }
      }
    }
  }
}

@Composable
private fun CloneFlowModal(
  appLabel: String,
  flowState: CloneFlowState,
  onCheckAgain: () -> Unit,
  onOpenApp: () -> Unit,
  onRefusedHelp: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.clone_flow_title, appLabel)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        when (flowState) {
          CloneFlowState.Idle,
          CloneFlowState.Requested -> {
            CircularProgressIndicator()
            Text(stringResource(R.string.clone_state_requested))
          }
          CloneFlowState.Verifying -> {
            CircularProgressIndicator()
            Text(stringResource(R.string.clone_state_verifying))
          }
          is CloneFlowState.WaitingForUser -> {
            if (flowState.method == CloneMethod.MANUAL_FALLBACK) {
              Text(stringResource(R.string.clone_state_fallback_title), style = MaterialTheme.typography.titleMedium)
              Text(stringResource(R.string.clone_state_fallback_body, appLabel))
            } else {
              Text(stringResource(R.string.clone_state_waiting), style = MaterialTheme.typography.titleMedium)
              Text(stringResource(R.string.clone_state_waiting_hint))
            }
          }
          CloneFlowState.Installed -> {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.clone_state_installed), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.clone_state_installed_body, appLabel))
            TextButton(onClick = onRefusedHelp) {
              Text(stringResource(R.string.clone_refused_title))
            }
          }
          CloneFlowState.TimedOut -> {
            Text(stringResource(R.string.clone_state_timed_out), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.clone_state_timed_out_body, appLabel))
          }
          is CloneFlowState.Failed -> {
            Text(stringResource(R.string.clone_state_failed), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            Text(domainErrorMessage(flowState.error))
          }
        }
      }
    },
    confirmButton = {
      when (flowState) {
        is CloneFlowState.WaitingForUser,
        CloneFlowState.TimedOut -> {
          Button(onClick = onCheckAgain, modifier = Modifier.testTag("clone_check_again_button")) {
            Text(stringResource(R.string.clone_action_check_again))
          }
        }
        CloneFlowState.Installed -> {
          Button(onClick = onOpenApp, modifier = Modifier.testTag("clone_open_button")) {
            Text(stringResource(R.string.clone_action_open))
          }
        }
        else -> {
          TextButton(onClick = onDismiss) { Text(stringResource(R.string.state_close)) }
        }
      }
    },
    dismissButton = {
      if (flowState is CloneFlowState.WaitingForUser || flowState is CloneFlowState.TimedOut || flowState is CloneFlowState.Installed) {
        OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.state_close)) }
      }
    },
  )
}
