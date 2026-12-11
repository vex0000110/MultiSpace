package com.vex.multispace.domain

import com.vex.multispace.domain.model.SpaceTilePolicy
import com.vex.multispace.domain.model.SpaceTileState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quick-settings tile is read by the user instead of the app, so a wrong state would tell him
 * his space is running when it is paused, or offer a switch that cannot do anything.
 */
class SpaceTilePolicyTest {
  @Test
  fun androidSevenHasTheTileButNotThePause() {
    // Quiet mode is Android 9. Below it the tile can only say why it cannot help.
    assertEquals(
      SpaceTileState.UNSUPPORTED,
      SpaceTilePolicy.stateOf(hasProfile = true, paused = false, sdkInt = 24),
    )
  }

  @Test
  fun aPhoneWithoutAProfileHasNothingToPause() {
    assertEquals(
      SpaceTileState.NO_PROFILE,
      SpaceTilePolicy.stateOf(hasProfile = false, paused = false, sdkInt = 34),
    )
  }

  @Test
  fun theStateComesFromThePhoneNotFromWhatWasAsked() {
    assertEquals(
      SpaceTileState.PAUSED,
      SpaceTilePolicy.stateOf(hasProfile = true, paused = true, sdkInt = 34),
    )
    assertEquals(
      SpaceTileState.RUNNING,
      SpaceTilePolicy.stateOf(hasProfile = true, paused = false, sdkInt = 34),
    )
  }

  @Test
  fun aTapAsksForTheOppositeOfWhatThePhoneReports() {
    assertEquals(true, SpaceTilePolicy.pausedAfterTap(SpaceTileState.RUNNING))
    assertEquals(false, SpaceTilePolicy.pausedAfterTap(SpaceTileState.PAUSED))
  }

  @Test
  fun aTileThatCannotActAsksForNothing() {
    assertNull(SpaceTilePolicy.pausedAfterTap(SpaceTileState.NO_PROFILE))
    assertNull(SpaceTilePolicy.pausedAfterTap(SpaceTileState.UNSUPPORTED))
    assertFalse(SpaceTilePolicy.isSwitchable(SpaceTileState.NO_PROFILE))
    assertFalse(SpaceTilePolicy.isSwitchable(SpaceTileState.UNSUPPORTED))
    assertTrue(SpaceTilePolicy.isSwitchable(SpaceTileState.RUNNING))
    assertTrue(SpaceTilePolicy.isSwitchable(SpaceTileState.PAUSED))
  }
}
