package com.vex.multispace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every string the app shows in English has to exist in Arabic too, plurals included. Without
 * this, a phone set to Arabic falls back to English in the middle of a sentence, which is the
 * sort of thing a person notices and the build does not.
 */
class StringParityTest {
  private val tags = listOf("string", "plurals")

  @Test
  fun `every english string is translated`() {
    for (tag in tags) {
      val english = names("src/main/res/values/strings.xml", tag)
      val arabic = names("src/main/res/values-ar/strings.xml", tag)
      assertTrue("no <$tag> entries were read from the default resources", english.isNotEmpty())
      assertEquals("<$tag> missing from values-ar", emptySet<String>(), english - arabic)
    }
  }

  @Test
  fun `every arabic string is still used`() {
    for (tag in tags) {
      val english = names("src/main/res/values/strings.xml", tag)
      val arabic = names("src/main/res/values-ar/strings.xml", tag)
      assertEquals("<$tag> left behind in values-ar", emptySet<String>(), arabic - english)
    }
  }

  private fun names(
    relativePath: String,
    tag: String,
  ): Set<String> {
    val file = resource(relativePath)
    return Regex("<$tag name=\"([^\"]+)\"")
      .findAll(file.readText())
      .map { it.groupValues[1] }
      .toSet()
  }

  /** Unit tests run from the module directory, but a full build can run them from the root. */
  private fun resource(relativePath: String): File =
    listOf(File(relativePath), File("app/$relativePath")).firstOrNull { it.exists() }
      ?: error("could not find $relativePath under ${File(".").absolutePath}")
}
