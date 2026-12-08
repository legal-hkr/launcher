package sh.hnet.launcher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The menus open on the home screen, so that Home closes them first (LOGIKA §15) – each menu keeps its own state,
 * this only counts them and tells them all to close.
 */
@Stable
class OpenMenus {
    var open by mutableIntStateOf(0)
        internal set
    internal var dismissals by mutableIntStateOf(0)

    fun dismissAll() {
        dismissals++
    }
}

val LocalOpenMenus = staticCompositionLocalOf { OpenMenus() }

/** A menu's open state that [OpenMenus] counts and can close. */
@Composable
fun rememberMenuState(): MutableState<Boolean> {
    val menus = LocalOpenMenus.current
    val state = remember { mutableStateOf(false) }
    val open = state.value
    DisposableEffect(open, menus) {
        if (open) menus.open++
        onDispose { if (open) menus.open-- }
    }
    LaunchedEffect(menus.dismissals) { state.value = false }
    return state
}
