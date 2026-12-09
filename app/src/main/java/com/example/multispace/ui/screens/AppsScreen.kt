package com.example.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneFlowState
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.UiState
import com.example.multispace.ui.components.AppIconView
import com.example.multispace.ui.components.StateEmptyView
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.domainErrorMessage
import com.example.multispace.ui.viewmodel.AppsUiContent
import com.example.multispace.ui.viewmodel.AppsViewModel

@Composable
fun AppsScreen(
  uiState: UiState<AppsUiContent>,
  viewModel: AppsViewModel,
  packageGateway: AndroidPackageGateway,
  modifier: Modifier = Modifier,
) {
  var helpForPackage by remember { mutableStateOf<String?>(null) }

  UiStateHost(
    state = uiState,
    emptyTitle = stringResource(R.string.apps_empty_title),
    emptyBody = stringResource(R.string.apps_empty_body),
    onRetry = { viewModel.refreshApps(showLoading = true) },
    modifier = modifier.fillMaxSize(),
  ) { content ->
    Column(modifier = Modifier.fillMaxSize()) {
      OutlinedTextField(
        value = content.searchQuery,
        onValueChange = { viewModel.updateSearch(it) },
        placeholder = { Text(stringResource(R.string.apps_search_hint)) },
        leadingIcon = {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = stringResource(R.string.cd_search),
          )
        },
        trailingIcon = {
          if (content.searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { viewModel.updateSearch("") },
              modifier = Modifier.testTag("apps_clear_search"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.cd_clear_search),
              )
            }
          }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("apps_search_input"),
      )

      if (content.actionError != null) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = domainErrorMessage(content.actionError),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.clearActionError() }) {
              Text(stringResource(R.string.state_close))
            }
          }
        }
      }

      if (content.filteredApps.isEmpty()) {
        StateEmptyView(
          title = stringResource(R.string.apps_empty_title),
          body = stringResource(R.string.apps_empty_body),
        )
      } else {
        LazyColumn(
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxSize().testTag("apps_list"),
        ) {
          items(content.filteredApps, key = { it.packageName }) { app ->
            AppRowCard(
              app = app,
              packageGateway = packageGateway,
              onClone = { viewModel.startClone(app) },
              onOpen = { viewModel.openClone(app.packageName) },
              onRemove = { viewModel.removeClone(app.packageName) },
            )
          }
        }
      }
    }

    val activePkg = content.activeClonePackage
    if (activePkg != null) {
      CloneFlowDialog(
        appLabel = content.activeCloneLabel ?: activePkg,
        flowState = content.cloneFlowState,
        onCheckAgain = { viewModel.checkAgain() },
        onOpenClone = {
          viewModel.dismissCloneDialog()
          viewModel.openClone(activePkg)
        },
        onAppDoesNotOpen = {
          viewModel.dismissCloneDialog()
          helpForPackage = activePkg
        },
        onDismiss = { viewModel.dismissCloneDialog() },
      )
    }

    val helpPkg = helpForPackage
    if (helpPkg != null) {
      AppHelpDialog(
        onOpenInPrimary = {
          helpForPackage = null
          viewModel.openInPrimary(helpPkg)
        },
        onDismiss = { helpForPackage = null },
      )
    }
  }
}

@Composable
private fun AppRowCard(
  app: AppEntry,
  packageGateway: AndroidPackageGateway,
  onClone: () -> Unit,
  onOpen: () -> Unit,
  onRemove: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth().testTag("app_row_${app.packageName}"),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AppIconView(
        packageName = app.packageName,
        appLabel = app.label,
        inWorkProfile = false,
        dimmed = false,
        packageGateway = packageGateway,
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = app.label,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (app.isSystemApp) {
            AssistChip(
              onClick = {},
              label = { Text(stringResource(R.string.apps_badge_system)) },
            )
          }
          if (app.isCloned) {
            AssistChip(
              onClick = {},
              label = { Text(stringResource(R.string.apps_badge_cloned)) },
            )
          }
        }
      }
      Spacer(Modifier.width(8.dp))
      if (app.isCloned) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          FilledTonalButton(
            onClick = onOpen,
            modifier = Modifier.testTag("app_open_${app.packageName}"),
          ) {
            Text(stringResource(R.string.apps_action_open))
          }
          if (!app.isSystemApp) {
            IconButton(
              onClick = onRemove,
              modifier = Modifier.size(48.dp).testTag("app_remove_${app.packageName}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.apps_action_remove),
              )
            }
          }
        }
      } else {
        Button(
          onClick = onClone,
          modifier = Modifier.testTag("app_clone_${app.packageName}"),
        ) {
          Text(stringResource(R.string.apps_action_clone))
        }
      }
    }
  }
}

