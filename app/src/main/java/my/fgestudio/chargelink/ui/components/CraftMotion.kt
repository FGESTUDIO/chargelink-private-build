package my.fgestudio.chargelink.ui.components

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Unified tactile motion tokens inspired by Emil Kowalski's design engineering principles
 * (emilkowalski/skills) & Impeccable's craft floor (pbakaus/impeccable):
 * - Exponential ease-out for entrances & dismissals (never sluggish ease-in)
 * - Interruptible critically-damped springs for gesture settle
 * - 0.97 active press scale for immediate tactile response
 * - Automatic OS Reduced Motion compliance
 */
object CraftMotion {
    val EaseOutExpo = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    val EaseOutQuart = CubicBezierEasing(0.25f, 1f, 0.5f, 1f)

    const val DURATION_FAST_MS = 160
    const val DURATION_NORMAL_MS = 240
    const val PRESS_SCALE = 0.97f

    fun <T> enterSpec(reducedMotion: Boolean = false): TweenSpec<T> = tween(
        durationMillis = if (reducedMotion) 1 else DURATION_NORMAL_MS,
        easing = EaseOutExpo,
    )

    fun <T> exitSpec(reducedMotion: Boolean = false): TweenSpec<T> = tween(
        durationMillis = if (reducedMotion) 1 else DURATION_FAST_MS,
        easing = EaseOutQuart,
    )

    fun <T> tactileSpring(reducedMotion: Boolean = false): SpringSpec<T> = if (reducedMotion) {
        spring(dampingRatio = 1f, stiffness = 10_000f)
    } else {
        spring(dampingRatio = 0.78f, stiffness = 460f)
    }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}
