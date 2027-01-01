package studio.rollport.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

internal val LocalReduceMotion = compositionLocalOf { false }

private fun readReduceMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
}.getOrDefault(false)

/** 监听系统“移除动画 / 动画时长缩放为 0”设置，静止时零轮询。 */
@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(readReduceMotion(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readReduceMotion(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
        }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    return reduced
}

internal val panelEnter: EnterTransition =
    expandVertically(tween(245), expandFrom = Alignment.Top) + fadeIn(tween(170, 55))
internal val panelExit: ExitTransition =
    shrinkVertically(tween(185), shrinkTowards = Alignment.Top) + fadeOut(tween(110))
internal val checkEnter = scaleIn(spring(dampingRatio = 0.63f, stiffness = 520f), initialScale = 0.48f) +
    fadeIn(tween(120))
internal val checkExit = scaleOut(tween(120), targetScale = 0.65f) + fadeOut(tween(100))
internal val SmoothEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource): Modifier {
    if (LocalReduceMotion.current) return this
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (down) 0.965f else 1f,
        animationSpec = if (down) tween(65, easing = SmoothEasing) else spring(dampingRatio = 1f, stiffness = 750f),
        label = "press"
    )
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}
