package sh.hnet.launcher.ui.settings

import sh.hnet.launcher.ui.components.SettingsSwitchRow
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.LocalThemedIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import sh.hnet.launcher.IconShape
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.LocalIconShape
import sh.hnet.launcher.ui.components.SettingsGroupHeader
import sh.hnet.launcher.ui.components.SettingsPage
import sh.hnet.launcher.ui.components.polygon

/** A shape's name in the picker and in the Settings row's summary. */
@Composable
fun shapeName(shape: IconShape): String = stringResource(
    when (shape) {
        IconShape.CIRCLE -> R.string.label_shape_circle
        IconShape.PIXEL_CIRCLE -> R.string.label_shape_pixel_circle
        IconShape.SQUARE -> R.string.label_shape_square
        IconShape.SLANTED -> R.string.label_shape_slanted
    },
)

/**
 * Settings › Icons (SPEC §15.4): the shape, as tiles in a connected row, each the default phone app's icon in that
 * shape with its name, the chosen one on `secondaryContainer`; themed icons, on the home screen only or in the drawer
 * too (owner, 9 Dec 2026), the tiles showing the choice. The notification dots come with stage 6b (SPEC §20).
 */
@Composable
fun IconSettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val chosen = LocalIconShape.current
    val list by app.apps.apps.collectAsStateWithLifecycle()
    // The phone app as the SPEC's sample (the family's Telefon when it is the default), any app without one
    val phone by produceState<String?>(null) { value = app.apps.defaultApps().phone }
    val sample = list.of(Profile.MAIN).let { main -> main.firstOrNull { it.key.packageName == phone } ?: main.firstOrNull() }
    val themedOrNull by app.preferences.themedIcons.collectAsStateWithLifecycle(null)
    val themedInDrawerOrNull by app.preferences.themedIconsInDrawer.collectAsStateWithLifecycle(null)
    SettingsPage(title = stringResource(R.string.title_icons), onBack = onBack) {
        // Shown once read: no switch moving and no tile changing in the first frames
        val themed = themedOrNull ?: return@SettingsPage
        val themedInDrawer = themedInDrawerOrNull ?: return@SettingsPage
        SettingsGroupHeader(stringResource(R.string.title_shape))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconShape.entries.forEachIndexed { index, shape ->
                CompositionLocalProvider(LocalThemedIcons provides themed) {
                    ShapeTile(
                        shape = shape,
                        sample = sample,
                        selected = shape == chosen,
                        first = index == 0,
                        last = index == IconShape.entries.lastIndex,
                        onClick = { scope.launch { app.preferences.setIconShape(shape) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_palette, stringResource(R.string.title_themed_icons), themed, onCheckedChange = { scope.launch { app.preferences.setThemedIcons(it) } }, supporting = stringResource(R.string.desc_themed_icons))
            }
            // The home screen always has them when on; the drawer by choice
            if (themed) {
                row { shapes ->
                    SettingsSwitchRow(shapes, R.drawable.ic_apps, stringResource(R.string.title_themed_icons_drawer), themedInDrawer, onCheckedChange = { scope.launch { app.preferences.setThemedIconsInDrawer(it) } })
                }
            }
        }
    }
}

/** One shape (SPEC §15.4): segmented corners, 20 dp outside and 6 dp between tiles; the icon 48 dp, its name under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeTile(shape: IconShape, sample: AppEntry?, selected: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val outer = 20.dp
    val inner = 6.dp
    val corners = RoundedCornerShape(
        topStart = if (first) outer else inner,
        bottomStart = if (first) outer else inner,
        topEnd = if (last) outer else inner,
        bottomEnd = if (last) outer else inner,
    )
    Column(
        modifier
            .clip(corners)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(LocalIconShape provides shape) {
            if (sample != null) {
                AppIcon(sample, 48.dp)
            } else {
                Box(Modifier.size(48.dp).clip(shape.polygon.toShape()).background(MaterialTheme.colorScheme.primaryContainer))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            shapeName(shape),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
