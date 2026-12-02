package com.voiceguard.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.voiceguard.app.R
import com.voiceguard.app.ui.theme.BlueSky
import com.voiceguard.app.ui.theme.InkBlue
import com.voiceguard.app.ui.theme.PaperBright
import com.voiceguard.app.ui.theme.TangerineBright
import com.voiceguard.app.ui.theme.Tomato
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Branded launch sequence: the shield mark flips into place in 3D with
 * perspective while signal rings pulse outward, then the overlay dissolves
 * into the app.
 */
@Composable
fun AppOpenAnimation() {
  var visible by remember { mutableStateOf(true) }

  LaunchedEffect(Unit) {
    delay(1200)
    visible = false
  }

  AnimatedVisibility(
    visible = visible,
    exit = fadeOut(animationSpec = tween(230)) +
      scaleOut(targetScale = 1.03f, animationSpec = tween(230))
  ) {
    IntroScene()
  }
}

@Composable
private fun IntroScene() {
  val flip = remember { Animatable(-90f) }
  val scale = remember { Animatable(0.72f) }
  val iconAlpha = remember { Animatable(0f) }
  val ringProgress = remember { Animatable(0f) }
  val textAlpha = remember { Animatable(0f) }
  val textShift = remember { Animatable(28f) }

  LaunchedEffect(Unit) {
    launch { iconAlpha.animateTo(1f, tween(140)) }
    launch {
      scale.animateTo(
        1f,
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessMedium
        )
      )
    }
    launch { ringProgress.animateTo(1f, tween(900, easing = LinearOutSlowInEasing)) }
    launch {
      delay(120)
      launch { textAlpha.animateTo(1f, tween(340)) }
      textShift.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
    }
    flip.animateTo(
      0f,
      spring(
        dampingRatio = 0.68f,
        stiffness = Spring.StiffnessMedium
      )
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(InkBlue),
    contentAlignment = Alignment.Center
  ) {
    Canvas(modifier = Modifier.size(360.dp)) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val base = size.minDimension / 2f
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(Tomato.copy(alpha = 0.24f), Color.Transparent),
          center = center,
          radius = base * 0.92f
        ),
        radius = base * 0.92f,
        center = center
      )
      listOf(Tomato, TangerineBright, BlueSky).forEachIndexed { index, color ->
        val progress = ((ringProgress.value * 1.4f) - index * 0.18f).coerceIn(0f, 1f)
        if (progress > 0f) {
          drawCircle(
            color = color.copy(alpha = (1f - progress) * 0.45f),
            radius = base * (0.28f + progress * 0.72f),
            center = center,
            style = Stroke(width = 2.dp.toPx())
          )
        }
      }
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Image(
        painter = painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = Modifier
          .size(230.dp)
          .graphicsLayer {
            rotationY = flip.value
            cameraDistance = 14f * density
            scaleX = scale.value
            scaleY = scale.value
            alpha = iconAlpha.value
          }
      )
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = "VoiceGuard",
          style = MaterialTheme.typography.headlineLarge,
          color = PaperBright,
          modifier = Modifier.graphicsLayer {
            alpha = textAlpha.value
            translationY = textShift.value * density
          }
        )
        Eyebrow(
          text = "Fraud shield for real calls",
          color = TangerineBright,
          modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
        )
      }
    }
  }
}
