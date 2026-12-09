package com.example.multispace.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.domain.model.UiState
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.domainErrorMessage
import com.example.multispace.ui.viewmodel.SettingsFeedback
import com.example.multispace.ui.viewmodel.SettingsUiContent
import com.example.multispace.ui.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(
  uiState: UiState<SettingsUiContent>,
  viewModel: SettingsViewModel,
  onLockAdmin: () -> Unit,
  onOpenLimitations: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showDeleteDialog by remember { mutableStateOf(false) }
  var showChangePinDialog by remember { mutableStateOf(false) }
  var copiedDiag by remember { mutableStateOf(false) }

  UiStateHost(
    state = uiState,
    emptyTitle = "",
    emptyBody = "",
    onRetry = { viewModel.refresh(showLoading = true) },
    modifier = modifier.fillMaxSize(),
  ) { content ->
    var nameInput by remember(content.profileName) { mutableStateOf(content.profileName) }

    Column(
      modifier =
        Modifier.fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (content.actionError != null) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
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

        if (content.feedback != null) {
          val msgRes =
            when (content.feedback) {
              SettingsFeedback.RENAMED -> R.string.settings_rename_success
              SettingsFeedback.PIN_CHANGED -> R.string.admin_pin_changed
              SettingsFeedback.PAUSE_MANUAL_FALLBACK -> R.string.settings_pause_manual_fallback
              SettingsFeedback.DELETE_MANUAL_FALLBACK -> R.string.settings_delete_manual_fallback
            }
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(msgRes),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = { viewModel.clearMessages() }) {
                Text(stringResource(R.string.state_close))
              }
            }
          }
        }

        // Work Profile Controls
        Surface(
          shape = MaterialTheme.shapes.large,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_profile_section),
              style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
              value = nameInput,
              onValueChange = { nameInput = it },
              label = { Text(stringResource(R.string.settings_profile_name_label)) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("settings_profile_name_input"),
            )
            Button(
              onClick = { viewModel.renameProfile(nameInput) },
              modifier = Modifier.fillMaxWidth().testTag("settings_rename_button"),
            ) {
              Text(stringResource(R.string.settings_rename_button))
            }

            Spacer(Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.settings_pause_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                stringResource(
                  if (content.isPaused) R.string.settings_pause_status_paused
                  else R.string.settings_pause_status_active,
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { viewModel.togglePause(!content.isPaused) },
                modifier = Modifier.weight(1f).testTag("settings_pause_toggle_button"),
              ) {
                Icon(
                  imageVector =
                    if (content.isPaused) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  stringResource(
                    if (content.isPaused) R.string.settings_resume_button
                    else R.string.settings_pause_button,
                  ),
                )
              }
              OutlinedButton(
                onClick = { viewModel.refresh(showLoading = false) },
                modifier = Modifier.testTag("settings_refresh_button"),
              ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.settings_refresh_state))
              }
            }

            Button(
              onClick = { showDeleteDialog = true },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.error,
                  contentColor = MaterialTheme.colorScheme.onError,
                ),
              modifier = Modifier.fillMaxWidth().testTag("settings_delete_profile_button"),
            ) {
              Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.settings_delete_button))
            }
          }
        }

        // Security & Admin Card
        Surface(
          shape = MaterialTheme.shapes.large,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_security_section),
              style = MaterialTheme.typography.titleLarge,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Security,
                contentDescription = null,
                tint =
                  if (content.securityStatus.isIntegrityValid) {
                    MaterialTheme.colorScheme.tertiary
                  } else {
                    MaterialTheme.colorScheme.error
                  },
              )
              Text(
                text =
                  if (content.securityStatus.isIntegrityValid) {
                    stringResource(R.string.settings_security_status_ok)
                  } else {
                    stringResource(
                      R.string.settings_security_status_warn,
                      content.securityStatus.warningCode ?: "WARN",
                    )
                  },
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { showChangePinDialog = true },
                modifier = Modifier.weight(1f).testTag("settings_change_pin_button"),
              ) {
                Text(stringResource(R.string.admin_change_pin_title))
              }
              OutlinedButton(
                onClick = onLockAdmin,
                modifier = Modifier.weight(1f).testTag("settings_lock_admin_button"),
              ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.admin_lock_now))
              }
            }
            OutlinedButton(
              onClick = onOpenLimitations,
              modifier = Modifier.fillMaxWidth().testTag("settings_limits_button"),
            ) {
              Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.settings_limits_button))
            }
          }
        }

        // Diagnostics Card
        Surface(
          shape = MaterialTheme.shapes.large,
          tonalElevation = 1.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          val diag = content.diagnostics
          val reportText = remember(diag) {
            buildString {
              appendLine("Android: ${diag.androidRelease} (SDK ${diag.sdkInt})")
              appendLine("Device: ${diag.manufacturer} ${diag.model}")
              appendLine("Profile: ${diag.profileStateSummary}")
              appendLine("Security: ${diag.securitySummary}")
              appendLine("Events:")
              diag.recentEvents.forEach { appendLine("  $it") }
            }
          }

          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_diagnostics_section),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = reportText.trimEnd(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("MultiSpace Diagnostics", reportText))
                copiedDiag = true
              },
              modifier = Modifier.fillMaxWidth().testTag("settings_copy_diagnostics_button"),
            ) {
              Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.settings_diagnostics_copy))
            }
            if (copiedDiag) {
              Text(
                text = stringResource(R.string.settings_diagnostics_copied),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
              )
            }
          }
        }
      }
    }

    if (showDeleteDialog) {
      DeleteProfileConfirmDialog(
        profileName = content.profileName,
        cloneCount = content.cloneCount,
        onConfirmDelete = {
          showDeleteDialog = false
          viewModel.deleteProfile()
        },
        onDismiss = { showDeleteDialog = false },
      )
    }

    if (showChangePinDialog) {
      ChangeAdminPinDialog(
        onSave = { current, newPin ->
          showChangePinDialog = false
          viewModel.changeAdminPin(current, newPin)
        },
        onDismiss = { showChangePinDialog = false },
      )
    }
  }
}

@Composable
private fun DeleteProfileConfirmDialog(
  profileName: String,
  cloneCount: Int,
  onConfirmDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  var typedName by remember { mutableStateOf("") }
  val confirmed = typedName.trim() == profileName.trim()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.settings_delete_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_delete_dialog_body, cloneCount, profileName))
        OutlinedTextField(
          value = typedName,
          onValueChange = { typedName = it },
          label = { Text(stringResource(R.string.settings_delete_confirm_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("delete_confirm_name_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirmDelete,
        enabled = confirmed,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("delete_confirm_button"),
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
private fun ChangeAdminPinDialog(
  onSave: (String, String) -> Unit,
  onDismiss: () -> Unit,
) {
  var currentPin by remember { mutableStateOf("") }
  var newPin by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.admin_change_pin_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = currentPin,
          onValueChange = { currentPin = it },
          label = { Text(stringResource(R.string.admin_current_pin_label)) },
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = newPin,
          onValueChange = { newPin = it },
          label = { Text(stringResource(R.string.admin_new_pin_label)) },
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(onClick = { onSave(currentPin, newPin) }, enabled = newPin.length >= 6) {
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
