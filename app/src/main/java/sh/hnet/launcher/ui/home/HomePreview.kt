package sh.hnet.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import sh.hnet.launcher.GridChoice
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppList
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.FolderItem
import sh.hnet.launcher.layout.Item
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.layout.ShortcutItem
import sh.hnet.launcher.layout.WidgetItem
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.FolderIcon
import sh.hnet.launcher.ui.components.LocalThemedIcons
import sh.hnet.launcher.ui.components.ShortcutIcon
import sh.hnet.launcher.widgets.WidgetProvider

/**
 * The live preview (LOGIKA [D15], SPEC §18 step 4): the first page of [layout], its dock and the search field as the
 * home screen draws them on this screen – sized by the same rules ([homeSizing]) with the settings as they are now –,
 * scaled down to [height]. On the theme's `surfaceContainerHighest` (the wallpaper can't be read) with labels in the
 * theme's colors. Widgets show their previews (a widget's view can be shown in one place only), or a plate. Nothing in
 * it reacts to touch.
 */
@Composable
fun HomePreview(layout: Layout?, modifier: Modifier = Modifier, height: Dp = PREVIEW_HEIGHT) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as LauncherApplication
    val labelsOn by app.preferences.labels.collectAsStateWithLifecycle(true)
    val twoLines by app.preferences.twoLineLabels.collectAsStateWithLifecycle(false)
    val searchField by app.preferences.searchField.collectAsStateWithLifecycle(true)
    val themed by app.preferences.themedIcons.collectAsStateWithLifecycle(false)
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val pinned by app.home.pinned.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val screenWidth = with(density) { window.width.toDp() }
    val screenHeight = with(density) { window.height.toDp() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Not measured yet (the first frame): nothing rather than a square scaled up
    if (window.width <= 0 || window.height <= 0) return
    val grid = layout?.let { LayoutOps.grid(it) }
    val choice = grid?.let { GridChoice.of(it.columns, it.rows) } ?: GridChoice.MEDIUM
    val columns = grid?.columns ?: choice.columns
    val rows = grid?.rows ?: choice.rows
    val labelStyle = labelStyle(MaterialTheme.typography.bodySmall, choice.labelSp)
    val labelHeight = with(density) { labelStyle.lineHeight.toDp() }
    val sizing = homeSizing(screenWidth, screenHeight, top + bottom, labelHeight, columns, rows, choice.iconDp.dp, if (!labelsOn) 0 else if (twoLines) 2 else 1, searchField, layout?.dock?.size ?: 0)
    val providers = remember(appList) { app.widgets.providers(appList.users) }
    val plate = MaterialTheme.colorScheme.surfaceContainerHighest
    val text = MaterialTheme.colorScheme.onSurface

    CompositionLocalProvider(LocalThemedIcons provides themed) {
        Box(
            modifier
                .clearAndSetSemantics {}
                .scaledScreen(screenWidth, screenHeight, height)
                .clip(RoundedCornerShape(SCREEN_CORNER))
                .background(plate),
        ) {
            Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom)) {
                Spacer(Modifier.height(8.dp))
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PAGE_PADDING)) {
                    val cellWidth = maxWidth / columns
                    val cellHeight = maxHeight / rows
                    grid?.pages?.firstOrNull()?.items.orEmpty().forEach { placed ->
                        Box(
                            Modifier
                                .offset(cellWidth * placed.x, cellHeight * placed.y)
                                .size(cellWidth * placed.spanX, cellHeight * placed.spanY),
                            contentAlignment = Alignment.Center,
                        ) {
                            val item = placed.item
                            if (item is WidgetItem) {
                                PreviewWidget(item, providers, appList, cellWidth * placed.spanX, cellHeight * placed.spanY)
                            } else {
                                PreviewCell(item, appList, pinned, sizing, labelStyle, text, cellWidth - 8.dp, plate)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp + 6.dp + 24.dp))
                Box(Modifier.height(sizing.bottomRow).fillMaxWidth().padding(horizontal = PAGE_PADDING), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        layout?.dock.orEmpty().forEach { item ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                PreviewIcon(item, appList, pinned, sizing.icon, plate)
                            }
                        }
                    }
                }
                if (searchField) {
                    Spacer(Modifier.height(24.dp))
                    Row(
                        Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(R.string.hint_search), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** The preview pinned under the top bar of Settings › Home screen and › Icons ([D15]): the layout in use, centered. */
@Composable
fun SettingsPreview() {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as LauncherApplication
    val layout by app.home.layout.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
        HomePreview(layout)
    }
}

/** An icon of the page with its label, standing in its cell as the home screen's do. */
@Composable
private fun PreviewCell(item: Item, apps: AppList, pinned: Map<sh.hnet.launcher.apps.ShortcutKey, sh.hnet.launcher.apps.ShortcutEntry>, sizing: HomeSizing, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color, labelWidth: Dp, plate: androidx.compose.ui.graphics.Color) {
    val label = when (item) {
        is AppItem -> apps.find(item.app)?.label
        is FolderItem -> item.name
        is ShortcutItem -> pinned[item.shortcut]?.shortLabel ?: item.label
        is WidgetItem -> null
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PreviewIcon(item, apps, pinned, sizing.icon, plate)
        if (sizing.lines > 0) {
            Spacer(Modifier.height(LABEL_GAP))
            Text(
                label.orEmpty(),
                modifier = Modifier.width(labelWidth),
                style = style,
                color = color,
                maxLines = sizing.lines,
                minLines = sizing.lines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PreviewIcon(item: Item, apps: AppList, pinned: Map<sh.hnet.launcher.apps.ShortcutKey, sh.hnet.launcher.apps.ShortcutEntry>, size: Dp, plate: androidx.compose.ui.graphics.Color) {
    when (item) {
        is AppItem -> apps.find(item.app)?.let { AppIcon(it, size) } ?: Spacer(Modifier.size(size))
        is FolderItem -> FolderIcon(item.items.mapNotNull { (it as? AppItem)?.app?.let(apps::find) }.take(4), size)
        is ShortcutItem -> {
            val entry = pinned[item.shortcut]
            val owner = apps.of(item.shortcut.profile).firstOrNull { it.key.packageName == item.shortcut.packageName }
            if (entry != null) ShortcutIcon(entry, owner, size, plate) else owner?.let { AppIcon(it, size) } ?: Spacer(Modifier.size(size))
        }
        is WidgetItem -> Spacer(Modifier.size(size))
    }
}

/** A widget by its provider's preview at its cells' size, or a plate when there is none to show. */
@Composable
private fun PreviewWidget(item: WidgetItem, providers: List<WidgetProvider>, apps: AppList, width: Dp, height: Dp) {
    val provider = providers.firstOrNull { it.profile == item.profile && it.component.flattenToString() == item.provider }
    Box(Modifier.size(width, height).clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
        if (provider == null) {
            Box(Modifier.fillMaxSize().padding(4.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer))
        } else {
            val owner: AppEntry? = apps.of(item.profile).firstOrNull { it.key.packageName == item.packageName }
            WidgetPreviewContent(provider, owner, width, height, 1f)
        }
    }
}

/** The content laid out at the screen's [width] × [height] and drawn scaled down to [height] (the preview's). */
private fun Modifier.scaledScreen(width: Dp, height: Dp, shown: Dp): Modifier = layout { measurable, _ ->
    val w = width.roundToPx().coerceAtLeast(1)
    val h = height.roundToPx().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(w, h))
    val scale = shown.toPx() / h
    layout((w * scale).roundToInt(), shown.roundToPx()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** The preview's height on the pages that show it (owner, 17 Dec 2026). */
val PREVIEW_HEIGHT = 280.dp

/** A phone screen's rounded corners, before scaling. */
private val SCREEN_CORNER = 48.dp
