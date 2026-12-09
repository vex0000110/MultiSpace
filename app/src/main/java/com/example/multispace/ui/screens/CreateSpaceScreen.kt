package com.example.multispace.ui.screens

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.data.admin.ProfilePostProvisioner
import com.example.multispace.domain.model.UiState
import com.example.multispace.domain.provisioning.BlockedReason
import com.example.multispace.domain.provisioning.CreationFailureReason
import com.example.multispace.domain.provisioning.SpaceCreationState
import com.example.multispace.domain.provisioning.TargetSpaceKind
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.viewmodel.CreateSpaceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSpaceScreen(
  uiState: UiState<SpaceCreationState>,
  viewModel: CreateSpaceViewModel,
  onDone: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current

  LaunchedEffect(Unit) {
    viewModel.startCheck()
  }

  val provisionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        viewModel.onSystemProvisioningResult(accepted = true)
      } else {
        viewModel.onSystemProvisioningResult(accepted = false, detailCode = null)
      }
    }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.create_title)) },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("create_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
      )
    },
  ) { innerPadding ->
    UiStateHost(
      state = uiState,
      emptyTitle = "",
      emptyBody = "",
      onRetry = { viewModel.startCheck() },
      modifier = Modifier.padding(innerPadding).fillMaxSize(),
    ) { state ->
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
          when (state) {
            SpaceCreationState.Checking -> {
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  CircularProgressIndicator()
                  Spacer(Modifier.height(14.dp))
                  Text(stringResource(R.string.create_checking), style = MaterialTheme.typography.bodyLarge)
                }
              }
            }

            is SpaceCreationState.ReadyToChoose -> {
              var extraName by remember { mutableStateOf("Extra Space") }

              Text(
                text = stringResource(R.string.create_choose_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                  Text(stringResource(R.string.create_managed_title), style = MaterialTheme.typography.titleLarge)
                  Text(
                    stringResource(R.string.create_managed_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Button(
                    onClick = {
                      val next = viewModel.selectManagedProfile()
                      if (next is SpaceCreationState.AwaitingSystemConsent) {
                        val intent =
                          Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
                            putExtra(
                              DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                              ProfilePostProvisioner.adminComponent(context),
                            )
                          }
                        try {
                          provisionLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                          viewModel.onSystemProvisioningResult(false, "NO_PROVISIONER")
                        } catch (_: SecurityException) {
                          viewModel.onSystemProvisioningResult(false, "SECURITY")
                        } catch (_: RuntimeException) {
                          viewModel.onSystemProvisioningResult(false, "ERROR")
                        }
                      }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("create_managed_button"),
                  ) {
                    Text(stringResource(R.string.create_managed_button))
                  }
                }
              }

              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  Icon(Icons.Outlined.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                  Text(stringResource(R.string.create_extra_title), style = MaterialTheme.typography.titleLarge)
                  Text(
                    stringResource(R.string.create_extra_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  OutlinedTextField(
                    value = extraName,
                    onValueChange = { extraName = it },
                    label = { Text(stringResource(R.string.create_extra_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_extra_name_input"),
                  )
                  Button(
                    onClick = { viewModel.createExtraSpace(extraName) },
                    modifier = Modifier.fillMaxWidth().testTag("create_extra_button"),
                  ) {
                    Text(stringResource(R.string.create_extra_button))
                  }
                }
              }
            }

            is SpaceCreationState.Blocked -> {
              BlockedStateCard(
                reason = state.reason,
                onRetry = { viewModel.startCheck() },
                onOpenSystemSettings = {
                  try {
                    context.startActivity(
                      Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                  } catch (_: RuntimeException) {
                  }
                },
              )
            }

            SpaceCreationState.AwaitingSystemConsent,
            SpaceCreationState.ProvisioningManagedProfile -> {
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  CircularProgressIndicator()
                  Text(stringResource(R.string.create_provisioning_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                  Text(stringResource(R.string.create_provisioning_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
              }
            }

            SpaceCreationState.WaitingForAgent -> {
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  CircularProgressIndicator()
                  Text(stringResource(R.string.create_waiting_agent_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                  Text(stringResource(R.string.create_waiting_agent_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                  Button(
                    onClick = { viewModel.checkAgentAgain() },
                    modifier = Modifier.fillMaxWidth().testTag("create_check_agent_button"),
                  ) {
                    Text(stringResource(R.string.create_check_agent))
                  }
                }
              }
            }

            is SpaceCreationState.CreatingExtraUser -> {
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  CircularProgressIndicator()
                  Text(stringResource(R.string.create_creating_user), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                }
              }
            }

            is SpaceCreationState.Created -> {
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(56.dp))
                  Text(stringResource(R.string.create_success_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                  Text(
                    text =
                      stringResource(
                        if (state.kind == TargetSpaceKind.MANAGED_PROFILE) R.string.create_success_managed
                        else R.string.create_success_extra,
                      ),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                  )
                  Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth().testTag("create_done_button"),
                  ) {
                    Text(stringResource(R.string.create_done_button))
                  }
                }
              }
            }

            is SpaceCreationState.Failed -> {
              val body =
                when (state.reason) {
                  CreationFailureReason.USER_CANCELLED -> stringResource(R.string.failed_user_cancelled)
                  CreationFailureReason.AGENT_TIMEOUT -> stringResource(R.string.failed_agent_timeout)
                  CreationFailureReason.FRAMEWORK_ERROR,
                  CreationFailureReason.USER_OPERATION_FAILED ->
                    stringResource(R.string.failed_generic, state.detailCode ?: "ERROR")
                }
              Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                  Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                  Button(
                    onClick = { viewModel.startCheck() },
                    modifier = Modifier.fillMaxWidth().testTag("create_retry_button"),
                  ) {
                    Text(stringResource(R.string.state_retry))
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BlockedStateCard(
  reason: BlockedReason,
  onRetry: () -> Unit,
  onOpenSystemSettings: () -> Unit,
) {
  val context = LocalContext.current
  var adbCopied by remember { mutableStateOf(false) }

  Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (reason == BlockedReason.DEVICE_OWNER_REQUIRED) {
        Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(stringResource(R.string.create_adb_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(R.string.create_adb_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        val cmd = stringResource(R.string.create_adb_command)
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = cmd,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(14.dp).testTag("adb_command_text"),
          )
        }
        OutlinedButton(
          onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("ADB Command", cmd))
            adbCopied = true
          },
          modifier = Modifier.fillMaxWidth().testTag("copy_adb_command_button"),
        ) {
          Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.create_adb_copy))
        }
        if (adbCopied) {
          Text(
            text = stringResource(R.string.create_adb_copied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
          )
        }
        Button(
          onClick = onRetry,
          modifier = Modifier.fillMaxWidth().testTag("adb_recheck_button"),
        ) {
          Text(stringResource(R.string.create_recheck))
        }
      } else {
        val messageRes =
          when (reason) {
            BlockedReason.FEATURE_MANAGED_USERS_MISSING -> R.string.blocked_feature_missing
            BlockedReason.PROVISIONING_DISALLOWED -> R.string.blocked_provisioning_disallowed
            BlockedReason.POLICY_DISALLOW_ADD_MANAGED_PROFILE -> R.string.blocked_policy_disallow
            BlockedReason.FOREIGN_MANAGED_PROFILE_EXISTS -> R.string.blocked_foreign_profile
            BlockedReason.ALREADY_PROVISIONED_MANAGED_PROFILE -> R.string.blocked_already_managed
            BlockedReason.MANAGED_PROFILE_PAUSED -> R.string.err_profile_paused
            BlockedReason.MAX_USERS_OR_DISABLED -> R.string.blocked_max_users
            BlockedReason.DEVICE_OWNER_REQUIRED -> R.string.create_adb_body
          }
        Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
        Text(stringResource(messageRes), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(
          onClick = onRetry,
          modifier = Modifier.fillMaxWidth().testTag("blocked_retry_button"),
        ) {
          Text(stringResource(R.string.state_retry))
        }
        OutlinedButton(
          onClick = onOpenSystemSettings,
          modifier = Modifier.fillMaxWidth().testTag("blocked_system_settings_button"),
        ) {
          Text(stringResource(R.string.open_system_settings))
        }
      }
    }
  }
}
