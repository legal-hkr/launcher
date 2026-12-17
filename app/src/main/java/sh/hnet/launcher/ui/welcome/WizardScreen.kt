@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui.welcome

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import sh.hnet.launcher.GridChoice
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.SettingsActivity
import sh.hnet.launcher.WIZARD_DONE
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Duplicates
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.AppLogo
import sh.hnet.launcher.ui.components.FORM_PAGE_SNACKBAR_LIFT
import sh.hnet.launcher.ui.components.FormPage
import sh.hnet.launcher.ui.components.LocalIconShape
import sh.hnet.launcher.ui.components.LocalThemedIcons
import sh.hnet.launcher.ui.components.RowIcon
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsGroupHeader
import sh.hnet.launcher.ui.components.SettingsNavigationRow
import sh.hnet.launcher.ui.components.SettingsRadioRow
import sh.hnet.launcher.ui.components.SettingsSwitchRow
import sh.hnet.launcher.ui.components.groupShapes
import sh.hnet.launcher.ui.components.settingsRowColors
import sh.hnet.launcher.ui.home.HomePreview
import sh.hnet.launcher.ui.settings.ChoiceRow
import sh.hnet.launcher.ui.settings.HomeRole
import sh.hnet.launcher.ui.settings.ShapePicker
import sh.hnet.launcher.ui.settings.rememberHomeRoleAsk
import sh.hnet.launcher.ui.settings.rememberPrivateSpaceShown
import sh.hnet.launcher.ui.settings.rememberRestoreAction
import sh.hnet.launcher.widgets.WidgetSetupActivity

/** The wizard's steps; their names are what [sh.hnet.launcher.Preferences.wizard] keeps. */
enum class WizardStep { ACCESS, BACKUP, APPEARANCE, LAYOUT, DUPLICATES, HIDING }

/**
 * The first run (SPEC §18, LOGIKA §20.2) in the family's wizard form (Keyboard's and Messages'): "Step n of N", the
 * app's mark on the first page, a title and its paragraph, the step's content and its button. Access (the home role
 * and notification access as rows, each a check when done or its button; left out when both are done at the start),
 * the backup question (start fresh or restore; a restore leaves out appearance, layout and duplicates), Appearance,
 * the starting layout, the default apps' duplicates (only when there are any) and hiding with private space. Shown by
 * the home screen in its place until Done, on the step it was left on ([D14]); Back goes a step back. [onStep] with
 * null: Done.
 */