@Composable
private fun CloneFlowDialog(
  appLabel: String,
  flowState: CloneFlowState,
  onCheckAgain: () -> Unit,
  onOpenClone: () -> Unit,
  onAppDoesNotOpen: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.clone_flow_title, appLabel)) },
    text = {
      Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
      ) {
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
            when (flowState.method) {
              CloneMethod.MANUAL_FALLBACK -> {
                Text(
                  text = stringResource(R.string.clone_state_fallback_title),
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.clone_state_fallback_body, appLabel))
              }
              CloneMethod.APK_INSTALLER -> {
                Text(
                  text = stringResource(R.string.clone_state_waiting),
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.clone_state_waiting_apk))
              }
              else -> {
                Text(
                  text = stringResource(R.string.clone_state_waiting),
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.clone_state_waiting_hint))
              }
            }
          }

          CloneFlowState.Installed -> {
            Icon(
              imageVector = Icons.Outlined.CheckCircle,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.tertiary,
              modifier = Modifier.size(48.dp),
            )
            Text(
              text = stringResource(R.string.clone_state_installed),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.clone_state_installed_body, appLabel))
            TextButton(onClick = onAppDoesNotOpen, modifier = Modifier.testTag("clone_help_button")) {
              Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.clone_help_button))
            }
          }

          CloneFlowState.TimedOut -> {
            Text(
              text = stringResource(R.string.clone_state_timed_out),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.error,
            )
            Text(stringResource(R.string.clone_state_timed_out_body, appLabel))
            TextButton(onClick = onAppDoesNotOpen, modifier = Modifier.testTag("clone_help_button")) {
              Text(stringResource(R.string.clone_help_button))
            }
          }

          is CloneFlowState.Failed -> {
            Text(
              text = stringResource(R.string.clone_state_failed),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.error,
            )
            Text(domainErrorMessage(flowState.error))
            TextButton(onClick = onAppDoesNotOpen, modifier = Modifier.testTag("clone_help_button")) {
              Text(stringResource(R.string.clone_help_button))
            }
          }
        }
      }
    },
    confirmButton = {
      when (flowState) {
        is CloneFlowState.WaitingForUser,
        CloneFlowState.TimedOut -> {
          Button(
            onClick = onCheckAgain,
            modifier = Modifier.testTag("clone_check_again_button"),
          ) {
            Text(stringResource(R.string.clone_action_check_again))
          }
        }
        CloneFlowState.Installed -> {
          Button(
            onClick = onOpenClone,
            modifier = Modifier.testTag("clone_open_now_button"),
          ) {
            Text(stringResource(R.string.clone_action_open_clone))
          }
        }
        else -> {
          TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.state_close))
          }
        }
      }
    },
    dismissButton = {
      if (flowState is CloneFlowState.WaitingForUser ||
        flowState is CloneFlowState.TimedOut ||
        flowState is CloneFlowState.Installed
      ) {
        OutlinedButton(onClick = onDismiss) {
          Text(stringResource(R.string.state_close))
        }
      }
    },
  )
}

@Composable
fun AppHelpDialog(
  onOpenInPrimary: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.clone_help_title)) },
    text = { Text(stringResource(R.string.clone_help_body)) },
    confirmButton = {
      Button(
        onClick = onOpenInPrimary,
        modifier = Modifier.testTag("open_in_primary_button"),
      ) {
        Text(stringResource(R.string.clone_help_open_primary))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.state_close))
      }
    },
  )
}
