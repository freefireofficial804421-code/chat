package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme =
  lightColorScheme(
    primary = ElectricBlue,
    onPrimary = PureWhite,
    primaryContainer = ElectricBlueLight,
    onPrimaryContainer = MidnightNavy,
    secondary = OceanBlue,
    onSecondary = PureWhite,
    secondaryContainer = SoftWhite,
    onSecondaryContainer = MidnightNavy,
    tertiary = MidnightNavy,
    onTertiary = PureWhite,
    background = SoftWhite,
    onBackground = MidnightNavy,
    surface = PureWhite,
    onSurface = MidnightNavy,
    surfaceVariant = SoftWhite,
    onSurfaceVariant = SlateGrey,
    outline = DividerGrey,
    outlineVariant = SlateGrey,
    error = ErrorRed,
    onError = PureWhite,
    errorContainer = ErrorSurface,
    onErrorContainer = ErrorRed,
  )

// Prepared dark mode color scheme built from the finalized palette
private val DarkColorScheme =
  darkColorScheme(
    primary = ElectricBlue,
    onPrimary = PureWhite,
    primaryContainer = OceanBlue,
    onPrimaryContainer = PureWhite,
    secondary = OceanBlue,
    onSecondary = PureWhite,
    secondaryContainer = DarkSurface,
    onSecondaryContainer = SoftWhite,
    tertiary = SoftWhite,
    onTertiary = MidnightNavy,
    background = DarkBackground,
    onBackground = PureWhite,
    surface = MidnightNavy,
    onSurface = PureWhite,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = SlateGrey,
    outline = OceanBlue,
    outlineVariant = SlateGrey,
    error = ErrorRed,
    onError = PureWhite,
    errorContainer = DarkSurface,
    onErrorContainer = ErrorSurface,
  )

@Composable
fun WOWOChatTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = WOWOChatTypography,
    shapes = WOWOChatShapes,
    content = content,
  )
}
