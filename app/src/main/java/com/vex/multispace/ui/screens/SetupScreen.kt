package com.vex.multispace.ui.screens

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vex.multispace.R
import com.vex.multispace.domain.model.DeviceSetup
import com.vex.multispace.domain.model.DiagnosticsPolicy
import com.vex.multispace.domain.model.DiagnosticsSummary
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.Feature
import com.vex.multispace.domain.model.FeatureStatus
import com.vex.multispace.domain.model.FeatureVerdict
import com.vex.multispace.domain.model.SetupOwner
import com.vex.multispace.tile.SpaceTileService
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.QrCode
import com.vex.multispace.ui.components.SecondaryAction
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.components.breakableIdentifier
import com.vex.multispace.ui.components.domainErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
  setup: DeviceSetup?,
  verdicts: List<FeatureVerdict>,
  adbCommand: String?,
  apkUrl: String,
  qrPayload: String?,
  error: DomainError?,
  actions: SetupActions,
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.setup_title)) },
        navigationIcon = {
          IconButton(onClick = actions.onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        actions = {
          TextButton(onClick = actions.onRefresh) {
            Text(stringResource(R.string.setup_refresh))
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
        text = stringResource(R.string.setup_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (error != null) {
        ErrorBanner(text = domainErrorText(error))
        TextButton(onClick = actions.onDismissError) { Text(stringResource(R.string.action_dismiss)) }
      }

      SecondaryAction(
        text = stringResource(R.string.perms_open),
        onClick = actions.onOpenPermissions,
      )
      SecondaryAction(
        text = stringResource(R.string.log_open),
        onClick = actions.onOpenLogs,
      )
      SecondaryAction(
        text = stringResource(R.string.self_check_title),
        onClick = actions.onOpenSelfCheck,
      )

      if (setup?.hasManagedProfile == true) {
        PauseTileBlock()
      }

      if (setup != null) {
        // The whole picture first: how many capabilities work here, and what the rest are waiting for.
        SummaryBlock(DiagnosticsPolicy.summary(verdicts))
        DeviceFacts(setup)
        OwnerBlock(setup = setup, adbCommand = adbCommand)
        QrBlock(
          setup = setup,
          apkUrl = apkUrl,
          qrPayload = qrPayload,
          onApkUrlChange = actions.onApkUrlChange,
        )
        UserFacts(setup)
        StoreFacts(setup)
        Diagnostics(verdicts)
      }
    }
  }
}

/**
 * The first thing on the screen: what works on this phone right now, and what each remaining
 * capability is waiting for. The per-feature rows further down say the same thing one by one.
 */
@Composable
private fun SummaryBlock(summary: DiagnosticsSummary) {
  SectionTitle(text = stringResource(R.string.setup_summary_title))
  Text(
    text =
      stringResource(
        R.string.setup_summary_line,
        summary.ready,
        summary.total,
        summary.needsDeviceOwner,
        summary.needsAndroidVersion,
        summary.needsManagedProfile,
        summary.blockedByThisPhone,
      ),
    style = MaterialTheme.typography.bodyMedium,
  )
  if (summary.ready == 0) {
    Text(
      text = stringResource(R.string.setup_summary_none),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun DeviceFacts(setup: DeviceSetup) {
  SectionTitle(text = stringResource(R.string.setup_section_device))
  Fact(
    label = stringResource(R.string.setup_android),
    value = stringResource(R.string.setup_android_value, setup.androidRelease, setup.sdkInt),
  )
  Fact(
    label = stringResource(R.string.setup_device),
    value = "${setup.manufacturer} ${setup.model}".trim(),
  )
  Fact(label = stringResource(R.string.setup_package), value = setup.appPackage)
  Fact(label = stringResource(R.string.setup_admin), value = setup.adminComponent)
}

@Composable
private fun OwnerBlock(
  setup: DeviceSetup,
  adbCommand: String?,
) {
  SectionTitle(text = stringResource(R.string.setup_section_owner))
  val text =
    when (setup.owner) {
      SetupOwner.DEVICE_OWNER -> R.string.setup_owner_device
      SetupOwner.PROFILE_OWNER -> R.string.setup_owner_profile
      SetupOwner.NONE -> R.string.setup_owner_none
    }
  Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)

  if (setup.owner == SetupOwner.NONE && adbCommand != null) {
    HorizontalDivider()
    Text(
      text = stringResource(R.string.setup_adb_title),
      style = MaterialTheme.typography.titleSmall,
    )
    Text(
      text = stringResource(R.string.setup_adb_body),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    CopyableValue(text = adbCommand, copyLabel = stringResource(R.string.setup_copy))
  }
}

@Composable
private fun QrBlock(
  setup: DeviceSetup,
  apkUrl: String,
  qrPayload: String?,
  onApkUrlChange: (String) -> Unit,
) {
  SectionTitle(text = stringResource(R.string.setup_qr_title))
  Text(
    text = stringResource(R.string.setup_qr_body),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Text(stringResource(R.string.setup_qr_steps), style = MaterialTheme.typography.bodySmall)
  Fact(
    label = stringResource(R.string.setup_qr_checksum),
    value = setup.signatureChecksum ?: stringResource(R.string.setup_qr_checksum_missing),
  )
  OutlinedTextField(
    value = apkUrl,
    onValueChange = onApkUrlChange,
    label = { Text(stringResource(R.string.setup_qr_url)) },
    singleLine = true,
    modifier = Modifier.fillMaxWidth(),
  )
  if (qrPayload == null) {
    Text(
      text = stringResource(R.string.setup_qr_need_url),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  } else {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      QrCode(
        content = qrPayload,
        description = stringResource(R.string.setup_qr_code_description),
      )
    }
    Text(
      text = stringResource(R.string.setup_qr_payload),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    MonoBlock(text = qrPayload)
  }
}

@Composable
private fun UserFacts(setup: DeviceSetup) {
  SectionTitle(text = stringResource(R.string.setup_section_users))
  Fact(
    label = stringResource(R.string.setup_multiuser),
    value = yesNo(setup.supportsMultipleUsers),
  )
  Fact(
    label = stringResource(R.string.setup_users_now),
    value = setup.userCount?.toString() ?: stringResource(R.string.setup_users_unknown),
  )
  Text(
    text = stringResource(R.string.setup_max_users),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Fact(
    label = stringResource(R.string.setup_provision_profile),
    value = yesNo(setup.provisioningAllowedManagedProfile),
  )
  if (setup.disallowAddUser) {
    Text(
      text = stringResource(R.string.setup_restrict_add_user),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.error,
    )
  }
  if (setup.disallowAddManagedProfile) {
    Text(
      text = stringResource(R.string.setup_restrict_add_profile),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.error,
    )
  }
  if (setup.hasManagedProfile) {
    Fact(
      label = stringResource(R.string.setup_profile_present),
      value =
        if (setup.managedProfilePaused) {
          stringResource(R.string.setup_profile_paused)
        } else {
          stringResource(R.string.setup_profile_running)
        },
    )
  }
}

@Composable
private fun StoreFacts(setup: DeviceSetup) {
  SectionTitle(text = stringResource(R.string.setup_section_store))
  Fact(label = stringResource(R.string.setup_play_store), value = yesNo(setup.playStorePresent))
  Fact(
    label = stringResource(R.string.setup_play_services),
    value = yesNo(setup.playServicesPresent),
  )
}

@Composable
private fun Diagnostics(verdicts: List<FeatureVerdict>) {
  SectionTitle(text = stringResource(R.string.setup_section_features))
  Text(
    text = stringResource(R.string.setup_features_intro),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  for (verdict in verdicts) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = featureLabel(verdict.feature),
        style = MaterialTheme.typography.bodyLarge,
      )
      Text(
        text = statusLabel(verdict),
        style = MaterialTheme.typography.bodySmall,
        color =
          if (verdict.status == FeatureStatus.READY) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
      )
    }
  }
}

@Composable
private fun Fact(
  label: String,
  value: String,
) {
  Row(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(end = 12.dp),
    )
    Text(text = value.breakableIdentifier(), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun CopyableValue(
  text: String,
  copyLabel: String,
) {
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    MonoBlock(text = text)
    TextButton(
      onClick = {
        clipboard.setText(AnnotatedString(text))
        copied = true
      },
    ) {
      Text(if (copied) stringResource(R.string.setup_copied) else copyLabel)
    }
  }
}

@Composable
private fun MonoBlock(text: String) {
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
        .padding(10.dp),
  ) {
    Text(
      text = text.breakableIdentifier(),
      style = MaterialTheme.typography.bodySmall,
      fontFamily = FontFamily.Monospace,
      color = Color.Unspecified,
    )
  }
}

@Composable
private fun yesNo(value: Boolean): String = stringResource(if (value) R.string.setup_yes else R.string.setup_no)

@Composable
private fun featureLabel(feature: Feature): String =
  stringResource(
    when (feature) {
      Feature.MANAGED_PROFILE -> R.string.feature_managed_profile
      Feature.EXTRA_SPACES -> R.string.feature_extra_spaces
      Feature.CLONE_APP -> R.string.feature_clone
      Feature.PLAY_IN_SPACE -> R.string.feature_play
      Feature.QUIET_MODE -> R.string.feature_quiet
      Feature.ISOLATION -> R.string.feature_isolation
    },
  )

@Composable
private fun statusLabel(verdict: FeatureVerdict): String =
  when (verdict.status) {
    FeatureStatus.READY -> stringResource(R.string.status_ready)
    FeatureStatus.NEEDS_DEVICE_OWNER -> stringResource(R.string.status_needs_owner)
    FeatureStatus.NEEDS_ANDROID_VERSION ->
      stringResource(R.string.status_needs_android, verdict.requiredSdk)
    FeatureStatus.NEEDS_MANAGED_PROFILE -> stringResource(R.string.status_needs_profile)
    FeatureStatus.BLOCKED_BY_DEVICE_POLICY -> stringResource(R.string.status_blocked)
    FeatureStatus.NOT_SUPPORTED_BY_DEVICE -> stringResource(R.string.status_unsupported)
  }

/**
 * The pause tile lives in the shade, where nothing tells the user it exists. Android 13 and newer
 * let the app ask the system to add it; older versions can only be told where to find it.
 */
@Composable
private fun PauseTileBlock() {
  SectionTitle(text = stringResource(R.string.tile_add_title))
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
    Text(
      text = stringResource(R.string.tile_add_manual),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  } else {
    PauseTileRequest()
  }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun PauseTileRequest() {
  val context = LocalContext.current
  var result by remember { mutableStateOf<Int?>(null) }
  SecondaryAction(
    text = stringResource(R.string.tile_add),
    onClick = {
      // The tile is added through the status bar manager, which asks the user to confirm; the
      // app only says what the system answered.
      val statusBar = context.getSystemService(StatusBarManager::class.java)
      statusBar?.requestAddTileService(
        ComponentName(context, SpaceTileService::class.java),
        context.getString(R.string.tile_label_running),
        Icon.createWithResource(context, R.drawable.ic_launcher),
        ContextCompat.getMainExecutor(context),
      ) { outcome -> result = outcome }
    },
  )
  val message = result?.let { tileResultText(it) }
  if (message != null) {
    Text(
      text = stringResource(message),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** What the system answered, said the way the user can act on it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun tileResultText(result: Int): Int =
  when (result) {
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.tile_add_done
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.tile_add_already
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED,
    StatusBarManager.TILE_ADD_REQUEST_RESULT_DIALOG_DISMISSED,
    -> R.string.tile_add_not_added
    else -> R.string.tile_add_failed
  }
