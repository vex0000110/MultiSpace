package com.vex.multispace.ui.screens

/** Everything the setup screen can ask for, grouped so the signature stays readable. */
data class SetupActions(
  val onApkUrlChange: (String) -> Unit,
  val onRefresh: () -> Unit,
  val onDismissError: () -> Unit,
  val onOpenPermissions: () -> Unit,
  val onOpenLogs: () -> Unit,
  val onOpenSelfCheck: () -> Unit,
  val onBack: () -> Unit,
)
