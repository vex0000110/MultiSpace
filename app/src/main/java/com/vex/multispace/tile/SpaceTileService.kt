package com.vex.multispace.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vex.multispace.MainActivity
import com.vex.multispace.R
import com.vex.multispace.data.AndroidSpaceGateway
import com.vex.multispace.domain.model.SpaceTilePolicy
import com.vex.multispace.domain.model.SpaceTileState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Pause and resume the space from the quick settings shade, without opening the app.
 *
 * The tile never guesses: it reads the profile state from the phone every time the shade opens and
 * again after a tap, and the pause call itself waits for the state the phone reports. When the
 * phone has nothing to pause, the tile says so and a tap opens the app, where the reason is on
 * screen. Only the personal copy enables this component, and only when it is the device owner.
 */
class SpaceTileService : TileService() {
  /**
   * Not cancelled when the service is destroyed: a tile service is torn down as soon as the shade
   * closes, which is exactly while the pause call is still waiting for the phone to apply quiet
   * mode. Cancelling would leave the user with a tap that did nothing. The work is one bounded
   * call that ends on its own.
   */
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val gateway by lazy { AndroidSpaceGateway(applicationContext) }

  override fun onStartListening() {
    super.onStartListening()
    render(currentState())
  }

  override fun onClick() {
    super.onClick()
    val paused = SpaceTilePolicy.pausedAfterTap(currentState())
    if (paused == null) {
      openApp()
      return
    }
    scope.launch {
      gateway.setManagedProfilePaused(paused)
      render(currentState())
    }
  }

  private fun currentState(): SpaceTileState =
    SpaceTilePolicy.stateOf(
      hasProfile = gateway.isManagedProfilePresent(),
      paused = gateway.isManagedProfilePaused(),
      sdkInt = Build.VERSION.SDK_INT,
    )

  private fun render(state: SpaceTileState) {
    val tile = qsTile ?: return
    tile.state =
      when {
        !SpaceTilePolicy.isSwitchable(state) -> Tile.STATE_UNAVAILABLE
        state == SpaceTileState.PAUSED -> Tile.STATE_INACTIVE
        else -> Tile.STATE_ACTIVE
      }
    tile.label = getString(labelOf(state))
    // A subtitle needs Android 10; below that the label alone has to carry the meaning.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle = getString(subtitleOf(state))
    }
    tile.updateTile()
  }

  // Below Android 14 the only way to open the app from the tile takes an Intent, and lint wants
  // the newer call everywhere; the version branch is what makes the old one correct here.
  @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
  private fun openApp() {
    val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
      startActivityAndCollapse(pending)
    } else {
      startActivityAndCollapse(intent)
    }
  }

  private fun labelOf(state: SpaceTileState): Int =
    when (state) {
      SpaceTileState.RUNNING -> R.string.tile_label_running
      SpaceTileState.PAUSED -> R.string.tile_label_paused
      SpaceTileState.NO_PROFILE -> R.string.tile_label_no_space
      SpaceTileState.UNSUPPORTED -> R.string.tile_label_unsupported
    }

  private fun subtitleOf(state: SpaceTileState): Int =
    when (state) {
      SpaceTileState.RUNNING -> R.string.tile_subtitle_running
      SpaceTileState.PAUSED -> R.string.tile_subtitle_paused
      SpaceTileState.NO_PROFILE -> R.string.tile_subtitle_no_space
      SpaceTileState.UNSUPPORTED -> R.string.tile_subtitle_unsupported
    }
}
