package com.example.multispace.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.TokenAccessStatus
import com.example.multispace.domain.model.TokenDuration
import com.example.multispace.domain.model.UiState
import com.example.multispace.ui.components.AppIconView
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.domainErrorMessage
import com.example.multispace.ui.viewmodel.ClonesNotice
import com.example.multispace.ui.viewmodel.ClonesUiContent
import com.example.multispace.ui.viewmodel.ClonesViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClonesScreen(
  uiState: UiState<ClonesUiContent>,
  viewModel: ClonesViewModel,
  packageGateway: AndroidPackageGateway,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current

  UiStateHost(
    state = uiState,
    emptyTitle = stringResource(R.string.clones_empty_title),
    emptyBody = stringResource(R.string.clones_empty_body),
    onRetry = { viewModel.refresh(showLoading = true) },
    modifier = modifier.fillMaxSize(),
  ) { content ->
    Column(modifier = Modifier.fillMaxSize()) {
      FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { viewModel.freezeAll(true) },
          modifier = Modifier.testTag("clones_freeze_all_button"),
        ) {
          Icon(Icons.Outlined.AcUnit, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.clones_freeze_all))
        }
        OutlinedButton(
          onClick = { viewModel.freezeAll(false) },
          modifier = Modifier.testTag("clones_unfreeze_all_button"),
        ) {
          Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.clones_unfreeze_all))
        }
        OutlinedButton(
          onClick = { viewModel.enforceExpiredTokens() },
          modifier = Modifier.testTag("clones_enforce_tokens_button"),
        ) {
          Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.token_enforce_all_button))
        }
      }

      if (content.notice != null) {
        NoticeBanner(
          notice = content.notice,
          onDismiss = { viewModel.clearNotice() },
        )
      }

      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 168.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("clones_grid"),
      ) {
        items(content.clones, key = { it.packageName }) { clone ->
          CloneTileCard(
            clone = clone,
            packageGateway = packageGateway,
            onLaunch = { viewModel.openClone(clone.packageName) },
            onToggleFreeze = { viewModel.toggleFreeze(clone) },
            onOpenTokens = { viewModel.openTokenSheet(clone) },
            onRemove = { viewModel.removeClone(clone) },
            onHelp = { viewModel.openHelpDialog(clone) },
          )
        }
      }
    }

    val tokenClone = content.selectedTokenClone
    if (tokenClone != null) {
      TokenManagerDialog(
        clone = tokenClone,
        onIssue = { duration -> viewModel.issueToken(tokenClone.packageName, duration) },
        onRevoke = { keepGated -> viewModel.revokeToken(tokenClone.packageName, keepGated) },
        onCopy = { payload ->
          val clipboard = context.getSystemService(ClipboardManager::class.java)
          clipboard?.setPrimaryClip(ClipData.newPlainText("MultiSpace Token", payload))
        },
        onDismiss = { viewModel.closeTokenSheet() },
      )
    }

    val helpClone = content.helpClone
    if (helpClone != null) {
      AppHelpDialog(
        onOpenInPrimary = {
          viewModel.closeHelpDialog()
          viewModel.openInPrimary(helpClone.packageName)
        },
        onDismiss = { viewModel.closeHelpDialog() },
      )
    }
  }
}

@Composable
private fun NoticeBanner(
  notice: ClonesNotice,
  onDismiss: () -> Unit,
) {
  val text =
    when (notice) {
      is ClonesNotice.BatchFreezeDone -> {
        if (notice.frozen && notice.result.failedPackages.isNotEmpty()) {
          stringResource(
            R.string.clones_partial_freeze_msg,
            notice.result.succeededCount,
            notice.result.failedPackages.size,
          )
        } else if (notice.frozen) {
          stringResource(R.string.clones_all_frozen_msg, notice.result.succeededCount)
        } else {
          stringResource(R.string.clones_all_unfrozen_msg, notice.result.succeededCount)
        }
      }
      ClonesNotice.SystemAppCannotUninstall -> stringResource(R.string.clones_remove_system_note)
      ClonesNotice.TokenIssued -> stringResource(R.string.token_status_active)
      ClonesNotice.TokenRevoked -> stringResource(R.string.token_status_none)
      is ClonesNotice.ExpiredEnforced ->
        stringResource(R.string.clones_all_frozen_msg, notice.count)
      is ClonesNotice.ActionError -> domainErrorMessage(notice.error)
    }

  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.weight(1f),
      )
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.state_close))
      }
    }
  }
}

