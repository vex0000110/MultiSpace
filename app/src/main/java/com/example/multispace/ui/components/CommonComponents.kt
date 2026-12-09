package com.example.multispace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    DomainError.ProfilePaused -> stringResource(R.string.setup_paused_body)
    DomainError.PlayStoreUnavailable -> stringResource(R.string.err_play_store_disabled)
    DomainError.SystemAppCannotUninstall -> stringResource(R.string.clones_remove_system_note)
    is DomainError.ActivityLaunchFailed ->
      if (error.isPrimaryProfile) {
        stringResource(R.string.err_primary_launch_failed, "")
      } else {
        stringResource(R.string.err_launch_failed, "")
      }
    is DomainError.InstallFailed -> stringResource(R.string.err_unexpected, error.code)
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
  content: @Composable (T) -> Unit,
) {
  when (state) {
    is UiState.Loading -> StateLoadingView(modifier = modifier)
    is UiState.Empty ->
      StateEmptyView(
        title = emptyTitle,
        body = emptyBody,
        icon = emptyIcon,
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
  inWorkProfile: Boolean,
  dimmed: Boolean,
  packageGateway: AndroidPackageGateway,
  size: Dp = 48.dp,
) {
  val densityDpi = LocalDensity.current.density.times(160f).toInt().coerceAtLeast(160)
  val bitmap: ImageBitmap? =
    remember(packageName, inWorkProfile, densityDpi) {
      packageGateway.loadAppIcon(packageName, inWorkProfile, densityDpi)?.let { drawable ->
        try {
          drawable.toBitmap(width = 128, height = 128).asImageBitmap()
        } catch (_: RuntimeException) {
          null
        }
      }
    }

  val desc =
    if (inWorkProfile) {
      stringResource(R.string.cd_clone_icon, appLabel)
    } else {
      stringResource(R.string.cd_app_icon, appLabel)
    }

  Box(
    modifier =
      Modifier.size(size)
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .alpha(if (dimmed) 0.45f else 1f),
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

@Composable
fun WorkSpaceDiagram(step: Int, modifier: Modifier = Modifier) {
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val surfaceVar = MaterialTheme.colorScheme.surfaceVariant
  val outline = MaterialTheme.colorScheme.outline

  Canvas(modifier = modifier.fillMaxWidth().height(150.dp)) {
    val w = size.width
    val h = size.height
    val cardW = w * 0.34f
    val cardH = h * 0.72f
    val top = (h - cardH) / 2f
    val leftCardX = w * 0.10f
    val rightCardX = w - w * 0.10f - cardW

    // Personal space tile
    drawRoundRect(
      color = surfaceVar,
      topLeft = Offset(leftCardX, top),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(28f, 28f),
    )
    drawRoundRect(
      color = primary.copy(alpha = if (step == 0) 0.9f else 0.45f),
      topLeft = Offset(leftCardX, top),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(28f, 28f),
      style = Stroke(width = 5f),
    )

    // Dashed isolation barrier in the center
    val centerX = w / 2f
    drawLine(
      color = outline,
      start = Offset(centerX, h * 0.12f),
      end = Offset(centerX, h * 0.88f),
      strokeWidth = 4f,
      pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
    )

    // Work space tile
    drawRoundRect(
      color = secondary.copy(alpha = 0.18f),
      topLeft = Offset(rightCardX, top),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(28f, 28f),
    )
    drawRoundRect(
      color = secondary,
      topLeft = Offset(rightCardX, top),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(28f, 28f),
      style = Stroke(width = if (step >= 1) 6f else 4f),
    )

    // Inner dots representing isolated apps
    val dotRadius = 11f
    drawCircle(
      color = primary,
      radius = dotRadius,
      center = Offset(leftCardX + cardW * 0.35f, top + cardH * 0.42f),
    )
    drawCircle(
      color = primary.copy(alpha = 0.6f),
      radius = dotRadius,
      center = Offset(leftCardX + cardW * 0.65f, top + cardH * 0.60f),
    )
    drawCircle(
      color = secondary,
      radius = dotRadius,
      center = Offset(rightCardX + cardW * 0.35f, top + cardH * 0.42f),
    )
    drawCircle(
      color = primary,
      radius = dotRadius,
      center = Offset(rightCardX + cardW * 0.65f, top + cardH * 0.60f),
    )
  }
}
