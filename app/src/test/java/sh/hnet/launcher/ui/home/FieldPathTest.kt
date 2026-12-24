package sh.hnet.launcher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** The search field's way up: a sheet travelling 900 px to its top edge at 50, its field's place 30 below it; the home screen's field at 860. */
class FieldPathTest {
    private val from = 860f
    private val open = 80f
    private val travel = 900f
    private val meeting = FieldPath.meeting(from, open, travel)

    /** Where the field is in the window with the sheet at [progress]. */
    private fun field(progress: Float): Float {
        val place = open + (1f - progress) * travel
        return place + FieldPath.shift(from, place)
    }

    @Test
    fun theFieldWaitsForTheSheet() {
        assertEquals(120f / 900f, meeting, 0.0001f)
        for (progress in listOf(0f, 0.05f, 0.1f, meeting)) assertEquals(from, field(progress), 0.01f)
    }

    @Test
    fun thenTheyRiseTogether() {
        // As far as the sheet, to its place in the open sheet
        assertEquals(from - 0.2f * travel, field(meeting + 0.2f), 0.01f)
        assertEquals(open, field(1f), 0.01f)
    }

    @Test
    fun theColorChangesBeforeAndTheTextAfterTheyMeet() {
        assertEquals(0f, FieldPath.covered(meeting, 0f), 0f)
        assertEquals(1f, FieldPath.covered(meeting, meeting), 0f)
        assertEquals(1f, FieldPath.covered(meeting, 1f), 0f)
        assertEquals(0f, FieldPath.rise(meeting, 0f), 0f)
        assertEquals(0f, FieldPath.rise(meeting, meeting), 0f)
        assertEquals(1f, FieldPath.rise(meeting, 1f), 0.0001f)
    }

    @Test
    fun aFieldAlreadyInItsPlaceRisesAtOnce() {
        assertEquals(0f, FieldPath.meeting(from = 980f, open = open, travel = travel), 0f)
        assertEquals(1f, FieldPath.covered(0f, 0f), 0f)
        assertEquals(0.5f, FieldPath.rise(0f, 0.5f), 0f)
    }
}
