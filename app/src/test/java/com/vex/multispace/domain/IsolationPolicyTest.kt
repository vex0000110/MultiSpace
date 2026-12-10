package com.vex.multispace.domain

import com.vex.multispace.domain.model.CrossProfileAccess
import com.vex.multispace.domain.model.CrossProfileAccessPolicy
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.IsolationPolicy
import com.vex.multispace.domain.model.IsolationSupport
import com.vex.multispace.domain.model.SpaceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The isolation matrix, checked as pure data so every claim in the UI has a test behind it. */
class IsolationPolicyTest {
  private fun support(
    control: IsolationControl,
    type: SpaceType = SpaceType.MANAGED_PROFILE,
    sdk: Int = 35,
    deviceOwner: Boolean = false,
  ) = IsolationPolicy.support(control, type, sdk, deviceOwner)

  @Test
  fun `profile owner controls are available in a managed profile`() {
    val profileControls =
      listOf(
        IsolationControl.SCREEN_CAPTURE,
        IsolationControl.CONTACT_SEARCH,
        IsolationControl.CALLER_ID,
        IsolationControl.BLUETOOTH_CONTACTS,
        IsolationControl.SPACE_HOME,
        IsolationControl.UNKNOWN_SOURCES_INSTALLS,
        IsolationControl.PROFILE_LOCK,
      )
    for (control in profileControls) {
      assertEquals(control.name, IsolationSupport.AVAILABLE, support(control))
    }
  }

  @Test
  fun `a profile owner can never harden a secondary user`() {
    val profileOnly =
      listOf(
        IsolationControl.SCREEN_CAPTURE,
        IsolationControl.CONTACT_SEARCH,
        IsolationControl.CALLER_ID,
        IsolationControl.BLUETOOTH_CONTACTS,
        IsolationControl.SPACE_HOME,
        IsolationControl.UNKNOWN_SOURCES_INSTALLS,
        IsolationControl.PROFILE_LOCK,
        IsolationControl.SPACE_TIMEZONE,
      )
    for (control in profileOnly) {
      assertEquals(
        control.name,
        IsolationSupport.PROFILE_ONLY,
        support(control, type = SpaceType.EXTRA_USER),
      )
    }
  }

  @Test
  fun `clipboard, full disable and per space locale are out of reach everywhere`() {
    for (control in listOf(
      IsolationControl.CLIPBOARD,
      IsolationControl.FULL_DISABLE,
      IsolationControl.SPACE_LOCALE,
    )) {
      for (type in SpaceType.entries) {
        assertEquals(control.name, IsolationSupport.OUT_OF_REACH, support(control, type = type))
      }
      assertEquals(
        control.name,
        IsolationSupport.OUT_OF_REACH,
        support(control, sdk = 35, deviceOwner = true),
      )
    }
  }

  @Test
  fun `suspending personal apps needs the device owner`() {
    assertEquals(
      IsolationSupport.OUT_OF_REACH,
      support(IsolationControl.SUSPEND_PERSONAL_APPS, deviceOwner = false),
    )
    assertEquals(
      IsolationSupport.AVAILABLE,
      support(IsolationControl.SUSPEND_PERSONAL_APPS, deviceOwner = true),
    )
  }

  @Test
  fun `suspending personal apps is a parent user action, so it ignores the space type`() {
    for (type in SpaceType.entries) {
      assertEquals(
        type.name,
        IsolationSupport.AVAILABLE,
        support(IsolationControl.SUSPEND_PERSONAL_APPS, type = type, deviceOwner = true),
      )
    }
  }

  @Test
  fun `space time zone needs android 9`() {
    assertEquals(
      IsolationSupport.AVAILABLE,
      support(IsolationControl.SPACE_TIMEZONE, sdk = 28),
    )
    assertEquals(
      IsolationSupport.NEEDS_ANDROID_9,
      support(IsolationControl.SPACE_TIMEZONE, sdk = 27),
    )
  }

  @Test
  fun `availableFor lists only what this device can really do`() {
    val profileOwner =
      IsolationPolicy.availableFor(
        SpaceType.MANAGED_PROFILE,
        sdkInt = 27,
        isDeviceOwner = false,
      )
    assertTrue(profileOwner.contains(IsolationControl.SCREEN_CAPTURE))
    assertTrue(profileOwner.contains(IsolationControl.PROFILE_LOCK))
    assertFalse(profileOwner.contains(IsolationControl.SPACE_TIMEZONE))
    assertFalse(profileOwner.contains(IsolationControl.SUSPEND_PERSONAL_APPS))
    assertFalse(profileOwner.contains(IsolationControl.CLIPBOARD))
    assertFalse(profileOwner.contains(IsolationControl.FULL_DISABLE))
    assertFalse(profileOwner.contains(IsolationControl.SPACE_LOCALE))

    val deviceOwner =
      IsolationPolicy.availableFor(
        SpaceType.MANAGED_PROFILE,
        sdkInt = 35,
        isDeviceOwner = true,
      )
    assertTrue(deviceOwner.contains(IsolationControl.SUSPEND_PERSONAL_APPS))
    assertTrue(deviceOwner.contains(IsolationControl.SPACE_TIMEZONE))

    val secondary =
      IsolationPolicy.availableFor(
        SpaceType.EXTRA_USER,
        sdkInt = 35,
        isDeviceOwner = true,
      )
    assertTrue(secondary.none { it == IsolationControl.SCREEN_CAPTURE })
  }

  @Test
  fun `below 14 a cross-profile switch is still the boolean flag`() {
    for (sdk in listOf(24, 28, 33)) {
      assertEquals(
        CrossProfileAccess.LEGACY_FLAG,
        CrossProfileAccessPolicy.mode(enabled = true, sdkInt = sdk),
      )
      assertEquals(
        CrossProfileAccess.LEGACY_FLAG,
        CrossProfileAccessPolicy.mode(enabled = false, sdkInt = sdk),
      )
    }
  }

  @Test
  fun `from 14 isolation is an allowlist that names no package`() {
    for (sdk in listOf(34, 35, 36)) {
      assertEquals(
        CrossProfileAccess.PACKAGE_ALLOWLIST,
        CrossProfileAccessPolicy.mode(enabled = true, sdkInt = sdk),
      )
      assertEquals(
        CrossProfileAccess.PACKAGE_BLOCKLIST,
        CrossProfileAccessPolicy.mode(enabled = false, sdkInt = sdk),
      )
    }
  }
}
