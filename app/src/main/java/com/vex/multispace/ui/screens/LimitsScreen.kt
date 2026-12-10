package com.vex.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vex.multispace.R
import com.vex.multispace.ui.components.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimitsScreen(onBack: () -> Unit) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.limits_title)) },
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
        text = stringResource(R.string.limits_intro),
        style = MaterialTheme.typography.bodyMedium,
      )
      SectionTitle(text = stringResource(R.string.limits_heading_identity))
      Text(stringResource(R.string.limits_identity), style = MaterialTheme.typography.bodyMedium)
      SectionTitle(text = stringResource(R.string.limits_heading_one_at_a_time))
      Text(stringResource(R.string.limits_one_at_a_time), style = MaterialTheme.typography.bodyMedium)
      SectionTitle(text = stringResource(R.string.limits_heading_owner))
      Text(stringResource(R.string.limits_owner), style = MaterialTheme.typography.bodyMedium)
      SectionTitle(text = stringResource(R.string.limits_heading_store))
      Text(stringResource(R.string.limits_store), style = MaterialTheme.typography.bodyMedium)
      SectionTitle(text = stringResource(R.string.limits_heading_private_space))
      Text(stringResource(R.string.limits_private_space), style = MaterialTheme.typography.bodyMedium)
    }
  }
}
