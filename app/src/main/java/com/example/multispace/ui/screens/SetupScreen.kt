package com.example.multispace.ui.screens

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.multispace.domain.provisioning.ProvisioningFailureReason
import com.example.multispace.domain.provisioning.ProvisioningState
import com.example.multispace.domain.provisioning.UnsupportedReason
import com.example.multispace.ui.components.UiStateHost
import com.example.multispace.ui.components.WorkSpaceDiagram
import com.example.multispace.ui.viewmodel.SetupUiContent
import com.example.multispace.ui.viewmodel.SetupViewModel

@Composable
fun SetupScreen(
  uiState: UiState<SetupUiContent>,
  viewModel: SetupViewModel,
  onEnterApp: () -> Unit,
  onOpenLimitations: () -> Unit,
) {
  val context = LocalContext.current
  val provisionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        viewModel.onSystemProvisioningResult(accepted = true)
      } else {
        viewModel.onSystemProvisioningResult(accepted = false, detailCode = null)
      }
    }

  Scaffold { innerPadding ->
    UiStateHost(
      state = uiState,
      emptyTitle = "",
      emptyBody = "",
      onRetry = { viewModel.startPreCheck() },
      modifier = Modifier.padding(innerPadding),
    ) { content ->
      if (content.introStep in 0..2) {
        BackHandler(enabled = content.introStep > 0) {
          viewModel.previousIntroStep()
        }
        IntroStepView(
          step = content.introStep,
          onNext = { viewModel.nextIntroStep() },
          onSkip = { viewModel.skipToPreCheck() },
          onOpenLimitations = onOpenLimitations,
        )
      } else {
        ProvisioningStatusView(
          state = content.provisioningState,
          resumeFeedbackFailed = content.resumeFeedbackFailed,
          onLaunchProvisioning = {
            viewModel.onLaunchProvisioningClicked()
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
              viewModel.onSystemProvisioningResult(accepted = false, detailCode = "NO_PROVISIONER")
            } catch (_: SecurityException) {
              viewModel.onSystemProvisioningResult(accepted = false, detailCode = "SECURITY")
            } catch (_: RuntimeException) {
              viewModel.onSystemProvisioningResult(accepted = false, detailCode = "ERROR")
            }
          },
          onRetryPreCheck = { viewModel.startPreCheck() },
          onCheckAgentAgain = { viewModel.checkAgentAgain() },
          onAttemptResume = { viewModel.attemptResumePaused() },
          onEnterApp = onEnterApp,
          onOpenSystemSettings = {
            try {
              context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
            } catch (_: RuntimeException) {
            }
          },
          onOpenLimitations = onOpenLimitations,
        )
      }
    }
  }
}

@Composable
private fun IntroStepView(
  step: Int,
  onNext: () -> Unit,
  onSkip: () -> Unit,
  onOpenLimitations: () -> Unit,
) {
  val titleRes =
    when (step) {
      0 -> R.string.setup_intro_1_title
      1 -> R.string.setup_intro_2_title
      else -> R.string.setup_intro_3_title
    }
  val bodyRes =
    when (step) {
      0 -> R.string.setup_intro_1_body
      1 -> R.string.setup_intro_2_body
      else -> R.string.setup_intro_3_body
    }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      tonalElevation = 2.dp,
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.setup_step_indicator, step + 1),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          TextButton(
            onClick = onSkip,
            modifier = Modifier.testTag("setup_skip_button"),
          ) {
            Text(stringResource(R.string.setup_skip))
          }
        }
        Spacer(Modifier.height(12.dp))
        WorkSpaceDiagram(step = step)
        Spacer(Modifier.height(16.dp))
        Text(
          text = stringResource(titleRes),
          style = MaterialTheme.typography.headlineSmall,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
          text = stringResource(bodyRes),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
          onClick = onNext,
          modifier = Modifier.fillMaxWidth().testTag("setup_next_button"),
        ) {
          Text(
            stringResource(if (step < 2) R.string.setup_next else R.string.setup_start_check),
          )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
          onClick = onOpenLimitations,
          modifier = Modifier.testTag("setup_limits_link"),
        ) {
          Text(stringResource(R.string.setup_limitations_link))
        }
      }
    }
  }
}

