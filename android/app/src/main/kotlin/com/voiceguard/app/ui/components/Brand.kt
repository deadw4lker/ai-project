package com.voiceguard.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voiceguard.app.ui.theme.BlueSky
import com.voiceguard.app.ui.theme.PaperBright
import com.voiceguard.app.ui.theme.TangerineBright
import com.voiceguard.app.ui.theme.Tomato

/** Small caps label used to open sections, editorial-poster style. */
@Composable
fun Eyebrow(
  text: String,
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.tertiary
) {
  Text(
    text = text.uppercase(),
    modifier = modifier,
    style = MaterialTheme.typography.labelSmall,
    color = color,
    fontWeight = FontWeight.Bold,
    letterSpacing = 2.sp
  )
}

/** Rounded tomato tile with the shield mark. */
@Composable
fun BrandMark(
  size: Dp = 40.dp,
  container: Color = Tomato,
  iconTint: Color = PaperBright
) {
  Box(
    modifier = Modifier
      .size(size)
      .background(container, RoundedCornerShape(size * 0.32f)),
    contentAlignment = Alignment.Center
  ) {
    Icon(
      imageVector = Icons.Default.Shield,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(size * 0.55f)
    )
  }
}

/** Concentric "signal rings" motif for the hero card. */
@Composable
fun SignalMotif(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.clipToBounds()) {
    val center = Offset(size.width * 0.85f, size.height * 0.15f)
    val base = size.minDimension
    drawCircle(
      color = TangerineBright.copy(alpha = 0.28f),
      radius = base * 0.5f,
      center = center,
      style = Stroke(width = 1.5.dp.toPx())
    )
    drawCircle(
      color = Tomato.copy(alpha = 0.32f),
      radius = base * 0.34f,
      center = center,
      style = Stroke(width = 1.5.dp.toPx())
    )
    drawCircle(
      color = BlueSky.copy(alpha = 0.28f),
      radius = base * 0.19f,
      center = center,
      style = Stroke(width = 1.5.dp.toPx())
    )
    drawCircle(
      color = Tomato.copy(alpha = 0.6f),
      radius = base * 0.05f,
      center = center
    )
  }
}
