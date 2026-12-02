package com.voiceguard.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Tactile press feedback: the element dips slightly while held and springs
 * back on release. Observes pointers on the initial pass so it never
 * interferes with the element's own click handling.
 */
@Composable
fun Modifier.pressBounce(
  enabled: Boolean = true,
  pressedScale: Float = 0.96f
): Modifier {
  var pressed by remember { mutableStateOf(false) }
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled) pressedScale else 1f,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMediumLow
    ),
    label = "pressBounce"
  )
  return this
    .graphicsLayer {
      scaleX = scale
      scaleY = scale
    }
    .pointerInput(enabled) {
      if (!enabled) return@pointerInput
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pressed = true
        waitForUpOrCancellation(pass = PointerEventPass.Initial)
        pressed = false
      }
    }
}
