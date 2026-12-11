package com.vex.multispace.ui.screens

import com.vex.multispace.domain.model.SpaceApp

/** Everything the space detail screen can ask for, grouped so the signature stays readable. */
data class SpaceDetailActions(
  val onLoadPrimaryApps: () -> Unit,
  val onCheckGoogle: () -> Unit,
  val onOpenApp: (SpaceApp) -> Unit,
  val onAddApp: (SpaceApp) -> Unit,
  val onCloneApp: (SpaceApp) -> Unit,
  val onOpenIsolation: () -> Unit,
  val onSetUpGoogle: () -> Unit,
  val onOpenGoogleAccount: () -> Unit,
  val onRename: (String) -> Unit,
  val onDelete: () -> Unit,
  val onSwitchTo: () -> Unit,
  val onPauseToggle: (Boolean) -> Unit,
  /** The document the user picked to send into this space, as a uri string. */
  val onSendFile: (String) -> Unit,
  val onBack: () -> Unit,
  val onDismissError: () -> Unit,
)
