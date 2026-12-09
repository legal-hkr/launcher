package sh.hnet.launcher.ui.drawer

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val THUMB_HEIGHT = 48.dp
private val THUMB_WIDTH = 4.dp
private val TOUCH_WIDTH = 48.dp
private val BUBBLE_SIZE = 72.dp

/** A letter of the drawer and the grid index of its first item. */
class LetterStart(val letter: String, val index: Int)

/**
 * The drawer's fast scroller (SPEC §6.4), Music's `FastScroller` reworked: the thumb follows the finger, but the
 * list moves only between the letters that occur, to each letter's first item, with a light haptic tick per letter.
 * [onLetter] gets the letter under the finger while dragging and null when the finger leaves; the drawer grows that
 * letter's first icon. Shown while the list scrolls and 1.5 s after; hidden from the screen reader, which pages.
 */
@Composable
fun LetterScroller(state: LazyGridState, letters: List<LetterStart>, itemCount: Int, onLetter: (String?) -> Unit, modifier: Modifier = Modifier) {
    if (letters.size < 2) return
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var current by remember { mutableStateOf<String?>(null) }
    var scrolledTo by remember { mutableIntStateOf(-1) }
    var shown by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) shown = true else { delay(1500); shown = false }
    }
    val lettersNow by rememberUpdatedState(letters)
    // The gesture outlives a switch of the list (Personal / Work hand it another grid): it always reads the one shown
    val stateNow by rememberUpdatedState(state)
    val countNow by rememberUpdatedState(itemCount)
    val onLetterNow by rememberUpdatedState(onLetter)

    BoxWithConstraints(modifier.fillMaxHeight().clearAndSetSemantics {}) {
        val trackPx = with(LocalDensity.current) { (maxHeight - THUMB_HEIGHT).toPx() }.coerceAtLeast(1f)
        val trackNow by rememberUpdatedState(trackPx)

        // Read in the layout phase (the thumb's offset) and when a drag starts, never in composition: scrolling recomposes nothing
        fun listFraction(): Float {
            val visible = stateNow.layoutInfo.visibleItemsInfo.size
            return (stateNow.firstVisibleItemIndex.toFloat() / (countNow - visible).coerceAtLeast(1)).coerceIn(0f, 1f)
        }

        // The same mapping as the thumb's position: a fraction is the list's first visible item. At the very top the
        // list goes to its first item (the Recent row above the first letter), the bubble still showing the first letter.
        // The letter under the finger: the track spans every item, so a short list's last letters are reachable too (a
        // list a row or two taller than the screen showed only its first letter); the list goes to the letter's first
        // item as far as it can scroll
        fun targetAt(fraction: Float): Pair<String, Int> {
            val item = (fraction * (countNow - 1).coerceAtLeast(1)).roundToInt()
            val start = lettersNow.lastOrNull { it.index <= item } ?: lettersNow.first()
            return start.letter to if (item == 0) 0 else start.index
        }

        AnimatedVisibility(
            visible = shown || dragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).offset { IntOffset(0, ((if (dragging) dragFraction else listFraction()) * trackNow).roundToInt()) },
        ) {
            Row(Modifier.height(THUMB_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                val letter = current
                if (dragging && letter != null) {
                    // Three round corners and one toward the thumb
                    Box(
                        Modifier
                            .requiredSize(BUBBLE_SIZE)
                            .clip(RoundedCornerShape(topStart = BUBBLE_SIZE / 2, topEnd = BUBBLE_SIZE / 2, bottomEnd = 8.dp, bottomStart = BUBBLE_SIZE / 2))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(letter, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center, maxLines = 1)
                    }
                    Spacer(Modifier.width(16.dp))
                }
                Box(
                    Modifier
                        .size(TOUCH_WIDTH, THUMB_HEIGHT)
                        .pointerInput(Unit) {
                            // Cancelled mid-drag (the node gone, a configuration change): the bubble goes too
                            try {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    // From where the thumb stands; the list counts as at that place's letter, so a small
                                    // move scrolls nothing until the letter changes
                                    dragFraction = listFraction()
                                    scrolledTo = targetAt(dragFraction).second
                                    dragging = true
                                },
                                onDragEnd = {
                                    dragging = false
                                    current = null
                                    onLetterNow(null)
                                },
                                onDragCancel = {
                                    dragging = false
                                    current = null
                                    onLetterNow(null)
                                },
                            ) { change, amount ->
                                change.consume()
                                dragFraction = (dragFraction + amount / trackNow).coerceIn(0f, 1f)
                                val (letter, index) = targetAt(dragFraction)
                                if (letter != current) {
                                    current = letter
                                    view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
                                    onLetterNow(letter)
                                }
                                if (index != scrolledTo) {
                                    scrolledTo = index
                                    scope.launch { stateNow.scrollToItem(index) }
                                }
                            }
                            } finally {
                                if (dragging) {
                                    dragging = false
                                    current = null
                                    onLetterNow(null)
                                }
                            }
                        },
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                            .size(THUMB_WIDTH, THUMB_HEIGHT)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}
