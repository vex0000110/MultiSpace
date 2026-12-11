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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PhoneApp
import com.vex.multispace.domain.model.SpaceAppEntry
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
  onSetFrozen: (String, Boolean) -> Unit,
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
              pluralStringResource(R.plurals.space_console_apps_value, count, count)
            } ?: stringResource(R.string.space_console_apps_unknown),
        )

        PhoneAppsSection(phoneApps = loaded.phoneApps, busy = busy, onBringIn = onBringIn)

        AppsSection(apps = loaded.apps, busy = busy, onSetFrozen = onSetFrozen)

        ReceivedSection(received = loaded.received)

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

/** The apps the phone had that this space does not, each with the one action that brings it in. */
@Composable
private fun PhoneAppsSection(
  phoneApps: List<PhoneApp>,
  busy: Boolean,
  onBringIn: (String) -> Unit,
) {
  if (phoneApps.isEmpty()) return
  SectionTitle(text = stringResource(R.string.space_console_bring_title))
  Text(
    text = stringResource(R.string.space_console_bring_body),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  phoneApps.forEach { app ->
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

/**
 * The apps in this space, each with the one switch that stops it. A frozen app is hidden from this
 * space's own user, so it cannot run or notify; the row stays here so it can always be unfrozen.
 */
@Composable
private fun AppsSection(
  apps: List<SpaceAppEntry>,
  busy: Boolean,
  onSetFrozen: (String, Boolean) -> Unit,
) {
  SectionTitle(text = stringResource(R.string.space_console_freeze_title))
  Text(
    text = stringResource(R.string.space_console_freeze_body),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  if (apps.isEmpty()) {
    Text(
      text = stringResource(R.string.space_console_freeze_empty),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  apps.forEach { app ->
    InfoCard(
      title = app.label,
      body =
        stringResource(
          if (app.frozen) R.string.space_console_app_frozen else R.string.space_console_app_running,
        ),
      action = {
        SecondaryAction(
          text =
            stringResource(
              if (app.frozen) R.string.space_console_action_unfreeze else R.string.space_console_action_freeze,
            ),
          onClick = { onSetFrozen(app.packageName, !app.frozen) },
          enabled = !busy,
        )
      },
    )
  }
}

/** What has arrived from the phone. The files live in this space's own storage, not a shared one. */
@Composable
private fun ReceivedSection(received: List<String>) {
  SectionTitle(text = stringResource(R.string.space_console_received_title))
  Text(
    text = stringResource(R.string.space_console_received_body),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  if (received.isEmpty()) {
    Text(
      text = stringResource(R.string.space_console_received_empty),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  received.forEach { name ->
    InfoCard(title = name, body = stringResource(R.string.space_console_received_where))
  }
}
