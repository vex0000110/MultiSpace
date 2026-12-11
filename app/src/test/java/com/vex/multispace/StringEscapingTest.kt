package com.vex.multispace

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A string resource with an unescaped apostrophe or quote compiles fine in Kotlin and fails only
 * when Android builds the resources, which is a whole CI round later. This catches it here.
 */
class StringEscapingTest {
  private val files =
    listOf(
      "src/main/res/values/strings.xml",
      "src/main/res/values-ar/strings.xml",
    )

  @Test
  fun everyStringIsEscapedTheWayAndroidNeeds() {
    val problems = mutableListOf<String>()
    for (relative in files) {
      val file = resolve(relative)
      assertTrue("could not find $relative from ${File(".").absolutePath}", file.isFile)
      file
        .readLines()
        .forEachIndexed { index, line ->
          val body = stringBody(line) ?: return@forEachIndexed
          if (hasUnescaped(body, '\'')) problems.add("$relative:${index + 1} unescaped apostrophe")
          if (hasUnescaped(body, '"')) problems.add("$relative:${index + 1} unescaped quote")
        }
    }
    assertTrue(problems.joinToString("\n"), problems.isEmpty())
  }

  private fun resolve(relative: String): File {
    val fromModule = File(relative)
    if (fromModule.isFile) return fromModule
    return File("app", relative)
  }

  /** The text between the tags, for a line that is one string element. */
  private fun stringBody(line: String): String? {
    val open = line.indexOf('>')
    val close = line.lastIndexOf("</string>")
    if (open < 0 || close < 0 || close <= open) return null
    return line.substring(open + 1, close)
  }

  /** Whether this character appears without the backslash Android requires in front of it. */
  private fun hasUnescaped(
    text: String,
    character: Char,
  ): Boolean {
    var index = 0
    while (index < text.length) {
      val current = text[index]
      if (current == '\\') {
        index += 2
        continue
      }
      if (current == character) return true
      index += 1
    }
    return false
  }
}