@Composable
fun WizardScreen(step: WizardStep, onStep: (WizardStep?) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    val restored by app.preferences.wizardRestored.collectAsStateWithLifecycle(false)
    val access by app.notifications.access.collectAsStateWithLifecycle()
    var home by remember { mutableStateOf(HomeRole.isHeld(context)) }
    LifecycleResumeEffect(Unit) {
        home = HomeRole.isHeld(context)
        app.notifications.refreshAccess()
        onPauseOrDispose {}
    }
    // Both done when the wizard came up: no access step (kept for the wizard's life, so the count doesn't jump)
    val withAccess = rememberSaveable { !(HomeRole.isHeld(context) && app.notifications.access.value) }
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val duplicates by produceState<Duplicates?>(null, appList.loaded) { if (appList.loaded) value = app.apps.duplicates() }
    val hiddenApps = layout?.hidden.orEmpty().map { it.packageName to it.profile }.toSet()
    val proposed = duplicates?.let { found ->
        found.duplicates.filter { (it to Profile.MAIN) !in hiddenApps }.mapNotNull { name -> appList.of(Profile.MAIN).firstOrNull { it.key.packageName == name } }
    }.orEmpty()
    val steps = buildList {
        if (withAccess || step == WizardStep.ACCESS) add(WizardStep.ACCESS)
        add(WizardStep.BACKUP)
        if (!restored) {
            add(WizardStep.APPEARANCE)
            add(WizardStep.LAYOUT)
            if (proposed.isNotEmpty() || step == WizardStep.DUPLICATES) add(WizardStep.DUPLICATES)
        }
        add(WizardStep.HIDING)
    }
    val index = steps.indexOf(step).coerceAtLeast(0)
    val next: () -> Unit = { onStep(steps.getOrElse(index + 1) { WizardStep.HIDING }) }
    BackHandler(enabled = index > 0) { onStep(steps[index - 1]) }
    val label = stringResource(R.string.label_step, index + 1, steps.size)

    Box(Modifier.fillMaxSize()) {
        when (step) {
            WizardStep.ACCESS -> AccessStep(label, home, access, onHomeChanged = { home = HomeRole.isHeld(context) }, onNext = next)
            WizardStep.BACKUP -> {
                var restore by rememberSaveable { mutableStateOf(false) }
                val restoreAction = rememberRestoreAction(snackbars, scope, onRestored = {
                    scope.launch {
                        app.preferences.setWizardRestored()
                        onStep(WizardStep.HIDING)
                    }
                })
                WizardPage(label, stringResource(R.string.title_backup), stringResource(R.string.desc_wizard_backup), stringResource(R.string.button_start), onConfirm = { if (restore) restoreAction.pick() else next() }, logo = !withAccess) {
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SettingsRadioRow(groupShapes(0, 2), stringResource(R.string.title_start_fresh), selected = !restore, onSelect = { restore = false }, supporting = stringResource(R.string.desc_start_fresh))
                        SettingsRadioRow(groupShapes(1, 2), stringResource(R.string.title_restore_backup), selected = restore, onSelect = { restore = true }, supporting = stringResource(R.string.desc_restore_backup_wizard))
                    }
                }
            }
            WizardStep.APPEARANCE -> AppearanceStep(label, onNext = next)
            WizardStep.LAYOUT -> LayoutStep(label, onNext = next)
            WizardStep.DUPLICATES -> DuplicatesStep(label, proposed, duplicates, onNext = next)
            WizardStep.HIDING -> WizardPage(label, stringResource(R.string.title_hiding_private), stringResource(R.string.desc_hiding_private), stringResource(R.string.button_done), onConfirm = { onStep(null) }) {
                val privateShown = rememberPrivateSpaceShown(home)
                SettingsGroup {
                    row { shapes ->
                        SettingsNavigationRow(shapes, R.drawable.ic_visibility_off, stringResource(R.string.title_hidden_apps), stringResource(R.string.desc_hidden_info)) {
                            context.startActivity(SettingsActivity.intent(context, SettingsActivity.PAGE_HIDDEN))
                        }
                    }
                    if (privateShown) {
                        row { shapes ->
                            SettingsNavigationRow(shapes, R.drawable.ic_lock, stringResource(R.string.label_private_space), stringResource(R.string.desc_private_info)) {
                                context.startActivity(SettingsActivity.intent(context, SettingsActivity.PAGE_PRIVATE_SPACE))
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = FORM_PAGE_SNACKBAR_LIFT))
    }
}

/** A step's frame (Keyboard's): the app's mark on the first one, "Step n of N", the title and its paragraph, then the step's own content. */
@Composable
private fun WizardPage(
    step: String,
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    logo: Boolean = false,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    FormPage(title = null, confirmLabel = confirmLabel, onConfirm = onConfirm, contentSpacing = 0.dp, secondaryLabel = secondaryLabel, onSecondary = onSecondary) {
        Spacer(Modifier.height(16.dp))
        if (logo) AppLogo(titleInset = TITLE_INSET)
        Text(step, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = TITLE_INSET))
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = TITLE_INSET, end = TITLE_INSET, top = 4.dp).semantics { heading() })
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = TITLE_INSET, end = TITLE_INSET, top = 12.dp, bottom = 20.dp))
        content()
        Spacer(Modifier.height(16.dp))
    }
}

