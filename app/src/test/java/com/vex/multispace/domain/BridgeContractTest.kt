package com.vex.multispace.domain

import com.vex.multispace.bridge.BridgeContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bridge is the only cross-profile entry point, so its input checks are tested directly. */
class BridgeContractTest {
  @Test
  fun `only known commands parse`() {
    assertEquals(BridgeContract.Command.PING, BridgeContract.parseCommand("PING"))
    assertEquals(BridgeContract.Command.WIPE_PROFILE, BridgeContract.parseCommand("WIPE_PROFILE"))
    assertEquals(BridgeContract.Command.OPEN_APP, BridgeContract.parseCommand("OPEN_APP"))
    assertNull(BridgeContract.parseCommand("ping"))
    assertNull(BridgeContract.parseCommand("DROP_PROFILE"))
    assertNull(BridgeContract.parseCommand(""))
    assertNull(BridgeContract.parseCommand(null))
  }

  @Test
  fun `package names must look like package names`() {
    assertTrue(BridgeContract.isValidPackageName("com.android.vending"))
    assertTrue(BridgeContract.isValidPackageName("a.b"))

    assertFalse(BridgeContract.isValidPackageName("com"))
    assertFalse(BridgeContract.isValidPackageName("com..vending"))
    assertFalse(BridgeContract.isValidPackageName("com.vending "))
    assertFalse(BridgeContract.isValidPackageName("com.vending;reboot"))
    assertFalse(BridgeContract.isValidPackageName("com.vending/../x"))
    assertFalse(BridgeContract.isValidPackageName(""))
    assertFalse(BridgeContract.isValidPackageName(null))
    assertFalse(BridgeContract.isValidPackageName("a." + "b".repeat(300)))
  }

  @Test
  fun `profile names are trimmed capped and flattened`() {
    assertEquals("Bank", BridgeContract.sanitizeName("  Bank  "))
    assertEquals("a b", BridgeContract.sanitizeName("a\nb"))
    assertEquals("a b", BridgeContract.sanitizeName("a\tb"))
    assertNull(BridgeContract.sanitizeName("   "))
    assertNull(BridgeContract.sanitizeName(""))
    assertNull(BridgeContract.sanitizeName(null))
    assertNull(BridgeContract.sanitizeName("x".repeat(41)))
    assertEquals("x".repeat(40), BridgeContract.sanitizeName("x".repeat(40)))
  }
}
