package com.vex.multispace

import android.content.ComponentName
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.ui.components.ClickableRow
import com.vex.multispace.ui.components.EmptyBlock
import com.vex.multispace.ui.components.ErrorBanner
import com.vex.multispace.ui.components.LoadingBlock
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.components.domainErrorText
import com.vex.multispace.ui.theme.MultiSpaceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Home screen for a space. The profile owner makes this the profile's home, so the space reads as
 * its own phone instead of borrowing the personal launcher.
 */
class SpaceHomeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val launcher = getSystemService(LauncherApps::class.java)

    setContent {
      MultiSpaceTheme {
        // The app list is read from the system, so it is read off the main thread: this screen is
        // a home screen and is on the critical path of every press of the home button.
        var apps by remember { mutableStateOf<List<SpaceHomeApp>?>(null) }
        var failure by remember { mutableStateOf<DomainError?>(null) }
        LaunchedEffect(launcher) {
          apps = withContext(Dispatchers.IO) { loadApps(launcher) }
        }

        Scaffold { padding ->
          Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SectionTitle(
              text = stringResource(R.string.space_home_title),
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val problem = failure
            if (problem != null) {
              ErrorBanner(
                text = domainErrorText(problem),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
              )
            }
            val loaded = apps
            when {
              loaded == null -> LoadingBlock(text = stringResource(R.string.space_home_loading))
              loaded.isEmpty() ->
                EmptyBlock(
                  title = stringResource(R.string.space_home_title),
                  body = stringResource(R.string.space_home_empty),
                )
              else ->
                LazyColumn(
                  contentPadding = PaddingValues(16.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  items(loaded, key = { it.componentName }) { app ->
                    SpaceHomeRow(app) {
                      // A tap that opens nothing is reported, not swallowed.
                      failure = open(launcher, app)
                    }
                  }
                }
            }
            TextButton(
              onClick = {
                startActivity(
                  android.content.Intent(this@SpaceHomeActivity, MainActivity::class.java),
                )
              },
              modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text(stringResource(R.string.space_home_manage)) }
          }
        }
      }
    }
  }
}

private data class SpaceHomeApp(
  val label: String,
  val componentName: String,
  val packageName: String,
)

/** Opens the app, and answers with the reason when it cannot be opened. */
private fun open(
  launcher: LauncherApps?,
  app: SpaceHomeApp,
): DomainError? {
  val component = ComponentName.unflattenFromString(app.componentName)
  if (launcher == null || component == null) return DomainError.LaunchFailed(app.packageName)
  return try {
    launcher.startMainActivity(component, Process.myUserHandle(), null, null)
    null
  } catch (_: RuntimeException) {
    DomainError.LaunchFailed(app.packageName)
  }
}

private fun loadApps(launcher: LauncherApps?): List<SpaceHomeApp> =
  launcher
    ?.getActivityList(null, Process.myUserHandle())
    ?.map { info ->
      val packageName = info.applicationInfo.packageName
      SpaceHomeApp(
        label = info.label?.toString()?.ifBlank { packageName } ?: packageName,
        componentName = info.componentName.flattenToString(),
        packageName = packageName,
      )
    }?.distinctBy { it.componentName }
    ?.sortedBy { it.label.lowercase() }
    .orEmpty()

@Composable
private fun SpaceHomeRow(
  app: SpaceHomeApp,
  onOpen: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    ClickableRow(
      onClick = onOpen,
      onClickLabel = stringResource(R.string.action_open_named, app.label),
    ) {
      Text(
        text = app.label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      )
    }
  }
}