/** Step 1: what the launcher is, then the home role and notification access, each a check when done or its button. Next is always there. */
@Composable
private fun AccessStep(step: String, home: Boolean, access: Boolean, onHomeChanged: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val askRole = rememberHomeRoleAsk(onHomeChanged)
    WizardPage(step, stringResource(R.string.app_name), stringResource(R.string.desc_welcome), stringResource(R.string.button_next), onNext, logo = true) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SetupRow(0, 2, R.drawable.ic_home, stringResource(R.string.title_default_home), stringResource(R.string.desc_set_home), done = home, action = stringResource(R.string.button_set), onAction = askRole)
            SetupRow(1, 2, R.drawable.ic_notifications, stringResource(R.string.title_dots), stringResource(R.string.desc_dots), done = access, action = stringResource(R.string.button_allow)) {
                // Back here the resume reads the access again and the row turns into a check
                try {
                    context.startActivity(app.notifications.accessIntent())
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(app.notifications.fallbackAccessIntent())
                }
            }
        }
    }
}

/** Appearance (SPEC §18 step 4): the live preview, the grid and the icons' shape, saved at once as in Settings. */
@Composable
private fun AppearanceStep(step: String, onNext: () -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val phone by produceState<String?>(null) { value = app.apps.defaultApps().phone }
    val sample = list.of(Profile.MAIN).let { main -> main.firstOrNull { it.key.packageName == phone } ?: main.firstOrNull() }
    val themed = LocalThemedIcons.current
    WizardPage(step, stringResource(R.string.title_appearance), stringResource(R.string.desc_appearance), stringResource(R.string.button_next), onNext) {
        // The page as it will look, following each choice ([D15])
        HomePreview(layout, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(20.dp))
        val grid = layout?.let { LayoutOps.grid(it) }
        if (grid != null) {
            SettingsGroup {
                row { shapes ->
                    val choices = listOf(GridChoice.MEDIUM to stringResource(R.string.label_grid_medium), GridChoice.SMALL to stringResource(R.string.label_grid_small))
                    ChoiceRow(shapes, stringResource(R.string.title_grid), choices, GridChoice.of(grid.columns, grid.rows)) { app.home.resizeGrid(it.columns, it.rows) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        SettingsGroupHeader(stringResource(R.string.title_shape))
        ShapePicker(sample, themed, LocalIconShape.current) { shape -> scope.launch { app.preferences.setIconShape(shape) } }
    }
}

/**
 * The starting layout (SPEC §18 step 5): the dock of default apps and the first row, under the family's Clock widget
 * when it is there and wanted (the system's permission then); New apps on the home screen; Use this layout or an empty
 * home screen (the dock only).
 */
@Composable
private fun LayoutStep(step: String, onNext: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val clock = remember(list) { app.widgets.providers(list.users.filterKeys { it == Profile.MAIN }).firstOrNull { it.component.packageName == CLOCK_PACKAGE && it.component.className == CLOCK_WIDGET } }
    var withClock by rememberSaveable { mutableStateOf(true) }
    val newApps by app.preferences.newAppsOnHome.collectAsStateWithLifecycle(true)
    var busy by remember { mutableStateOf(false) }
    // The layout Use this layout would make, shown before it is chosen ([D15])
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val grid = layout?.let { LayoutOps.grid(it) }
    val proposed by produceState<Layout?>(null, withClock, clock, grid?.columns, grid?.rows, list) {
        value = app.home.proposedStartingLayout(clock?.takeIf { withClock }, empty = false)
    }
    fun use(empty: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val adding = app.home.useStartingLayout(clock?.takeIf { withClock }, empty)
            if (adding != null && clock != null) {
                val (itemId, appWidgetId, span) = adding
                val (cellWidth, cellHeight) = app.home.cells
                context.startActivity(WidgetSetupActivity.intent(context, itemId, appWidgetId, clock, app.widgets.sizeOptions(span, cellWidth, cellHeight)))
            }
            // The page is leaving: no second tap meanwhile (it would start a second Clock widget)
            onNext()
        }
    }
    WizardPage(
        step, stringResource(R.string.title_starting_layout), stringResource(R.string.desc_starting_layout), stringResource(R.string.button_use_layout), onConfirm = { use(empty = false) },
        secondaryLabel = stringResource(R.string.button_empty_home), onSecondary = { use(empty = true) },
    ) {
        HomePreview(proposed, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(20.dp))
        SettingsGroup {
            if (clock != null) {
                row { shapes ->
                    SettingsSwitchRow(shapes, R.drawable.ic_widgets, stringResource(R.string.title_clock_widget), withClock, onCheckedChange = { withClock = it }, supporting = stringResource(R.string.desc_clock_widget_bind))
                }
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_add_to_home_screen, stringResource(R.string.title_new_apps), newApps, onCheckedChange = { scope.launch { app.preferences.setNewAppsOnHome(it) } })
            }
        }
    }
}

/** The default apps' duplicates (SPEC §13.4, §18 step 6): checked rows, Hide selected or Skip; either answers the drawer's card for these defaults. */
@Composable
private fun DuplicatesStep(step: String, proposed: List<AppEntry>, found: Duplicates?, onNext: () -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    var unchecked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val defaults = found?.replacing.orEmpty().map { name -> app.apps.apps.value.of(Profile.MAIN).firstOrNull { it.key.packageName == name }?.label ?: found?.labels?.get(name) ?: name }
    fun answer(hide: Boolean) {
        val signature = found?.signature
        if (hide) {
            // Never a current default
            val keys = proposed.map { it.key.packageName }.filter { it !in unchecked && it !in found?.defaults.orEmpty() }.distinct().map { it to Profile.MAIN }
            if (keys.isNotEmpty()) app.home.hideAll(keys)?.let(app.home::forgetHide)
        }
        scope.launch {
            // Observed first: the home screen, finding the defaults new, would otherwise clear the answer and ask again
            signature?.let {
                app.preferences.defaultsChanged(it)
                app.preferences.setDuplicatesSeen(it)
            }
            onNext()
        }
    }
    WizardPage(
        step, stringResource(R.string.title_hide_duplicates), stringResource(R.string.desc_hide_duplicates, defaults.joinToString(", ")), stringResource(R.string.button_hide_selected), onConfirm = { answer(hide = true) },
        secondaryLabel = stringResource(R.string.button_skip), onSecondary = { answer(hide = false) },
    ) {
        val apps = proposed.distinctBy { it.key.packageName }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            apps.forEachIndexed { index, entry ->
                val name = entry.key.packageName
                val checked = name !in unchecked
                SegmentedListItem(
                    checked = checked,
                    onCheckedChange = { unchecked = if (it) unchecked - name else unchecked + name },
                    shapes = groupShapes(index, apps.size),
                    colors = settingsRowColors(),
                    leadingContent = { AppIcon(entry, 40.dp) },
                    trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                    supportingContent = { Text(stringResource(R.string.label_system_app)) },
                ) {
                    Text(entry.label)
                }
            }
        }
    }
}

/** A segmented row of the access step: its icon and what it is for, then a check when done, else its button. Keyboard's. */
@Composable
private fun SetupRow(index: Int, count: Int, @DrawableRes icon: Int, title: String, supporting: String, done: Boolean, action: String, onAction: () -> Unit) {
    SegmentedListItem(
        shapes = groupShapes(index, count),
        colors = settingsRowColors(),
        leadingContent = { RowIcon(icon) },
        trailingContent = {
            Crossfade(done, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()) { isDone ->
                if (isDone) {
                    Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                } else {
                    FilledTonalButton(onClick = onAction) { Text(action) }
                }
            }
        },
        supportingContent = { Text(supporting) },
    ) {
        Text(title)
    }
}

/** Start inset of the title and texts, which the logo lines up with. */
private val TITLE_INSET = 8.dp

private const val CLOCK_PACKAGE = "sh.hnet.clock"
private const val CLOCK_WIDGET = "sh.hnet.clock.widget.DigitalClockWidget"

/** Marks the wizard [step] as the one shown, or done. */
internal suspend fun LauncherApplication.wizardAt(step: WizardStep?) = preferences.setWizard(step?.name ?: WIZARD_DONE)
