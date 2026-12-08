package sh.hnet.launcher.ui.settings

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** The home role (SPEC §15.3): shortcuts, pin requests, pausing the work profile and Private Space work only with it. */
object HomeRole {
    /** A request answered this fast had no dialog: the user ticked "Don't ask again" on an earlier one (as Dialer's). */
    const val NO_DIALOG_MS = 1_000L

    fun isHeld(context: Context): Boolean = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

    /** The system's page for the home app, or its Default apps page where that one is missing. */
    fun openHomeSettings(context: Context) {
        for (action in listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // The next one
            }
        }
    }
}

/**
 * Asks for the home role with the system's dialog, as Dialer asks for its role: a request that comes back without a
 * dialog opens the system's home app page instead, where the user picks it. [onResult] when it comes back.
 */
@Composable
fun rememberHomeRoleAsk(onResult: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var askedAt by rememberSaveable { mutableLongStateOf(0L) }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val noDialog = SystemClock.elapsedRealtime() - askedAt < HomeRole.NO_DIALOG_MS
        askedAt = 0L
        if (!HomeRole.isHeld(context) && noDialog) HomeRole.openHomeSettings(context)
        onResult()
    }
    return {
        val roles = context.getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
            askedAt = SystemClock.elapsedRealtime()
            role.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } else {
            HomeRole.openHomeSettings(context)
        }
    }
}