@Composable
private fun CloneTileCard(
  clone: CloneApp,
  packageGateway: AndroidPackageGateway,
  onLaunch: () -> Unit,
  onToggleFreeze: () -> Unit,
  onOpenTokens: () -> Unit,
  onRemove: () -> Unit,
  onHelp: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    tonalElevation = 2.dp,
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onLaunch)
        .testTag("clone_card_${clone.packageName}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        AppIconView(
          packageName = clone.packageName,
          appLabel = clone.label,
          inWorkProfile = true,
          dimmed = clone.isSuspended,
          packageGateway = packageGateway,
          size = 52.dp,
        )
        IconButton(
          onClick = onHelp,
          modifier = Modifier.size(48.dp).testTag("clone_help_${clone.packageName}"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
            contentDescription = stringResource(R.string.clone_help_button),
          )
        }
      }

      Text(
        text = clone.label,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      if (clone.isSuspended) {
        AssistChip(
          onClick = onToggleFreeze,
          label = { Text(stringResource(R.string.clones_frozen_label)) },
          leadingIcon = {
            Icon(
              Icons.Outlined.AcUnit,
              contentDescription = stringResource(R.string.cd_frozen_badge),
              modifier = Modifier.size(16.dp),
            )
          },
        )
      }

      if (clone.tokenStatus != TokenAccessStatus.UNGATED) {
        val statusRes =
          when (clone.tokenStatus) {
            TokenAccessStatus.ACTIVE -> R.string.token_status_active
            TokenAccessStatus.EXPIRED -> R.string.token_status_expired
            TokenAccessStatus.REVOKED_OR_MISSING -> R.string.token_status_none
            TokenAccessStatus.UNGATED -> R.string.token_status_open
          }
        AssistChip(
          onClick = onOpenTokens,
          label = { Text(stringResource(statusRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          leadingIcon = {
            Icon(
              Icons.Outlined.Key,
              contentDescription = stringResource(R.string.cd_token_locked_badge),
              modifier = Modifier.size(16.dp),
            )
          },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onLaunch,
          modifier = Modifier.size(48.dp).testTag("clone_launch_${clone.packageName}"),
        ) {
          Icon(Icons.Outlined.PlayArrow, contentDescription = stringResource(R.string.apps_action_open))
        }
        IconButton(
          onClick = onToggleFreeze,
          modifier = Modifier.size(48.dp).testTag("clone_freeze_${clone.packageName}"),
        ) {
          Icon(
            imageVector = if (clone.isSuspended) Icons.Outlined.LockOpen else Icons.Outlined.AcUnit,
            contentDescription =
              stringResource(if (clone.isSuspended) R.string.clones_unfreeze else R.string.clones_freeze),
          )
        }
        IconButton(
          onClick = onOpenTokens,
          modifier = Modifier.size(48.dp).testTag("clone_token_${clone.packageName}"),
        ) {
          Icon(Icons.Outlined.Key, contentDescription = stringResource(R.string.token_manage_action))
        }
        IconButton(
          onClick = onRemove,
          modifier = Modifier.size(48.dp).testTag("clone_remove_${clone.packageName}"),
        ) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.clones_remove))
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TokenManagerDialog(
  clone: CloneApp,
  onIssue: (TokenDuration) -> Unit,
  onRevoke: (Boolean) -> Unit,
  onCopy: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedDuration by remember { mutableStateOf(TokenDuration.ONE_HOUR) }
  var copied by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.token_sheet_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = clone.label,
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text = stringResource(R.string.token_sheet_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val currentStatusText =
          when (clone.tokenStatus) {
            TokenAccessStatus.UNGATED -> stringResource(R.string.token_status_open)
            TokenAccessStatus.ACTIVE -> stringResource(R.string.token_status_active)
            TokenAccessStatus.EXPIRED -> stringResource(R.string.token_status_expired)
            TokenAccessStatus.REVOKED_OR_MISSING -> stringResource(R.string.token_status_none)
          }
        Text(
          text = currentStatusText,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )

        val token = clone.activeToken
        if (token != null) {
          val expText =
            if (token.expiresAtMs == null) {
              stringResource(R.string.token_never_expires)
            } else {
              stringResource(
                R.string.token_expires_at,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                  .format(Date(token.expiresAtMs)),
              )
            }
          Text(expText, style = MaterialTheme.typography.bodySmall)
          OutlinedButton(
            onClick = {
              onCopy(token.signedPayload)
              copied = true
            },
            modifier = Modifier.fillMaxWidth().testTag("token_copy_button"),
          ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.token_copy_button))
          }
          if (copied) {
            Text(
              text = stringResource(R.string.token_copied_msg),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.tertiary,
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          val options =
            listOf(
              TokenDuration.FIFTEEN_MINUTES to R.string.token_duration_15m,
              TokenDuration.ONE_HOUR to R.string.token_duration_1h,
              TokenDuration.TWENTY_FOUR_HOURS to R.string.token_duration_24h,
              TokenDuration.UNLIMITED to R.string.token_duration_unlimited,
            )
          options.forEach { (dur, labelRes) ->
            FilterChip(
              selected = selectedDuration == dur,
              onClick = { selectedDuration = dur },
              label = { Text(stringResource(labelRes)) },
            )
          }
        }

        Button(
          onClick = { onIssue(selectedDuration) },
          modifier = Modifier.fillMaxWidth().testTag("token_issue_button"),
        ) {
          Text(stringResource(R.string.token_issue_button))
        }

        OutlinedButton(
          onClick = { onRevoke(true) },
          modifier = Modifier.fillMaxWidth().testTag("token_revoke_button"),
        ) {
          Text(stringResource(R.string.token_revoke_button))
        }

        Text(
          text = stringResource(R.string.token_honest_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.state_close))
      }
    },
  )
}
