package com.example.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multispace.ui.viewmodel.AdminGateUiState
import com.example.multispace.ui.viewmodel.AdminInputError

@Composable
fun AdminGateScreen(
  state: AdminGateUiState,
  onSetupPin: (String, String) -> Unit,
  onUnlock: (String) -> Unit,
) {
  Scaffold { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Surface(
        shape = MaterialTheme.shapes.large,
        tonalElevation = 2.dp,
        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
      ) {
        when (state) {
          is AdminGateUiState.SetupRequired -> {
            var pin by remember { mutableStateOf("") }
            var confirm by remember { mutableStateOf("") }

            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Outlined.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
              )
              Spacer(Modifier.height(16.dp))
              Text(
                text = stringResource(R.string.admin_setup_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(8.dp))
              Text(
                text = stringResource(R.string.admin_setup_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(20.dp))
              OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text(stringResource(R.string.admin_pin_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("admin_setup_pin_input"),
              )
              Spacer(Modifier.height(12.dp))
              OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it },
                label = { Text(stringResource(R.string.admin_pin_confirm_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("admin_setup_confirm_input"),
              )
              if (state.error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                  text =
                    when (state.error) {
                      AdminInputError.TOO_SHORT -> stringResource(R.string.admin_pin_too_short)
                      AdminInputError.MISMATCH -> stringResource(R.string.admin_pin_mismatch)
                      else -> stringResource(R.string.admin_pin_wrong)
                    },
                  color = MaterialTheme.colorScheme.error,
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
              Spacer(Modifier.height(20.dp))
              Button(
                onClick = { onSetupPin(pin, confirm) },
                modifier = Modifier.fillMaxWidth().testTag("admin_setup_save_button"),
              ) {
                Text(stringResource(R.string.admin_setup_button))
              }
            }
          }

          is AdminGateUiState.Locked -> {
            var pin by remember { mutableStateOf("") }

            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
              )
              Spacer(Modifier.height(16.dp))
              Text(
                text = stringResource(R.string.admin_unlock_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(8.dp))
              Text(
                text = stringResource(R.string.admin_unlock_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(20.dp))
              OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text(stringResource(R.string.admin_pin_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("admin_unlock_pin_input"),
              )
              if (state.error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                  text =
                    when (state.error) {
                      AdminInputError.LOCKED_OUT ->
                        stringResource(R.string.admin_pin_locked_cooldown, state.lockoutSeconds)
                      else -> stringResource(R.string.admin_pin_wrong)
                    },
                  color = MaterialTheme.colorScheme.error,
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
              Spacer(Modifier.height(20.dp))
              Button(
                onClick = { onUnlock(pin) },
                modifier = Modifier.fillMaxWidth().testTag("admin_unlock_button"),
              ) {
                Text(stringResource(R.string.admin_unlock_button))
              }
            }
          }

          AdminGateUiState.Unlocked -> Unit
        }
      }
    }
  }
}
