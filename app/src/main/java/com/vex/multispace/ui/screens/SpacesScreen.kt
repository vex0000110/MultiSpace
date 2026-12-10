package com.vex.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.model.UiState
import com.vex.multispace.ui.components.ClickableRow
import com.vex.multispace.ui.components.EmptyBlock
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.PrimaryAction
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpacesScreen(
  state: UiState<List<SpaceItem>>,
  error: DomainError?,
  insideProfileCopy: Boolean,
  onCreate: () -> Unit,
  onOpen: (SpaceItem) -> Unit,
  onSetup: () -> Unit,
  onRefresh: () -> Unit,
  onPauseToggle: (SpaceItem, Boolean) -> Unit,
  onSwitchTo: (SpaceItem) -> Unit,
  onDelete: (SpaceItem) -> Unit,
  onLimits: () -> Unit,
  onDismissError: () -> Unit,
) {
  var pendingDelete by remember { mutableStateOf<SpaceItem?>(null) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.spaces_title)) },
        actions = {
          IconButton(onClick = onRefresh) {
            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.spaces_refresh))
          }
          IconButton(onClick = onSetup) {
            Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.setup_open))
          }
          IconButton(onClick = onLimits) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.limits_title))
          }
        },
      )
    },
    floatingActionButton = {
      if (!insideProfileCopy) {
        androidx.compose.material3.ExtendedFloatingActionButton(
          onClick = onCreate,
          icon = { Icon(Icons.Filled.Add, contentDescription = null) },
          text = { Text(stringResource(R.string.spaces_create_action)) },
        )
      }
    },
  ) { padding ->
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
      if (insideProfileCopy) {
        ErrorBanner(
          text = stringResource(R.string.inside_profile_body),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
      if (error != null) {
        ErrorBanner(
          text = domainErrorText(error),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SecondaryAction(
          text = stringResource(R.string.action_dismiss),
          onClick = onDismissError,
          modifier = Modifier.padding(horizontal = 8.dp),
        )
      }
      Text(
        text = stringResource(R.string.spaces_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
      )

      when (state) {
        is UiState.Loading -> LoadingBlock(text = stringResource(R.string.spaces_loading))
        is UiState.Failure ->
          EmptyBlock(
            title = stringResource(R.string.spaces_empty_title),
            body = domainErrorText(state.error),
          )
        is UiState.Empty ->
          EmptyBlock(
            title = stringResource(R.string.spaces_empty_title),
            body = stringResource(R.string.spaces_empty_body),
            action =
              if (insideProfileCopy) {
                null
              } else {
                {
                  PrimaryAction(
                    text = stringResource(R.string.spaces_create_action),
                    onClick = onCreate,
                  )
                }
              },
          )
        is UiState.Success ->
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Bottom padding keeps the last card clear of the floating action button.
            contentPadding =
              androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 96.dp,
              ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(state.data, key = { it.id }) { space ->
              SpaceCard(
                space = space,
                onOpen = { onOpen(space) },
                onPauseToggle = { paused -> onPauseToggle(space, paused) },
                onSwitchTo = { onSwitchTo(space) },
                onDelete = { pendingDelete = space },
              )
            }
          }
      }
    }
  }

  val toDelete = pendingDelete
  if (toDelete != null) {
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text(stringResource(R.string.detail_delete_title_named, toDelete.name)) },
      text = {
        Text(
          stringResource(
            if (toDelete.type == SpaceType.MANAGED_PROFILE) {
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
            pendingDelete = null
            onDelete(toDelete)
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun SpaceCard(
  space: SpaceItem,
  onOpen: () -> Unit,
  onPauseToggle: (Boolean) -> Unit,
  onSwitchTo: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    ClickableRow(
      onClick = onOpen,
      onClickLabel = stringResource(R.string.action_open_named, space.name),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = space.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(end = 4.dp),
          )
          AssistChip(
            onClick = onOpen,
            label = {
              Text(
                stringResource(
                  if (space.type == SpaceType.MANAGED_PROFILE) {
                    R.string.badge_profile
                  } else {
                    R.string.badge_user
                  },
                ),
              )
            },
          )
        }
        Text(
          text =
            stringResource(
              when {
                space.isPaused -> R.string.state_paused
                space.isActive -> R.string.state_running
                else -> R.string.state_stopped
              },
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val appCount = space.appCount
        Text(
          text =
            when {
              // An extra space is another Android user: its apps can only be read from inside it,
              // so the card says what to do there instead of claiming the count is unknown.
              space.type == SpaceType.EXTRA_USER -> stringResource(R.string.spaces_extra_hint)
              appCount != null -> pluralStringResource(R.plurals.spaces_apps_count, appCount, appCount)
              else -> stringResource(R.string.spaces_apps_unknown)
            },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    SpaceCardActions(
      space = space,
      onPauseToggle = onPauseToggle,
      onSwitchTo = onSwitchTo,
      onOpen = onOpen,
      onDelete = onDelete,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceCardActions(
  space: SpaceItem,
  onPauseToggle: (Boolean) -> Unit,
  onSwitchTo: () -> Unit,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    if (space.type == SpaceType.MANAGED_PROFILE) {
      TextButton(onClick = { onPauseToggle(!space.isPaused) }) {
        Text(
          stringResource(
            if (space.isPaused) R.string.action_resume else R.string.action_pause,
          ),
        )
      }
    } else {
      TextButton(onClick = onSwitchTo) {
        Text(stringResource(R.string.action_switch))
      }
    }
    TextButton(onClick = onOpen) { Text(stringResource(R.string.action_open)) }
    TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
  }
}
