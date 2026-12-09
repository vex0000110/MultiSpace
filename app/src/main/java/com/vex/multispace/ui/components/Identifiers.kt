package com.vex.multispace.ui.components

/**
 * Package names, component names, permission names and adb commands have no spaces in them, so the
 * line breaker has nowhere to break and splits a word in half ("MultiS / paceAdminReceiver"). A
 * zero-width space after each separator gives it a place to break that still reads correctly.
 */
fun String.breakableIdentifier(): String =
  buildString(length + 8) {
    for (character in this@breakableIdentifier) {
      append(character)
      if (character in BREAK_AFTER) append('\u200B')
    }
  }

private val BREAK_AFTER = charArrayOf('.', '/', ':', '_', '=', ',')
