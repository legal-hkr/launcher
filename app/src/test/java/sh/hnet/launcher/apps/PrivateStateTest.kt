package sh.hnet.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivateStateTest {
    @Test
    fun lockedStaysLockedWhateverItsUserSays() {
        // The quiet mode decides: a space locked again keeps its user unlocked for a while (delayed locking)
        assertEquals(PrivateState.LOCKED, privateStateOf(locked = true, ready = true))
        assertEquals(PrivateState.LOCKED, privateStateOf(locked = true, ready = false))
    }

    @Test
    fun unlockingFromTheQuietModeLiftedUntilItsUserIsUnlocked() {
        assertEquals(PrivateState.UNLOCKING, privateStateOf(locked = false, ready = false))
    }

    @Test
    fun unlockedOnceItsUserIsUnlocked() {
        assertEquals(PrivateState.UNLOCKED, privateStateOf(locked = false, ready = true))
    }
}
