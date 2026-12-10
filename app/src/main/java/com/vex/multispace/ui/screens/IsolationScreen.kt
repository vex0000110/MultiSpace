package com.vex.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.IsolationSupport
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsolationScreen(
  support: (IsolationControl) -> IsolationSupport,
  applied: Set<IsolationControl>,
  error: DomainError?,
  onToggle: (IsolationControl, Boolean) -> Unit,
  onUseSpaceHome: () -> Unit,
  onApplyTimeZone: () -> Unit,
  onSuspendPersonal: (Boolean) -> Unit,
  onDismissError: () -> Unit,
  onBack: () -> Unit,
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.isolation_title)) },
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
        text = stringResource(R.string.isolation_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (error != null) {
        ErrorBanner(text = domainErrorText(error))
        TextButton(onClick = onDismissError) { Text(stringResource(R.string.action_dismiss)) }
      }

      for (control in IsolationControl.entries) {
        HorizontalDivider()
        IsolationRow(
          control = control,
          state = support(control),
          applied = control in applied,
          onToggle = onToggle,
          onUseSpaceHome = onUseSpaceHome,
          onApplyTimeZone = onApplyTimeZone,
          onSuspendPersonal = onSuspendPersonal,
        )
      }
    }
  }
}

@Composable
private fun IsolationRow(
  control: IsolationControl,
  state: IsolationSupport,
  applied: Boolean,
  onToggle: (IsolationControl, Boolean) -> Unit,
  onUseSpaceHome: () -> Unit,
  onApplyTimeZone: () -> Unit,
  onSuspendPersonal: (Boolean) -> Unit,
) {
  // Two controls are one-shot actions rather than state: Android gives no way to read them back,
  // so a switch there would sit at off forever and claim the space is unprotected.
  val isAction = control in ACTION_CONTROLS
  val isSwitch = state == IsolationSupport.AVAILABLE && !isAction
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          // The whole row is the control, so TalkBack reads one switch and a tap anywhere on the
          // line works, instead of a switch a thumb has to find.
          .then(
            if (isSwitch) {
              Modifier.toggleable(
                value = applied,
                role = Role.Switch,
                onValueChange = { checked ->
                  if (control == IsolationControl.SUSPEND_PERSONAL_APPS) {
                    onSuspendPersonal(checked)
                  } else {
                    onToggle(control, checked)
                  }
                },
              )
            } else {
              Modifier
            },
          ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = controlLabel(control),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.weight(1f),
      )
      when {
        state != IsolationSupport.AVAILABLE ->
          Text(
            text = supportLabel(state),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        isAction ->
          TextButton(
            onClick = {
              if (control == IsolationControl.SPACE_TIMEZONE) onApplyTimeZone() else onUseSpaceHome()
            },
          ) { Text(actionLabel(control)) }
        else ->
          // Decorative: the row above carries the click and the semantics.
          Switch(checked = applied, onCheckedChange = null)
      }
    }
    Text(
      text = controlDescription(control),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (isAction && applied) {
      Text(
        text = stringResource(R.string.iso_action_done),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

/** The controls that are an action rather than a state this screen can read back. */
private val ACTION_CONTROLS = setOf(IsolationControl.SPACE_HOME, IsolationControl.SPACE_TIMEZONE)

@Composable
private fun actionLabel(control: IsolationControl): String =
  stringResource(
    when (control) {
      IsolationControl.SPACE_TIMEZONE -> R.string.iso_action_set_timezone
      else -> R.string.iso_action_set_home
    },
  )

@Composable
private fun controlLabel(control: IsolationControl): String =
  stringResource(
    when (control) {
      IsolationControl.SCREEN_CAPTURE -> R.string.iso_screen_capture
      IsolationControl.CONTACT_SEARCH -> R.string.iso_contact_search
      IsolationControl.CALLER_ID -> R.string.iso_caller_id
      IsolationControl.BLUETOOTH_CONTACTS -> R.string.iso_bluetooth
      IsolationControl.CLIPBOARD -> R.string.iso_clipboard
      IsolationControl.PROFILE_LOCK -> R.string.iso_profile_lock
      IsolationControl.SPACE_HOME -> R.string.iso_space_home
      IsolationControl.UNKNOWN_SOURCES_INSTALLS -> R.string.iso_unknown_sources
      IsolationControl.SPACE_TIMEZONE -> R.string.iso_timezone
      IsolationControl.FULL_DISABLE -> R.string.iso_full_disable
      IsolationControl.SUSPEND_PERSONAL_APPS -> R.string.iso_suspend_personal
      IsolationControl.SPACE_LOCALE -> R.string.iso_locale
    },
  )

@Composable
private fun controlDescription(control: IsolationControl): String =
  stringResource(
    when (control) {
      IsolationControl.SCREEN_CAPTURE -> R.string.iso_screen_capture_body
      IsolationControl.CONTACT_SEARCH -> R.string.iso_contact_search_body
      IsolationControl.CALLER_ID -> R.string.iso_caller_id_body
      IsolationControl.BLUETOOTH_CONTACTS -> R.string.iso_bluetooth_body
      IsolationControl.CLIPBOARD -> R.string.iso_clipboard_body
      IsolationControl.PROFILE_LOCK -> R.string.iso_profile_lock_body
      IsolationControl.SPACE_HOME -> R.string.iso_space_home_body
      IsolationControl.UNKNOWN_SOURCES_INSTALLS -> R.string.iso_unknown_sources_body
      IsolationControl.SPACE_TIMEZONE -> R.string.iso_timezone_body
      IsolationControl.FULL_DISABLE -> R.string.iso_full_disable_body
      IsolationControl.SUSPEND_PERSONAL_APPS -> R.string.iso_suspend_personal_body
      IsolationControl.SPACE_LOCALE -> R.string.iso_locale_body
    },
  )

@Composable
private fun supportLabel(state: IsolationSupport): String =
  stringResource(
    when (state) {
      IsolationSupport.AVAILABLE -> R.string.support_available
      IsolationSupport.NEEDS_ANDROID_9 -> R.string.support_needs_9
      IsolationSupport.NEEDS_ANDROID_10 -> R.string.support_needs_10
      IsolationSupport.NEEDS_ANDROID_12 -> R.string.support_needs_12
      IsolationSupport.PROFILE_ONLY -> R.string.support_profile_only
      IsolationSupport.OUT_OF_REACH -> R.string.support_out_of_reach
    },
  )
