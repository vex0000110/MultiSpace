package com.vex.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.BlockReason
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.InfoCard
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.PrimaryAction
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSpaceScreen(
  state: CreationState,
  error: DomainError?,
  spaceName: String,
  onSpaceNameChange: (String) -> Unit,
  onProvisionProfile: () -> Unit,
  onCreateUser: () -> Unit,
  onRetry: () -> Unit,
  onBack: () -> Unit,
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.create_title)) },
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
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.create_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (error != null) {
        ErrorBanner(text = domainErrorText(error))
      }

      when (state) {
        is CreationState.Checking -> LoadingBlock(text = stringResource(R.string.create_checking))

        is CreationState.Blocked -> {
          ErrorBanner(
            text =
              stringResource(
                when (state.reason) {
                  BlockReason.FEATURE_MISSING -> R.string.create_blocked_feature
                  BlockReason.PROVISIONING_DISALLOWED -> R.string.create_blocked_provisioning
                  BlockReason.POLICY_RESTRICTION -> R.string.create_blocked_policy
                  BlockReason.FOREIGN_PROFILE -> R.string.create_blocked_foreign
                },
              ),
          )
          SecondaryAction(text = stringResource(R.string.create_retry), onClick = onRetry)
        }

        is CreationState.ProfilePaused -> {
          ErrorBanner(text = stringResource(R.string.create_blocked_paused))
          SecondaryAction(text = stringResource(R.string.create_retry), onClick = onRetry)
        }

        is CreationState.Ready -> {
          InfoCard(
            title = stringResource(R.string.create_profile_title),
            body = stringResource(R.string.create_profile_body),
            action = {
              if (state.canProvisionProfile) {
                PrimaryAction(
                  text = stringResource(R.string.create_profile_action),
                  onClick = onProvisionProfile,
                )
              } else {
                Text(
                  text = stringResource(R.string.create_profile_exists),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            },
          )

          InfoCard(
            title = stringResource(R.string.create_user_title),
            body =
              if (state.canCreateUser) {
                stringResource(R.string.create_user_body)
              } else {
                stringResource(R.string.create_user_unavailable)
              },
            action = {
              if (state.canCreateUser) {
                OutlinedTextField(
                  value = spaceName,
                  onValueChange = onSpaceNameChange,
                  label = { Text(stringResource(R.string.create_user_name_label)) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                PrimaryAction(
                  text = stringResource(R.string.create_user_action),
                  onClick = onCreateUser,
                  enabled = spaceName.isNotBlank(),
                )
              }
            },
          )

          SecondaryAction(text = stringResource(R.string.create_retry), onClick = onRetry)
        }

        is CreationState.CreatingUser -> LoadingBlock(text = stringResource(R.string.create_creating))

        is CreationState.UserCreated -> {
          InfoCard(
            title = stringResource(R.string.create_created),
            body = state.name,
          )
          PrimaryAction(text = stringResource(R.string.action_open), onClick = onBack)
        }

        is CreationState.Failed -> {
          ErrorBanner(text = domainErrorText(state.error))
          SecondaryAction(text = stringResource(R.string.create_retry), onClick = onRetry)
        }
      }
    }
  }
}
