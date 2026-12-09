package com.vex.multispace.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors =
  lightColorScheme(
    primary = Color(0xFF2F5BD7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF10245C),
    secondary = Color(0xFF4F5B79),
    surface = Color(0xFFFBFBFF),
    surfaceVariant = Color(0xFFE7E9F2),
    background = Color(0xFFF7F8FC),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
  )

private val DarkColors =
  darkColorScheme(
    primary = Color(0xFFB3C5FF),
    onPrimary = Color(0xFF0B1B49),
    primaryContainer = Color(0xFF223B7A),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFBFC6DC),
    surface = Color(0xFF12141A),
    surfaceVariant = Color(0xFF2A2E3A),
    background = Color(0xFF0E1014),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
  )

@Composable
fun MultiSpaceTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColors else LightColors,
    content = content,
  )
}
