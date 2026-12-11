package com.vex.multispace.data

import com.vex.multispace.domain.model.SpaceApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A launcher keeps only a handful of dynamic shortcuts and drops the rest without saying so, so
 * which apps get one, and in what order, is a decision worth pinning down.
 */
class SpaceShortcutsTest {
  private fun app(
    packageName: String,
    label: String,
  ) = SpaceApp(packageName = packageName, label = label, isSystemApp = false)

  @Test
  fun theShortcutsAreTheAppsByNameAndNoMoreThanTheLauncherKeeps() {
    val apps =
      listOf(
        app("com.example.zebra", "Zebra"),
        app("com.example.calendar", "Calendar"),
        app("com.example.mail", "Mail"),
        app("com.example.bank", "Bank"),
      )

    val chosen = SpaceShortcuts.choose(apps, max = 2)

    assertEquals(listOf("Bank", "Calendar"), chosen.map { it.label })
  }

  @Test
  fun aLauncherThatKeepsNoneGetsNone() {
    val apps = listOf(app("com.example.mail", "Mail"))
    assertTrue(SpaceShortcuts.choose(apps, max = 0).isEmpty())
    assertTrue(SpaceShortcuts.choose(apps, max = -1).isEmpty())
  }

  @Test
  fun anEmptySpacePublishesNothing() {
    assertTrue(SpaceShortcuts.choose(emptyList(), max = 5).isEmpty())
  }

  @Test
  fun aShortcutIsIdentifiedByThePackageItOpens() {
    assertEquals("space-app:com.example.mail", SpaceShortcuts.idOf("com.example.mail"))
  }
}
