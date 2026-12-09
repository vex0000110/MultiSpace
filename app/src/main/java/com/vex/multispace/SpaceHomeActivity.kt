package com.vex.multispace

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.ui.components.ClickableRow
import com.vex.multispace.ui.components.EmptyBlock
import com.vex.multispace.ui.components.SectionTitle
import com.vex.multispace.ui.theme.MultiSpaceTheme

/**
 * Home screen for a space. The profile owner makes this the profile's home, so the space reads as
 * its own phone instead of borrowing the personal launcher.
 */
class SpaceHomeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val launcher = getSystemService(LauncherApps::class.java)
    val apps =
      launcher
        ?.getActivityList(null, Process.myUserHandle())
        ?.map { info ->
          SpaceHomeApp(
            label =
              info.label?.toString()?.ifBlank { info.applicationInfo.packageName }
                ?: info.applicationInfo.packageName,
            componentName = info.componentName.flattenToString(),
          )
        }?.distinctBy { it.componentName }
        ?.sortedBy { it.label.lowercase() }
        .orEmpty()

    setContent {
      MultiSpaceTheme {
        Scaffold { padding ->
          Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SectionTitle(
              text = stringResource(R.string.space_home_title),
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (apps.isEmpty()) {
              EmptyBlock(
                title = stringResource(R.string.space_home_title),
                body = stringResource(R.string.space_home_empty),
              )
            } else {
              LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(apps, key = { it.componentName }) { app ->
                  SpaceHomeRow(app) {
                    runCatching {
                      launcher?.startMainActivity(
                        android.content.ComponentName.unflattenFromString(app.componentName),
                        Process.myUserHandle(),
                        null,
                        null,
                      )
                    }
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
)

@Composable
private fun SpaceHomeRow(
  app: SpaceHomeApp,
  onOpen: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    ClickableRow(onClick = onOpen) {
      Text(
        text = app.label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      )
    }
  }
}
