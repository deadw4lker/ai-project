package com.voiceguard.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = Tomato,
  onPrimary = PaperBright,
  primaryContainer = TomatoSoft,
  onPrimaryContainer = TomatoDeep,
  inversePrimary = TomatoLight,
  secondary = InkBlue,
  onSecondary = PaperBright,
  secondaryContainer = BlueMist,
  onSecondaryContainer = InkBlueDeep,
  tertiary = Tangerine,
  onTertiary = PaperBright,
  tertiaryContainer = Apricot,
  onTertiaryContainer = ApricotDeep,
  background = Paper,
  onBackground = Espresso,
  surface = PaperBright,
  onSurface = Espresso,
  surfaceVariant = PaperShade,
  onSurfaceVariant = Clay,
  surfaceTint = Tomato,
  inverseSurface = Espresso,
  inverseOnSurface = Paper,
  error = Color(0xFFB0261C),
  onError = Color.White,
  errorContainer = Color(0xFFF6DAD5),
  onErrorContainer = Color(0xFF410A05),
  outline = Color(0xFF8A7566),
  outlineVariant = Color(0xFFD8C6B4),
  scrim = Color.Black,
  surfaceBright = Color(0xFFFFFBF4),
  surfaceDim = Color(0xFFE3D4C1),
  surfaceContainer = Color(0xFFF1E4D3),
  surfaceContainerHigh = Color(0xFFEBDCC9),
  surfaceContainerHighest = Color(0xFFE4D3BE),
  surfaceContainerLow = Color(0xFFF6ECDF),
  surfaceContainerLowest = Color(0xFFFFFCF6)
)

private val DarkColorScheme = darkColorScheme(
  primary = TomatoLight,
  onPrimary = Color(0xFF5C150C),
  primaryContainer = Color(0xFF7C2718),
  onPrimaryContainer = Color(0xFFFFDAD2),
  inversePrimary = Tomato,
  secondary = BlueSky,
  onSecondary = Color(0xFF04293D),
  secondaryContainer = Color(0xFF1E4256),
  onSecondaryContainer = BlueMist,
  tertiary = Color(0xFFF2B57A),
  onTertiary = Color(0xFF4C2706),
  tertiaryContainer = Color(0xFF6C3B10),
  onTertiaryContainer = Apricot,
  background = Night,
  onBackground = Color(0xFFF0E4D7),
  surface = NightSurface,
  onSurface = Color(0xFFF0E4D7),
  surfaceVariant = Color(0xFF493B32),
  onSurfaceVariant = Color(0xFFD2BFB0),
  surfaceTint = TomatoLight,
  inverseSurface = Color(0xFFF0E4D7),
  inverseOnSurface = Color(0xFF352A23),
  error = Color(0xFFFFB4A8),
  onError = Color(0xFF690005),
  errorContainer = Color(0xFF93000A),
  onErrorContainer = Color(0xFFFFDAD6),
  outline = Color(0xFF9B8677),
  outlineVariant = Color(0xFF4E4138),
  scrim = Color.Black,
  surfaceBright = Color(0xFF3E342D),
  surfaceDim = Night,
  surfaceContainer = Color(0xFF221C18),
  surfaceContainerHigh = Color(0xFF2C241F),
  surfaceContainerHighest = Color(0xFF372D27),
  surfaceContainerLow = NightSurface,
  surfaceContainerLowest = Color(0xFF110D0B)
)

// Slightly tighter, print-like corners rather than the default pill softness.
private val VoiceGuardShapes = Shapes(
  extraSmall = RoundedCornerShape(4.dp),
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VoiceGuardTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> DarkColorScheme
    else -> LightColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = VoiceGuardShapes,
    content = content
  )
}
