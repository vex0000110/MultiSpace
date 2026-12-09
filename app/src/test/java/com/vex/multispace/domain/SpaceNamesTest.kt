package com.vex.multispace.domain

import com.vex.multispace.domain.model.SpaceNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpaceNamesTest {

  @Test
  fun `names are trimmed`() {
    assertEquals("Bank", SpaceNames.normalize("  Bank  "))
  }

  @Test
  fun `control characters become spaces`() {
    assertEquals("a b", SpaceNames.normalize("a\nb"))
    assertEquals("a b", SpaceNames.normalize("a\tb"))
    assertEquals("a b", SpaceNames.normalize("a\rb"))
  }

  @Test
  fun `blank and missing names are refused`() {
    assertNull(SpaceNames.normalize(null))
    assertNull(SpaceNames.normalize(""))
    assertNull(SpaceNames.normalize("    "))
    assertNull(SpaceNames.normalize("\n\n"))
  }

  @Test
  fun `length is capped at forty characters`() {
    assertEquals("x".repeat(40), SpaceNames.normalize("x".repeat(40)))
    assertNull(SpaceNames.normalize("x".repeat(41)))
  }

  @Test
  fun `arabic names are kept as they are`() {
    assertEquals("مساحة العمل", SpaceNames.normalize("  مساحة العمل  "))
  }
}
