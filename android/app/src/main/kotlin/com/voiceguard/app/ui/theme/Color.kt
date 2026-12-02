package com.voiceguard.app.ui.theme

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// VoiceGuard palette: warm paper, ink blue, tangerine, tomato.
// Deliberately flat and print-like — no purple gradients, no glassy gloss.
// ---------------------------------------------------------------------------

val Tomato = Color(0xFFCD3B28)
val TomatoDeep = Color(0xFF8F2214)
val TomatoSoft = Color(0xFFF7D8D0)
val TomatoLight = Color(0xFFFFB4A2)

val InkBlue = Color(0xFF16405C)
val InkBlueDeep = Color(0xFF0C2B40)
val BlueMist = Color(0xFFD8E7F2)
val BlueSky = Color(0xFF9FC5E2)

val Tangerine = Color(0xFFAD5512)
val TangerineBright = Color(0xFFE8892B)
val Apricot = Color(0xFFF9E3C8)
val ApricotDeep = Color(0xFF3B2004)

val Paper = Color(0xFFF8F0E5)
val PaperBright = Color(0xFFFFFBF4)
val PaperShade = Color(0xFFF1E5D5)
val Espresso = Color(0xFF241B16)
val Clay = Color(0xFF5F4C40)

val Night = Color(0xFF151110)
val NightSurface = Color(0xFF1E1815)

// Legacy role aliases kept for compatibility with the previous theme file.
val primaryLight = Tomato
val primaryContainerLight = TomatoSoft
val secondaryLight = InkBlue
val tertiaryLight = Tangerine

val primaryDark = TomatoLight
val primaryContainerDark = Color(0xFF7C2718)
val secondaryDark = BlueSky
val tertiaryDark = Color(0xFFF2B57A)

// Risk semantics tuned to the same palette: ink blue = calm, tangerine = caution, tomato = alarm.
val RiskLowColor = Color(0xFF1B5E8A)
val RiskLowContainer = Color(0xFFDCEBF5)
val RiskMediumColor = Color(0xFFA9520E)
val RiskMediumContainer = Color(0xFFFAE3C8)
val RiskHighColor = Color(0xFFB3271B)
val RiskHighContainer = Color(0xFFF7D8D2)
