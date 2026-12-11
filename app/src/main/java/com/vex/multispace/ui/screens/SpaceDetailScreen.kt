package com.vex.multispace.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.AppInstallState
import com.vex.multispace.domain.model.CloneState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.GoogleSetup
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.model.UiState
import com.vex.multispace.ui.components.ClickableRow
import com.vex.multispace.ui.components.EmptyBlock
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.PrimaryAction
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpaceDetailScreen(
  space: SpaceItem,
  apps: UiState<List<SpaceApp>>,
  primaryApps: List<SpaceApp>,
  install: Map<String, AppInstallState>,
  clone: CloneState,
  google: GoogleSetup,
  error: DomainError?,
  actions: SpaceDetailActions,
) {
  val pickFile =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) actions.onSendFile(uri.toString())
    }
  var renaming by remember { mutableStateOf(false) }
  var confirmingDelete by remember { mutableStateOf(false) }

  LaunchedEffect(space.id) {
    actions.onLoadPrimaryApps()
    actions.onCheckGoogle()
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(text = space.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          IconButton(onClick = actions.onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(padding),
      contentPadding =
        androidx.compose.foundation.layout
          .PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text =
                stringResource(
                  if (space.type == SpaceType.MANAGED_PROFILE) R.string.badge_profile else R.string.badge_user,
                ),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                stringResource(
                  when {
                    space.isPaused -> R.string.state_paused
                    space.isActive -> R.string.state_running
                    else -> R.string.state_stopped
                  },
                ),
              style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (space.type == SpaceType.MANAGED_PROFILE) {
                TextButton(onClick = { actions.onPauseToggle(!space.isPaused) }) {
                  Text(
                    stringResource(
                      if (space.isPaused) R.string.detail_resume_profile else R.string.detail_pause_profile,
                    ),
                  )
                }
              } else {
                TextButton(onClick = actions.onSwitchTo) {
                  Text(stringResource(R.string.detail_switch))
                }
              }
              TextButton(onClick = { renaming = true }) {
                Text(stringResource(R.string.action_rename))
              }
              if (space.type == SpaceType.MANAGED_PROFILE) {
                TextButton(onClick = actions.onOpenIsolation) {
                  Text(stringResource(R.string.detail_isolation))
                }
              }
              TextButton(onClick = { confirmingDelete = true }) {
                Text(stringResource(R.string.action_delete))
              }
            }
          }
        }
      }

      if (error != null) {
        item {
          ErrorBanner(text = domainErrorText(error))
        }
        item {
          SecondaryAction(text = stringResource(R.string.action_dismiss), onClick = actions.onDismissError)
        }
      }

      if (space.type == SpaceType.MANAGED_PROFILE) {
        shuttleItems(onPick = { pickFile.launch(arrayOf("*/*")) })
        item { SectionTitle(text = stringResource(R.string.google_section_title)) }
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = googleStatusText(google),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TextButton(onClick = actions.onSetUpGoogle) {
                Text(stringResource(R.string.google_action_enable))
              }
              TextButton(onClick = actions.onOpenGoogleAccount) {
                Text(stringResource(R.string.google_action_account))
              }
            }
          }
        }
        item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        item { SectionTitle(text = stringResource(R.string.detail_apps_title)) }

        when (apps) {
          is UiState.Loading -> item { LoadingBlock(text = stringResource(R.string.detail_apps_loading)) }
          is UiState.Failure ->
            item {
              EmptyBlock(
                stringResource(R.string.detail_apps_title),
                domainErrorText(apps.error),
              )
            }
          is UiState.Empty ->
            item {
              EmptyBlock(
                title = stringResource(R.string.detail_apps_title),
                body = stringResource(R.string.detail_apps_empty),
              )
            }
          is UiState.Success -> {
            if (apps.data.isEmpty()) {
              item {
                EmptyBlock(
                  title = stringResource(R.string.detail_apps_title),
                  body = stringResource(R.string.detail_apps_empty),
                )
              }
            }
            items(apps.data, key = { it.packageName }) { app ->
              AppRow(
                app = app,
                trailing = stringResource(R.string.detail_open_app),
                onClick = { actions.onOpenApp(app) },
              )
            }
          }
        }

        item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        item { SectionTitle(text = stringResource(R.string.clone_section_title)) }
        item {
          Text(
            text = stringResource(R.string.clone_section_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        items(primaryApps, key = { "clone-${it.packageName}" }) { app ->
          AppRow(
            app = app,
            trailing = stringResource(R.string.clone_action),
            onClick = { actions.onCloneApp(app) },
          )
        }
        item {
          val cloneText = cloneStatusText(clone)
          if (cloneText != null) {
            Text(
              text = cloneText,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        item { SectionTitle(text = stringResource(R.string.detail_add_app)) }

        val candidates = primaryApps.filter { it.packageName !in install.keys }
        if (candidates.isEmpty()) {
          item {
            Text(
              text = stringResource(R.string.detail_no_apps_supported),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        items(candidates, key = { "primary-${it.packageName}" }) { app ->
          AppRow(
            app = app,
            trailing = stringResource(R.string.detail_add_action),
            onClick = { actions.onAddApp(app) },
          )
        }

        val installing =
          install.entries.filter {
            it.value !is AppInstallState.Installed && it.value !is AppInstallState.Failed
          }
        if (installing.isNotEmpty()) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              for ((packageName, state) in installing) {
                Text(
                  text =
                    appLabel(packageName, primaryApps, apps) + " - " +
                      stringResource(
                        when (state) {
                          AppInstallState.Requested -> R.string.detail_install_requested
                          AppInstallState.WaitingForUser -> R.string.detail_install_waiting
                          AppInstallState.Verifying -> R.string.detail_install_verifying
                          AppInstallState.TimedOut -> R.string.detail_install_timeout
                          AppInstallState.Installed -> R.string.detail_install_installed
                          is AppInstallState.Failed -> R.string.detail_install_failed
                          AppInstallState.Idle -> R.string.detail_install_requested
                        },
                      ),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      } else {
        item {
          EmptyBlock(
            title = stringResource(R.string.detail_user_limited_title),
            body = stringResource(R.string.detail_user_limited_body),
          )
        }
        item {
          Text(
            text = stringResource(R.string.detail_user_no_clone),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        item {
          Text(
            text = stringResource(R.string.google_extra_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        item {
          PrimaryAction(text = stringResource(R.string.detail_switch), onClick = actions.onSwitchTo)
        }
      }
    }
  }

  if (renaming) {
    var name by remember { mutableStateOf(space.name) }
    AlertDialog(
      onDismissRequest = { renaming = false },
      title = { Text(stringResource(R.string.action_rename)) },
      text = {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text(stringResource(R.string.detail_rename_hint)) },
          singleLine = true,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            renaming = false
            actions.onRename(name)
          },
          enabled = name.isNotBlank(),
        ) { Text(stringResource(R.string.action_save)) }
      },
      dismissButton = {
        TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }

  if (confirmingDelete) {
    AlertDialog(
      onDismissRequest = { confirmingDelete = false },
      title = { Text(stringResource(R.string.detail_delete_title_named, space.name)) },
      text = {
        Text(
          stringResource(
            if (space.type == SpaceType.MANAGED_PROFILE) {
              R.string.detail_delete_body_profile
            } else {
              R.string.detail_delete_body_user
            },
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            confirmingDelete = false
            actions.onDelete()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(onClick = { confirmingDelete = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

/**
 * The name a person recognises for an app. A package name is only shown when the app is not in
 * either list, because a chip that reads `com.example.mail` tells them nothing.
 */
private fun appLabel(
  packageName: String,
  primaryApps: List<SpaceApp>,
  apps: UiState<List<SpaceApp>>,
): String {
  val inSpace = (apps as? UiState.Success)?.data.orEmpty()
  return primaryApps.firstOrNull { it.packageName == packageName }?.label
    ?: inSpace.firstOrNull { it.packageName == packageName }?.label
    ?: packageName
}

@Composable
private fun googleStatusText(state: GoogleSetup): String =
  when (state) {
    GoogleSetup.Unknown -> stringResource(R.string.google_status_unknown)
    GoogleSetup.Working -> stringResource(R.string.google_status_working)
    GoogleSetup.StoreReady -> stringResource(R.string.google_status_ready)
    GoogleSetup.StoreMissing -> stringResource(R.string.google_status_missing)
    is GoogleSetup.Failed -> domainErrorText(state.error)
  }

@Composable
private fun cloneStatusText(state: CloneState): String? =
  when (state) {
    CloneState.Idle -> null
    is CloneState.Requesting -> stringResource(R.string.clone_requested)
    is CloneState.WaitingForInstall -> stringResource(R.string.clone_waiting)
    is CloneState.Installed -> stringResource(R.string.clone_installed)
    is CloneState.Unsupported -> stringResource(R.string.clone_unsupported)
    is CloneState.Failed -> domainErrorText(state.error)
  }

@Composable
private fun AppRow(
  app: SpaceApp,
  trailing: String,
  onClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    ClickableRow(
      onClick = onClick,
      onClickLabel = stringResource(R.string.action_open_named, app.label),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = app.label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = app.packageName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = trailing,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

/** The one way a file gets into this space: the user picks it here, and it crosses in pieces. */
private fun LazyListScope.shuttleItems(onPick: () -> Unit) {
  item { SectionTitle(text = stringResource(R.string.shuttle_title)) }
  item {
    Text(
      text = stringResource(R.string.shuttle_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
  item {
    SecondaryAction(
      text = stringResource(R.string.shuttle_action_send),
      onClick = onPick,
    )
  }
}
