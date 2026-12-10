package com.vex.multispace.domain

import com.vex.multispace.domain.model.SpaceRole
import com.vex.multispace.domain.model.SpaceRolePolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The same APK runs twice on a phone with a space. Getting this wrong would show the personal
 * spaces list inside a space, or offer a space console on the personal side.
 */
class SpaceRolePolicyTest {
  @Test
  fun aProfileOwnerThatIsNotTheDeviceOwnerIsInsideASpace() {
    assertEquals(
      SpaceRole.SPACE,
      SpaceRolePolicy.of(isDeviceOwner = false, isProfileOwner = true),
    )
  }

  @Test
  fun theDeviceOwnerIsThePersonalSide() {
    assertEquals(
      SpaceRole.PERSONAL,
      SpaceRolePolicy.of(isDeviceOwner = true, isProfileOwner = false),
    )
  }

  @Test
  fun aCopyWithNeitherRoleIsThePersonalSide() {
    assertEquals(
      SpaceRole.PERSONAL,
      SpaceRolePolicy.of(isDeviceOwner = false, isProfileOwner = false),
    )
  }

  @Test
  fun aCopyThatReportsBothRolesIsThePersonalSide() {
    // Android only ever has one device owner and it lives on the system user, so this combination
    // should not happen. If it does, the safe reading is the personal side.
    assertEquals(
      SpaceRole.PERSONAL,
      SpaceRolePolicy.of(isDeviceOwner = true, isProfileOwner = true),
    )
  }
}
