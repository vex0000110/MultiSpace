package com.example.multispace.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.UiState

@Composable
fun domainErrorMessage(error: DomainError): String {
  return when (error) {
    DomainError.BridgeUnreachable -> stringResource(R.string.err_bridge_unreachable)
    DomainError.SecurityDenied -> stringResource(R.string.err_security)
    DomainError.DeviceOwnerRequired -> stringResource(R.string.err_device_owner)
    DomainError.MaxUsersReached -> stringResource(R.string.err_max_users)
    DomainError.ProfilePaused -> stringResource(R.string.err_profile_paused)
    DomainError.ForeignProfileExists -> stringResource(R.string.blocked_foreign_profile)
    DomainError.ProvisioningDisallowed -> stringResource(R.string.blocked_provisioning_disallowed)
    DomainError.PlayStoreUnavailable -> stringResource(R.string.err_play_store)
    DomainError.SystemAppCannotUninstall -> stringResource(R.string.err_system_uninstall)
    DomainError.ActivityLaunchFailed -> stringResource(R.string.err_launch)
    DomainError.UserSwitchFailed -> stringResource(R.string.err_switch)
    is DomainError.InvalidInput -> stringResource(R.string.err_unexpected, error.field)
    is DomainError.Unexpected -> stringResource(R.string.err_unexpected, error.code)
  }
}

@Composable
fun <T> UiStateHost(
  state: UiState<T>,
  emptyTitle: String,
  emptyBody: String,
  emptyIcon: ImageVector = Icons.Outlined.Apps,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  emptyAction: (@Composable () -> Unit)? = null,
  content: @Composable (T) -> Unit,
) {
  when (state) {
    is UiState.Loading -> StateLoadingView(modifier = modifier)
    is UiState.Empty ->
      StateEmptyView(
        title = emptyTitle,
        body = emptyBody,
        icon = emptyIcon,
        action = emptyAction,
        modifier = modifier,
      )
    is UiState.Error ->
      StateErrorView(
        message = domainErrorMessage(state.error),
        onRetry = onRetry,
        modifier = modifier,
      )
    is UiState.Success -> content(state.data)
  }
}

@Composable
fun StateLoadingView(modifier: Modifier = Modifier) {
  Box(
    modifier = modifier.fillMaxSize().padding(24.dp).testTag("state_loading"),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      CircularProgressIndicator()
      Spacer(Modifier.height(16.dp))
      Text(
        text = stringResource(R.string.state_loading),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun StateEmptyView(
  title: String,
  body: String,
  icon: ImageVector = Icons.Outlined.Apps,
  action: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier.fillMaxSize().padding(24.dp).testTag("state_empty"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      tonalElevation = 2.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = body,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        if (action != null) {
          Spacer(Modifier.height(16.dp))
          action()
        }
      }
    }
  }
}

@Composable
fun StateErrorView(
  message: String,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier.fillMaxSize().padding(24.dp).testTag("state_error"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Outlined.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
          text = message,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(
          onClick = onRetry,
          modifier = Modifier.testTag("error_retry_button"),
        ) {
          Text(stringResource(R.string.state_retry))
        }
      }
    }
  }
}

@Composable
fun AppIconView(
  packageName: String,
  appLabel: String,
  inManagedProfile: Boolean,
  packageGateway: AndroidPackageGateway,
  size: Dp = 48.dp,
) {
  val densityDpi = LocalDensity.current.density.times(160f).toInt().coerceAtLeast(160)
  val bitmap: ImageBitmap? =
    remember(packageName, inManagedProfile, densityDpi) {
      packageGateway.loadAppIcon(packageName, inManagedProfile, densityDpi)?.let { drawable ->
        try {
          drawable.toBitmap(width = 128, height = 128).asImageBitmap()
        } catch (_: RuntimeException) {
          null
        }
      }
    }

  val desc =
    if (inManagedProfile) {
      stringResource(R.string.cd_clone_icon, appLabel)
    } else {
      stringResource(R.string.cd_app_icon, appLabel)
    }

  Box(
    modifier =
      Modifier.size(size)
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant),
    contentAlignment = Alignment.Center,
  ) {
    if (bitmap != null) {
      Image(
        bitmap = bitmap,
        contentDescription = desc,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Apps,
        contentDescription = desc,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
      )
    }
  }
}
