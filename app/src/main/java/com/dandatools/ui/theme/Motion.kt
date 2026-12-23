package com.dandatools.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

fun screenTransition(): ContentTransform =
    (fadeIn(tween(320, easing = FastOutSlowInEasing)) + scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = 0.985f))
        .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)) + scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.985f))

@Composable
fun Modifier.springPress(source: MutableInteractionSource, pressedScale: Float = 0.98f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
