package sh.hnet.launcher.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates

/**
 * The search field's way up (SPEC §6.1; the owner, 24 Dec 2026): the home screen's field stays where it is while the
 * sheet comes up under it, and once its place in the sheet has reached it, both go on up together – down again the
 * other way round. Kept here: where the home screen's field is with the sheet closed ([from], in the window), and the
 * sheet's field's place in the sheet ([sheet], [inField]). It is the sheet's field that shows, held back by [shift].
 */
class RisingField {
    // State: a new opening's places redraw what depends on them (no frame with the field nowhere)
    var from by mutableFloatStateOf(Float.NaN)
    var sheet by mutableStateOf<LayoutCoordinates?>(null)
    var inField by mutableStateOf<LayoutCoordinates?>(null)

    /** Whether the sheet's field stands where it can take the home screen's field's place now. */
    val ready: Boolean get() = inSheet() != null

    /** How far down the sheet its field's place is; null while there is no field to rise from, or no place yet. */
    private fun inSheet(): Float? {
        if (from.isNaN()) return null
        val sheetNow = sheet?.takeIf { it.isAttached } ?: return null
        val fieldNow = inField?.takeIf { it.isAttached } ?: return null
        return sheetNow.localPositionOf(fieldNow, Offset.Zero).y
    }

    /** What moves the sheet's field, in the sheet, with the sheet's top edge at [sheetTop] in the window and drawn at [scale]. */
    fun shift(sheetTop: Float, scale: Float): Float = inSheet()?.let { FieldPath.shift(from, sheetTop + it * scale) / scale } ?: 0f

    /** How far the sheet has come up under the waiting field at [progress], 0 to 1; [top] is the open sheet's top edge, [travel] its way there. */
    fun covered(top: Float, travel: Float, progress: Float): Float =
        inSheet()?.let { FieldPath.covered(FieldPath.meeting(from, top + it, travel), progress) } ?: 1f

    /** How much of the way the field and the sheet go together is behind them, 0 to 1. */
    fun rise(top: Float, travel: Float, progress: Float): Float =
        inSheet()?.let { FieldPath.rise(FieldPath.meeting(from, top + it, travel), progress) } ?: 1f
}

/** The arithmetic of [RisingField], unit-tested. */
internal object FieldPath {
    /** From its place in the sheet, now at [place], up to the waiting field at [from]; nothing once the place is higher. */
    fun shift(from: Float, place: Float): Float = (from - place).coerceAtMost(0f)

    /** The sheet's progress at which the field's place, at [open] in the open sheet, reaches the field at [from]. */
    fun meeting(from: Float, open: Float, travel: Float): Float = if (travel <= 0f) 0f else (1f - (from - open) / travel).coerceIn(0f, 1f)

    fun covered(meeting: Float, progress: Float): Float = if (meeting <= 0f) 1f else (progress / meeting).coerceIn(0f, 1f)

    fun rise(meeting: Float, progress: Float): Float = if (meeting >= 1f) 0f else ((progress - meeting) / (1f - meeting)).coerceIn(0f, 1f)
}
