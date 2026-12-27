package studio.rollport.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

internal val panelEnter: EnterTransition =
    expandVertically(tween(245), expandFrom = Alignment.Top) + fadeIn(tween(170, 55))
internal val panelExit: ExitTransition =
    shrinkVertically(tween(185), shrinkTowards = Alignment.Top) + fadeOut(tween(110))
internal val checkEnter = scaleIn(spring(dampingRatio = 0.63f, stiffness = 520f), initialScale = 0.48f) +
    fadeIn(tween(120))
internal val checkExit = scaleOut(tween(120), targetScale = 0.65f) + fadeOut(tween(100))

@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource): Modifier {
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (down) 0.947f else 1f,
        animationSpec = if (down) tween(75) else spring(0.62f, 550f),
        label = "press"
    )
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}
