package com.vex.multispace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PermissionKind
import com.vex.multispace.domain.model.PermissionRow
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PermissionState
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.components.breakableIdentifier
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(
  rows: List<PermissionRow>,
  loading: Boolean,
  answer: PermissionAnswer?,
  error: DomainError?,
  onRequest: (PermissionSpec) -> Unit,
  onOpenSettings: (PermissionSpec) -> Unit,
  onDismissAnswer: () -> Unit,
  onDismissError: () -> Unit,
  onBack: () -> Unit,
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.perms_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
      )
    },
  ) { padding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.perms_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (answer != null) {
        AnswerBanner(answer = answer, onDismiss = onDismissAnswer)
      }
      if (error != null) {
        ErrorBanner(text = domainErrorText(error))
        TextButton(onClick = onDismissError) { Text(stringResource(R.string.action_dismiss)) }
      }

      if (loading) {
        // The rows come from the device on a background thread; saying nothing while they load
        // is not the same as saying this phone has nothing.
        Text(
          text = stringResource(R.string.perms_loading),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Section(rows, PermissionKind.RUNTIME) { spec, row ->
          RowAction(
            row = row,
            actionLabel =
              if (row.state == PermissionState.BLOCKED) {
                stringResource(R.string.perms_open_app_settings)
              } else {
                stringResource(R.string.perms_allow)
              },
            onAction = {
              if (row.state == PermissionState.BLOCKED) onOpenSettings(spec) else onRequest(spec)
            },
          )
        }

        Section(rows, PermissionKind.SPECIAL) { spec, row ->
          RowAction(
            row = row,
            actionLabel = stringResource(R.string.perms_open_settings),
            onAction = { onOpenSettings(spec) },
          )
        }

        Section(rows, PermissionKind.ADB_ONLY) { _, row ->
          val command = row.spec.adbCommand
          if (command != null) {
            CopyableCommand(command = command)
          }
        }

        Section(rows, PermissionKind.IMPOSSIBLE) { _, _ -> }
      }
    }
  }
}

@Composable
private fun Section(
  rows: List<PermissionRow>,
  kind: PermissionKind,
  action: @Composable (PermissionSpec, PermissionRow) -> Unit,
) {
  val sectionRows = rows.filter { it.spec.kind == kind }
  if (sectionRows.isEmpty()) return
  SectionTitle(text = sectionTitle(kind))
  Text(
    text = sectionBody(kind),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  for (row in sectionRows) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(text = permissionLabel(row.spec), style = MaterialTheme.typography.bodyLarge)
      Text(
        text = permissionBody(row.spec),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.perms_state_line, stateLabel(row.state)),
        style = MaterialTheme.typography.labelMedium,
        color =
          when (row.state) {
            PermissionState.GRANTED -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          },
      )
      row.spec.note?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      action(row.spec, row)
    }
  }
}

@Composable
private fun RowAction(
  row: PermissionRow,
  actionLabel: String,
  onAction: () -> Unit,
) {
  if (row.state == PermissionState.GRANTED) return
  TextButton(onClick = onAction) { Text(actionLabel) }
}

@Composable
private fun CopyableCommand(command: String) {
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
          .padding(10.dp),
    ) {
      Text(
        text = command.breakableIdentifier(),
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
      )
    }
    TextButton(
      onClick = {
        clipboard.setText(AnnotatedString(command))
        copied = true
      },
    ) {
      Text(if (copied) stringResource(R.string.perms_copied) else stringResource(R.string.perms_copy))
    }
  }
}

@Composable
private fun AnswerBanner(
  answer: PermissionAnswer,
  onDismiss: () -> Unit,
) {
  val text =
    when {
      answer.granted -> stringResource(R.string.perms_answer_granted)
      answer.blocked -> stringResource(R.string.perms_answer_blocked)
      else -> stringResource(R.string.perms_answer_denied)
    }
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
        .padding(10.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(text = text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_dismiss)) }
    }
  }
}

@Composable
private fun sectionTitle(kind: PermissionKind): String =
  stringResource(
    when (kind) {
      PermissionKind.RUNTIME -> R.string.perms_section_runtime
      PermissionKind.SPECIAL -> R.string.perms_section_special
      PermissionKind.ADB_ONLY -> R.string.perms_section_adb
      PermissionKind.IMPOSSIBLE -> R.string.perms_section_impossible
    },
  )

@Composable
private fun sectionBody(kind: PermissionKind): String =
  stringResource(
    when (kind) {
      PermissionKind.RUNTIME -> R.string.perms_body_runtime
      PermissionKind.SPECIAL -> R.string.perms_body_special
      PermissionKind.ADB_ONLY -> R.string.perms_body_adb
      PermissionKind.IMPOSSIBLE -> R.string.perms_body_impossible
    },
  )

@Composable
private fun permissionLabel(spec: PermissionSpec): String =
  stringResource(
    when (spec.id) {
      "notifications" -> R.string.perm_notifications
      "accounts" -> R.string.perm_accounts
      "contacts" -> R.string.perm_contacts
      "calendar" -> R.string.perm_calendar
      "phone_state" -> R.string.perm_phone_state
      "sms" -> R.string.perm_sms
      "call_log" -> R.string.perm_call_log
      "write_call_log" -> R.string.perm_write_call_log
      "overlay" -> R.string.perm_overlay
      "write_settings" -> R.string.perm_write_settings
      "all_files" -> R.string.perm_all_files
      "battery" -> R.string.perm_battery
      "usage" -> R.string.perm_usage
      "secure_settings" -> R.string.perm_secure_settings
      "logs" -> R.string.perm_logs
      "dump" -> R.string.perm_dump
      "manage_users" -> R.string.perm_manage_users
      "create_users" -> R.string.perm_create_users
      "interact_across_users" -> R.string.perm_interact_across_users
      "install_packages" -> R.string.perm_install_packages
      "delete_packages" -> R.string.perm_delete_packages
      "manage_device_admins" -> R.string.perm_manage_device_admins
      "manage_owners" -> R.string.perm_manage_owners
      "privileged_phone_state" -> R.string.perm_privileged_phone_state
      else -> R.string.perms_unknown
    },
  )

@Composable
private fun permissionBody(spec: PermissionSpec): String {
  val used = spec.usedByFeature
  val description =
    if (used == null) {
      stringResource(R.string.perms_not_used)
    } else {
      stringResource(R.string.perms_used_by, used)
    }
  return "$description  ${spec.permission.breakableIdentifier()}"
}

@Composable
private fun stateLabel(state: PermissionState): String =
  stringResource(
    when (state) {
      PermissionState.GRANTED -> R.string.perms_state_granted
      PermissionState.DENIED -> R.string.perms_state_denied
      PermissionState.NEVER_ASKED -> R.string.perms_state_never_asked
      PermissionState.BLOCKED -> R.string.perms_state_blocked
      PermissionState.NOT_GRANTABLE -> R.string.perms_state_not_grantable
    },
  )
