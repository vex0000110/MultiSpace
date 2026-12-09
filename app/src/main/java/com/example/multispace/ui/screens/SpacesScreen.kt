package com.example.multispace.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType
import com.example.multispace.domain.model.UiState
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.domainErrorMessage
import com.example.multispace.ui.viewmodel.SpacesNotice
import com.example.multispace.ui.viewmodel.SpacesUiContent
import com.example.multispace.ui.viewmodel.SpacesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpacesScreen(
  uiState: UiState<SpacesUiContent>,
  viewModel: SpacesViewModel,
  onOpenSpace: (SpaceItem) -> Unit,
  onCreateSpace: () -> Unit,
  onOpenLimitations: () -> Unit,
) {
  val context = LocalContext.current
  var renameTarget by remember { mutableStateOf<SpaceItem?>(null) }
  var deleteTarget by remember { mutableStateOf<SpaceItem?>(null) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.spaces_title)) },
        actions = {
          IconButton(
            onClick = onOpenLimitations,
            modifier = Modifier.size(48.dp).testTag("spaces_limits_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = stringResource(R.string.spaces_limits_action),
            )
          }
        },
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onCreateSpace,
        icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
        text = { Text(stringResource(R.string.spaces_create_fab)) },
        modifier = Modifier.testTag("spaces_create_fab"),
      )
    },
  ) { innerPadding ->
    UiStateHost(
      state = uiState,
      emptyTitle = stringResource(R.string.spaces_empty_title),
      emptyBody = stringResource(R.string.spaces_empty_body),
      emptyIcon = Icons.Outlined.Layers,
      onRetry = { viewModel.refresh(showLoading = true) },
      modifier = Modifier.padding(innerPadding).fillMaxSize(),
      emptyAction = {
        Button(
          onClick = onCreateSpace,
          modifier = Modifier.testTag("spaces_empty_create_button"),
        ) {
          Text(stringResource(R.string.spaces_create_fab))
        }
      },
    ) { content ->
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
          if (content.notice != null) {
            SpacesNoticeBanner(
              notice = content.notice,
              onOpenUserSwitcher = {
                try {
                  context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                  )
                } catch (_: RuntimeException) {
                }
              },
              onDismiss = { viewModel.clearNotice() },
            )
          }

          LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().testTag("spaces_list"),
          ) {
            items(content.spaces, key = { it.id }) { space ->
              SpaceCard(
                space = space,
                onOpen = { onOpenSpace(space) },
                onRename = { renameTarget = space },
                onSwitchOrTogglePause = {
                  if (space.type == SpaceType.EXTRA_USER) {
                    viewModel.switchToSpace(space)
                  } else {
                    viewModel.toggleManagedPause(space.isPaused)
                  }
                },
                onDelete = { deleteTarget = space },
              )
            }
          }
        }
      }
    }
  }

  val targetRename = renameTarget
  if (targetRename != null) {
    RenameSpaceDialog(
      initialName = targetRename.name,
      onSave = { newName ->
        renameTarget = null
        viewModel.renameSpace(targetRename, newName)
      },
      onDismiss = { renameTarget = null },
    )
  }

  val targetDelete = deleteTarget
  if (targetDelete != null) {
    DeleteSpaceDialog(
      space = targetDelete,
      onConfirm = {
        deleteTarget = null
        viewModel.deleteSpace(targetDelete)
      },
      onDismiss = { deleteTarget = null },
    )
  }
}

@Composable
private fun SpacesNoticeBanner(
  notice: SpacesNotice,
  onOpenUserSwitcher: () -> Unit,
  onDismiss: () -> Unit,
) {
  val message =
    when (notice) {
      SpacesNotice.SwitchNeedsSystemUi -> stringResource(R.string.space_switch_system_hint)
      SpacesNotice.PauseNeedsSystemUi -> stringResource(R.string.space_pause_manual_hint)
      is SpacesNotice.ActionError -> domainErrorMessage(notice.error)
    }

  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (notice == SpacesNotice.SwitchNeedsSystemUi) {
          FilledTonalButton(
            onClick = onOpenUserSwitcher,
            modifier = Modifier.testTag("spaces_open_user_switcher_button"),
          ) {
            Text(stringResource(R.string.space_open_user_switcher))
          }
        }
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.state_close))
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceCard(
  space: SpaceItem,
  onOpen: () -> Unit,
  onRename: () -> Unit,
  onSwitchOrTogglePause: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().testTag("space_card_${space.id}"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector =
            if (space.type == SpaceType.MANAGED_PROFILE) Icons.Outlined.WorkOutline
            else Icons.Outlined.PersonOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(32.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = space.name,
            style = MaterialTheme.typography.titleLarge,
          )
          Text(
            text =
              stringResource(
                if (space.type == SpaceType.MANAGED_PROFILE) R.string.space_type_managed
                else R.string.space_type_extra,
              ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val statusRes =
          when {
            space.isPaused -> R.string.space_status_paused
            space.isActive -> R.string.space_status_active
            else -> R.string.space_status_inactive
          }
        AssistChip(onClick = {}, label = { Text(stringResource(statusRes)) })
        val countText =
          if (space.appCount != null) {
            stringResource(R.string.space_apps_count, space.appCount)
          } else {
            stringResource(R.string.space_apps_isolated)
          }
        AssistChip(onClick = {}, label = { Text(countText) })
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Button(
          onClick = onOpen,
          modifier = Modifier.testTag("space_open_${space.id}"),
        ) {
          Text(stringResource(R.string.space_action_open))
        }
        OutlinedButton(
          onClick = onRename,
          modifier = Modifier.testTag("space_rename_${space.id}"),
        ) {
          Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.space_action_rename))
        }
        OutlinedButton(
          onClick = onSwitchOrTogglePause,
          modifier = Modifier.testTag("space_switch_${space.id}"),
        ) {
          Icon(
            imageVector =
              when {
                space.type == SpaceType.EXTRA_USER -> Icons.Outlined.SwapHoriz
                space.isPaused -> Icons.Outlined.PlayCircle
                else -> Icons.Outlined.PauseCircle
              },
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            stringResource(
              when {
                space.type == SpaceType.EXTRA_USER -> R.string.space_action_switch
                space.isPaused -> R.string.space_action_resume
                else -> R.string.space_action_pause
              },
            ),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.size(48.dp).testTag("space_delete_${space.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.space_action_delete),
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}

@Composable
fun RenameSpaceDialog(
  initialName: String,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.space_rename_title)) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text(stringResource(R.string.space_rename_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("rename_space_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onSave(name) },
        enabled = name.trim().isNotEmpty(),
        modifier = Modifier.testTag("rename_space_confirm"),
      ) {
        Text(stringResource(R.string.state_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.state_cancel))
      }
    },
  )
}

@Composable
fun DeleteSpaceDialog(
  space: SpaceItem,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.space_delete_title, space.name)) },
    text = {
      Text(
        stringResource(
          if (space.type == SpaceType.MANAGED_PROFILE) R.string.space_delete_managed_warning
          else R.string.space_delete_extra_warning,
        ),
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("delete_space_confirm"),
      ) {
        Text(stringResource(R.string.state_delete))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.state_cancel))
      }
    },
  )
}
