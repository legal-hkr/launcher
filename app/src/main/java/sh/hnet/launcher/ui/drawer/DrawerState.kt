package sh.hnet.launcher.ui.drawer

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the sheet shows (SPEC §9.2–9.3): the drawer (opened by a swipe), or the empty search sheet (from the home field). */
enum class SheetMode { DRAWER, SEARCH }

/**
 * How far the drawer sheet is open, 0 (closed) to 1 (open) (SPEC §6.1, LOGIKA §7.5). A finger moves it directly;
 * on release it goes to open or closed by the velocity, or by the half way when the release is slow. Blur, scale and
 * fade of the home screen behind it all follow this one value.
 */
@Stable
class DrawerState(
    private val scope: CoroutineScope,
    private val spec: AnimationSpec<Float>,
    private val onClosing: () -> Unit,
    private val onReset: () -> Unit,
) {
    var progress by mutableFloatStateOf(0f)
        private set

    /** The sheet's travel in px (its height); set by the layout. */
    var travelPx = 1f

    private var animation: Job? = null

    /** Moving toward closed: opening again now starts a fresh sheet, not the one on its way out. */
    private var closing = false

    /** The sheet's content; set when it opens, back to the drawer once it is closed. */
    var mode by mutableStateOf(SheetMode.DRAWER)

    /** Grows each time the sheet opens from closed (or while closing): what is kept per opening starts again. */
    var openings by mutableIntStateOf(0)
        private set

    /** Grows each time the search field should take the focus and show the keyboard. */
    var focusRequests by mutableIntStateOf(0)
        private set

    /** Read in composition without recomposing on every frame of the motion: changes only when the sheet appears or goes. */
    val isOpen: Boolean by derivedStateOf { progress > 0f }

    /** A finger moved by [deltaPx] (down is positive). */
    fun dragBy(deltaPx: Float) {
        animation?.cancel()
        closing = false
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

    /** Opens the drawer (a tap where the sheet would come from). */
    fun open() {
        if (!isOpen || closing) openings++
        freshIfClosing()
        if (!isOpen) mode = SheetMode.DRAWER
        animateTo(1f, 0f)
    }

    /** Opens the search sheet with the keyboard (the home field, a swipe down). */
    fun openSearch() {
        if (!isOpen || closing) openings++
        freshIfClosing()
        mode = SheetMode.SEARCH
        focusRequests++
        animateTo(1f, 0f)
    }

    /** A drag from the home screen begins: a closed sheet opens as the drawer. */
    fun startDrag() {
        if (!isOpen || closing) openings++
        if (closing) {
            freshIfClosing()
            mode = SheetMode.DRAWER
        } else if (!isOpen) {
            mode = SheetMode.DRAWER
        }
    }

    private fun freshIfClosing() {
        if (closing) {
            closing = false
            onReset()
        }
    }

    /** Closes with [with], or the drawer's own spring (Predictive Back commits with `defaultSpatial`, SPEC §17). */
    fun close(with: AnimationSpec<Float> = spec) = animateTo(0f, 0f, with)

    /** Closed at once, without motion (Home pressed while another app was in front). */
    fun snapClosed() {
        animation?.cancel()
        closing = false
        onClosing()
        progress = 0f
    }

    private fun animateTo(target: Float, velocity: Float, with: AnimationSpec<Float> = spec) {
        animation?.cancel()
        closing = target == 0f
        // The keyboard goes as soon as the sheet starts to leave (also when a finger already brought it down)
        if (target == 0f) onClosing()
        if (progress == target) return
        animation = scope.launch {
            // The spring may pass its target a little; the sheet never goes above the open position or below closed
            animate(progress, target, velocity, with) { value, _ -> progress = value.coerceIn(0f, 1f) }
        }
    }
}
