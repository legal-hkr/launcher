package sh.hnet.launcher.ui.hidden

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.launch
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.ui.components.DialogConfirmButton
import sh.hnet.launcher.ui.components.DialogDismissButton

/**
 * Hiding an app (SPEC §13.2, §13.5), the same from the app's menu and from Settings: the current default phone or
 * SMS app asks first (the family's confirmation, not destructive); then it is hidden at once and [snackbars] says so
 * with Undo. What it returns hides an app; the dialog lives where it was remembered.
 */
@Composable
fun rememberHideApp(snackbars: SnackbarHostState): (AppEntry) -> Unit {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val hiddenText = stringResource(R.string.msg_hidden)
    val undoLabel = stringResource(R.string.button_undo)
    // The app asked about, and whether it is the phone app (else the SMS one)
    var confirming by remember { mutableStateOf<Pair<AppEntry, Boolean>?>(null) }
    fun hideNow(entry: AppEntry) {
        val packageName = entry.key.packageName
        val profile = entry.key.profile
        val change = app.home.hide(packageName, profile) ?: return
        scope.launch {
            snackbars.currentSnackbarData?.dismiss()
            var undone = false
            try {
                if (snackbars.showSnackbar(hiddenText.format(entry.label), actionLabel = undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                    undone = true
                    app.home.undoHide(change, packageName, profile)
                }
            } finally {
                if (!undone) app.home.forgetHide(change)
            }
        }
    }
    confirming?.let { (entry, phone) ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            icon = { Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null) },
            title = {
                val title = stringResource(R.string.title_hide_default)
                Text(
                    buildAnnotatedString {
                        val at = title.indexOf("%1\$s")
                        if (at < 0) {
                            append(title)
                        } else {
                            append(title.substring(0, at))
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(entry.label) }
                            append(title.substring(at + 4))
                        }
                    },
                )
            },
            text = { Text(stringResource(if (phone) R.string.desc_hide_default_phone else R.string.desc_hide_default_sms)) },
            dismissButton = { DialogDismissButton(onClick = { confirming = null }) { Text(stringResource(R.string.button_cancel)) } },
            confirmButton = {
                DialogConfirmButton(onClick = {
                    confirming = null
                    hideNow(entry)
                }) { Text(stringResource(R.string.button_hide)) }
            },
        )
    }
    val hide by rememberUpdatedState<(AppEntry) -> Unit> { entry ->
        scope.launch {
            val defaults = app.apps.defaultApps()
            val main = entry.key.profile == Profile.MAIN
            val phone = main && entry.key.packageName == defaults.phone
            val sms = main && entry.key.packageName == defaults.sms
            if (phone || sms) confirming = entry to phone else hideNow(entry)
        }
    }
    return { entry -> hide(entry) }
}
