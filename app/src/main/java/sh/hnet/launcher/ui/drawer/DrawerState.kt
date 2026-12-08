package sh.hnet.launcher.ui.drawer

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How far the drawer sheet is open, 0 (closed) to 1 (open) (SPEC §6.1, LOGIKA §7.5). A finger moves it directly;
 * on release it goes to open or closed by the velocity, or by the half way when the release is slow. Blur, scale and
 * fade of the home screen behind it all follow this one value.
 */
@Stable
class DrawerState(private val scope: CoroutineScope, private val spec: AnimationSpec<Float>) {
    var progress by mutableFloatStateOf(0f)
        private set

    /** The sheet's travel in px (its height); set by the layout. */
    var travelPx = 1f

    private var animation: Job? = null

    /** Read in composition without recomposing on every frame of the motion: changes only when the sheet appears or goes. */
    val isOpen: Boolean by derivedStateOf { progress > 0f }

    /** A finger moved by [deltaPx] (down is positive). */
    fun dragBy(deltaPx: Float) {
        animation?.cancel()
        progress = (progress - deltaPx / travelPx).coerceIn(0f, 1f)
    }

    /** The finger left with [velocityPx] px/s (down is positive). */
    fun settle(velocityPx: Float, flingPx: Float) {
        val target = when {
            velocityPx < -flingPx -> 1f
            velocityPx > flingPx -> 0f
            else -> if (progress >= 0.5f) 1f else 0f
        }
        animateTo(target, -velocityPx / travelPx)
    }

    fun open() = animateTo(1f, 0f)

    /** Closes with [with], or the drawer's own spring (Predictive Back commits with `defaultSpatial`, SPEC §17). */
    fun close(with: AnimationSpec<Float> = spec) = animateTo(0f, 0f, with)

    /** Closed at once, without motion (Home pressed while another app was in front). */
    fun snapClosed() {
        animation?.cancel()
        progress = 0f
    }

    private fun animateTo(target: Float, velocity: Float, with: AnimationSpec<Float> = spec) {
        animation?.cancel()
        if (progress == target) return
        animation = scope.launch {
            // The spring may pass its target a little; the sheet never goes above the open position or below closed
            animate(progress, target, velocity, with) { value, _ -> progress = value.coerceIn(0f, 1f) }
        }
    }
}