@Composable
private fun ProvisioningStatusView(
  state: ProvisioningState,
  resumeFeedbackFailed: Boolean,
  onLaunchProvisioning: () -> Unit,
  onRetryPreCheck: () -> Unit,
  onCheckAgentAgain: () -> Unit,
  onAttemptResume: () -> Unit,
  onEnterApp: () -> Unit,
  onOpenSystemSettings: () -> Unit,
  onOpenLimitations: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      tonalElevation = 2.dp,
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        when (state) {
          ProvisioningState.Checking -> {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_checking_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_checking_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
          }

          ProvisioningState.Ready -> {
            Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_ready_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_ready_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(
              onClick = onLaunchProvisioning,
              modifier = Modifier.fillMaxWidth().testTag("setup_create_profile_button"),
            ) {
              Text(stringResource(R.string.setup_ready_action))
            }
          }

          ProvisioningState.AwaitingConsent,
          ProvisioningState.Provisioning -> {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_provisioning_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_provisioning_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
          }

          ProvisioningState.WaitingForAgent -> {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_waiting_agent_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_waiting_agent_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(
              onClick = onCheckAgentAgain,
              modifier = Modifier.fillMaxWidth().testTag("setup_check_agent_button"),
            ) {
              Text(stringResource(R.string.setup_check_again))
            }
          }

          ProvisioningState.AlreadyProvisioned,
          ProvisioningState.Provisioned -> {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_provisioned_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_provisioned_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(
              onClick = onEnterApp,
              modifier = Modifier.fillMaxWidth().testTag("setup_enter_app_button"),
            ) {
              Text(stringResource(R.string.setup_enter_app))
            }
          }

          ProvisioningState.ForeignProfile -> {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_foreign_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_foreign_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            ManualFallbackCard(stringResource(R.string.setup_foreign_manual))
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetryPreCheck, modifier = Modifier.fillMaxWidth().testTag("setup_retry_button")) {
              Text(stringResource(R.string.state_retry))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenSystemSettings, modifier = Modifier.fillMaxWidth().testTag("setup_system_settings_button")) {
              Text(stringResource(R.string.setup_open_system_settings))
            }
          }

          ProvisioningState.Paused -> {
            Icon(Icons.Outlined.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.setup_paused_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_paused_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (resumeFeedbackFailed) {
              Spacer(Modifier.height(12.dp))
              ManualFallbackCard(stringResource(R.string.setup_paused_manual))
            } else {
              Spacer(Modifier.height(12.dp))
              ManualFallbackCard(stringResource(R.string.setup_paused_manual))
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onAttemptResume, modifier = Modifier.fillMaxWidth().testTag("setup_resume_button")) {
              Text(stringResource(R.string.setup_paused_action))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRetryPreCheck, modifier = Modifier.fillMaxWidth().testTag("setup_retry_button")) {
              Text(stringResource(R.string.state_retry))
            }
          }

          is ProvisioningState.Unsupported -> {
            val titleRes =
              when (state.reason) {
                UnsupportedReason.FEATURE_MISSING -> R.string.setup_unsupported_feature_title
                UnsupportedReason.POLICY_RESTRICTION -> R.string.setup_unsupported_policy_title
                UnsupportedReason.PROVISIONING_DISALLOWED -> R.string.setup_unsupported_oem_title
              }
            val bodyRes =
              when (state.reason) {
                UnsupportedReason.FEATURE_MISSING -> R.string.setup_unsupported_feature_body
                UnsupportedReason.POLICY_RESTRICTION -> R.string.setup_unsupported_policy_body
                UnsupportedReason.PROVISIONING_DISALLOWED -> R.string.setup_unsupported_oem_body
              }
            Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(titleRes), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            ManualFallbackCard(stringResource(R.string.setup_unsupported_manual))
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetryPreCheck, modifier = Modifier.fillMaxWidth().testTag("setup_retry_button")) {
              Text(stringResource(R.string.state_retry))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenSystemSettings, modifier = Modifier.fillMaxWidth().testTag("setup_system_settings_button")) {
              Text(stringResource(R.string.setup_open_system_settings))
            }
          }

          is ProvisioningState.Failed -> {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            val title =
              if (state.reason == ProvisioningFailureReason.USER_CANCELLED) {
                stringResource(R.string.setup_user_refused_title)
              } else {
                stringResource(R.string.setup_failed_title)
              }
            val body =
              when (state.reason) {
                ProvisioningFailureReason.USER_CANCELLED -> stringResource(R.string.setup_user_refused_body)
                ProvisioningFailureReason.AGENT_TIMEOUT -> stringResource(R.string.setup_failed_timeout_body)
                ProvisioningFailureReason.FRAMEWORK_ERROR ->
                  stringResource(R.string.setup_failed_generic_body, state.detailCode ?: "ERROR")
              }
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetryPreCheck, modifier = Modifier.fillMaxWidth().testTag("setup_retry_button")) {
              Text(stringResource(R.string.state_retry))
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onOpenLimitations, modifier = Modifier.testTag("setup_limits_link")) {
          Text(stringResource(R.string.setup_limitations_link))
        }
      }
    }
  }
}

@Composable
private fun ManualFallbackCard(text: String) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(14.dp),
    )
  }
}
