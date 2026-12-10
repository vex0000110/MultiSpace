package com.vex.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.SpaceConsoleState
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.InfoCard
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.PrimaryAction
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.components.domainErrorText

/**
 * What the copy inside a space shows instead of the personal list. It says what this space has,
 * and offers the two steps that only this side can take: bring the store, and become the space's
 * home screen.
 */
@Composable
fun SpaceConsoleScreen(
  state: SpaceConsoleState?,
  busy: Boolean,
  error: DomainError?,
  onUseSpaceHome: () -> Unit,
  onBringIn: (String) -> Unit,
  onRefresh: () -> Unit,
  onDismissError: () -> Unit,
) {
  Scaffold { padding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SectionTitle(text = state?.name ?: stringResource(R.string.space_console_title))
      Text(
        text = stringResource(R.string.space_console_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (error != null) {
        ErrorBanner(text = domainErrorText(error))
        SecondaryAction(text = stringResource(R.string.action_dismiss), onClick = onDismissError)
      }

      val loaded = state
      if (loaded == null) {
        LoadingBlock(text = stringResource(R.string.space_console_loading))
      } else {
        InfoCard(
          title = stringResource(R.string.space_console_store_title),
          body =
            stringResource(
              if (loaded.storeInstalled) {
                R.string.space_console_store_ready
              } else {
                R.string.space_console_store_missing
              },
            ),
        )
        InfoCard(
          title = stringResource(R.string.space_console_home_title),
          body =
            stringResource(
              if (loaded.isSpaceHome) {
                R.string.space_console_home_on
              } else {
                R.string.space_console_home_off
              },
            ),
        )
        InfoCard(
          title = stringResource(R.string.space_console_apps_title),
          body =
            loaded.appCount?.let { count ->
              stringResource(R.string.space_console_apps_value, count)
            } ?: stringResource(R.string.space_console_apps_unknown),
        )

        if (loaded.phoneApps.isNotEmpty()) {
          SectionTitle(text = stringResource(R.string.space_console_bring_title))
          Text(
            text = stringResource(R.string.space_console_bring_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          loaded.phoneApps.forEach { app ->
            InfoCard(
              title = app.label,
              body = app.packageName,
              action = {
                SecondaryAction(
                  text = stringResource(R.string.space_console_action_bring),
                  onClick = { onBringIn(app.packageName) },
                  enabled = !busy,
                )
              },
            )
          }
        }

        if (!loaded.isSpaceHome) {
          PrimaryAction(
            text = stringResource(R.string.space_console_action_home),
            onClick = onUseSpaceHome,
            enabled = !busy,
          )
        }
        SecondaryAction(
          text = stringResource(R.string.space_console_action_refresh),
          onClick = onRefresh,
          enabled = !busy,
        )
      }
    }
  }
}
