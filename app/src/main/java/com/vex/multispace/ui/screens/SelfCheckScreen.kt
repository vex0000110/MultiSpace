package com.vex.multispace.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.domain.model.SelfCheckId
import com.vex.multispace.domain.model.SelfCheckLine
import com.vex.multispace.domain.model.SelfCheckReport
import com.vex.multispace.domain.model.SelfCheckStatus
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.PrimaryAction
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.SectionTitle

/**
 * The check that runs the app's real operations instead of reading settings. It says what it will
 * do before it does it, shows each step as it lands, and keeps the phone's own failure text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelfCheckScreen(
  lines: List<SelfCheckLine>,
  running: Boolean,
  report: SelfCheckReport?,
  onRun: () -> Unit,
  onShare: (String) -> Unit,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.self_check_title)) },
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
        text = stringResource(R.string.self_check_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SectionTitle(text = stringResource(R.string.self_check_heading_steps))
      lines.forEach { line ->
        StepCard(
          title = stringResource(stepTitle(line.id)),
          body = statusText(line),
        )
      }

      when {
        running -> LoadingBlock(text = stringResource(R.string.self_check_running))
        else -> PrimaryAction(text = stringResource(R.string.self_check_action_run), onClick = onRun)
      }

      if (report != null && !running) {
        SectionTitle(
          text =
            stringResource(
              if (report.failed) R.string.self_check_result_failed else R.string.self_check_result_passed,
            ),
        )
        SecondaryAction(
          text = stringResource(R.string.self_check_action_share),
          onClick = { onShare(reportText(context, lines)) },
        )
      }
    }
  }
}

/**
 * One step and its result as a single screen-reader node, so a step is one swipe and its name is
 * read before its outcome instead of after.
 */
@Composable
private fun StepCard(
  title: String,
  body: String,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .semantics(mergeDescendants = true) {}
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(text = title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun statusText(line: SelfCheckLine): String {
  val status = stringResource(statusLabel(line.status))
  val detail = line.detail
  return if (detail.isNullOrBlank()) status else "$status: $detail"
}

private fun stepTitle(id: SelfCheckId): Int =
  when (id) {
    SelfCheckId.DEVICE_OWNER -> R.string.self_check_step_device_owner
    SelfCheckId.MULTI_USER -> R.string.self_check_step_multi_user
    SelfCheckId.CREATE_SPACE -> R.string.self_check_step_create_space
    SelfCheckId.SPACE_LISTED -> R.string.self_check_step_space_listed
    SelfCheckId.SPACE_COPY -> R.string.self_check_step_space_copy
    SelfCheckId.BRING_APP -> R.string.self_check_step_bring_app
    SelfCheckId.REMOVE_SPACE -> R.string.self_check_step_remove_space
    SelfCheckId.SPACE_GONE -> R.string.self_check_step_space_gone
    SelfCheckId.PROFILE_ANSWER -> R.string.self_check_step_profile_answer
    SelfCheckId.NO_LEFTOVERS -> R.string.self_check_step_no_leftovers
  }

private fun statusLabel(status: SelfCheckStatus): Int =
  when (status) {
    SelfCheckStatus.WAITING -> R.string.self_check_status_waiting
    SelfCheckStatus.PASSED -> R.string.self_check_status_passed
    SelfCheckStatus.FAILED -> R.string.self_check_status_failed
    SelfCheckStatus.SKIPPED -> R.string.self_check_status_skipped
  }

/** The same lines, as text to share, so a failure can leave the phone. */
private fun reportText(
  context: Context,
  lines: List<SelfCheckLine>,
): String =
  lines.joinToString("\n") { line ->
    val title = context.getString(stepTitle(line.id))
    val status = context.getString(statusLabel(line.status))
    val detail = line.detail
    if (detail.isNullOrBlank()) "$status  $title" else "$status  $title  ($detail)"
  }
