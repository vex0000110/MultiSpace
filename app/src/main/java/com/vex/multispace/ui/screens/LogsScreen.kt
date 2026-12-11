package com.vex.multispace.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vex.multispace.R
import com.vex.multispace.data.DiagnosticLog
import com.vex.multispace.data.LogEntry
import com.vex.multispace.ui.components.breakableIdentifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Reads the log and lets the user copy or clear it. It never changes anything else. */
class LogsViewModel(
  private val log: DiagnosticLog,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
  private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
  val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

  init {
    refresh()
  }

  /** The log file is read on the IO dispatcher; the screen only ever sees the result. */
  fun refresh() {
    viewModelScope.launch(io) {
      _entries.value = log.entries()
    }
  }

  /** Copies what is already on screen instead of reading the file again on the UI thread. */
  fun asText(): String = _entries.value.joinToString("\n") { it.line() }

  fun clear() {
    viewModelScope.launch(io) {
      log.clear()
      _entries.value = log.entries()
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogsScreen(
  entries: List<LogEntry>,
  onRefresh: () -> Unit,
  onClear: () -> Unit,
  onCopy: () -> String,
  onShare: () -> String,
  onBack: () -> Unit,
) {
  val clipboard = LocalClipboardManager.current
  val context = LocalContext.current
  var copied by remember { mutableStateOf(false) }
  var confirmingClear by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.log_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        actions = {
          TextButton(onClick = onRefresh) { Text(stringResource(R.string.log_refresh)) }
        },
      )
    },
  ) { padding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(padding)
          .padding(horizontal = 16.dp),
    ) {
      Text(
        text = stringResource(R.string.log_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
      )
      LogsActionsRow(
        copied = copied,
        onCopy = {
          clipboard.setText(AnnotatedString(onCopy()))
          copied = true
        },
        onClearRequest = { confirmingClear = true },
        onShare = {
          val send =
            Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.log_share_subject))
              putExtra(Intent.EXTRA_TEXT, onShare())
            }
          context.startActivity(Intent.createChooser(send, context.getString(R.string.log_share)))
        },
      )
      LogEntryList(entries)
    }
  }

  if (confirmingClear) {
    AlertDialog(
      onDismissRequest = { confirmingClear = false },
      title = { Text(stringResource(R.string.log_clear_title)) },
      text = { Text(stringResource(R.string.log_clear_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmingClear = false
            onClear()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.log_clear)) }
      },
      dismissButton = {
        TextButton(onClick = { confirmingClear = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

/** Copy, clear and share, laid out so they stay reachable on a narrow screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogsActionsRow(
  copied: Boolean,
  onCopy: () -> Unit,
  onClearRequest: () -> Unit,
  onShare: () -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    TextButton(onClick = onCopy) {
      Text(
        text = if (copied) stringResource(R.string.log_copied) else stringResource(R.string.log_copy),
        // The label is the only sign that the copy happened, so it has to be spoken when it changes.
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
    TextButton(onClick = onClearRequest) { Text(stringResource(R.string.log_clear)) }
    TextButton(onClick = onShare) { Text(stringResource(R.string.log_share)) }
  }
}

/** The log itself, newest first, one wrapped line per entry. */
@Composable
private fun LogEntryList(entries: List<LogEntry>) {
  if (entries.isEmpty()) {
    Text(
      text = stringResource(R.string.log_empty),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 16.dp),
    )
  } else {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
      items(entries) { entry ->
        HorizontalDivider()
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              // Time, tag and message as one node, so an entry is one swipe instead of three.
              .semantics(mergeDescendants = true) {}
              .padding(vertical = 6.dp),
        ) {
          Text(
            text = "${entry.time}  ${entry.tag}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = entry.detail.breakableIdentifier(),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier =
              Modifier
                .fillMaxWidth()
                .background(
                  MaterialTheme.colorScheme.surfaceVariant,
                  RoundedCornerShape(6.dp),
                ).padding(8.dp),
          )
        }
      }
    }
  }
}
