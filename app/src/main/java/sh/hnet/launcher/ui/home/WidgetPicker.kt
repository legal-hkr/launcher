package sh.hnet.launcher.ui.home

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.widget.RemoteViews
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.DrawerOrder
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.search.SearchMatch
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.groupShapes
import sh.hnet.launcher.ui.components.settingsRowColors
import sh.hnet.launcher.ui.drawer.SearchField
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.widgets.WidgetProvider
import sh.hnet.launcher.widgets.Widgets

/** A widget in the picker: its provider, name, description and size in cells. */
private class PickerWidget(val provider: WidgetProvider, val label: String, val description: String?, val span: Span)

/** An app with widgets: its name, its icon's entry (when it has a launcher icon) and its widgets. */
private class PickerApp(val key: String, val label: String, val entry: AppEntry?, val widgets: List<PickerWidget>)

/**
 * The widget picker (SPEC §11.1): a modal sheet with the title, a search field, the note on the system's permission
 * until the first widget was added, and the apps with widgets A–Ż (personal and unpaused work), each row unfolding its
 * widgets' previews in a row. A tap on a preview adds the widget ([onAdd]). Cells of [cellWidth] × [cellHeight] dp
 * in a grid of [columns] × [rows] give the sizes.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WidgetPicker(cellWidth: Float, cellHeight: Float, columns: Int, rows: Int, onAdd: (WidgetProvider, Span) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val locale = LocalConfiguration.current.locales[0]
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val bound by app.preferences.widgetBound.collectAsStateWithLifecycle(true)
    val apps by produceState(emptyList<PickerApp>(), list, cellWidth, cellHeight, columns, rows) {
        value = withContext(Dispatchers.IO) {
            // Personal and an unpaused work profile; Private Space comes with stage 5
            val users = list.users.filterKeys { it != Profile.PRIVATE && it !in list.paused }
            val pm = context.packageManager
            val widgets = app.widgets.providers(users).map { provider ->
                PickerWidget(
                    provider,
                    provider.info.loadLabel(pm),
                    provider.info.loadDescription(context)?.toString(),
                    app.widgets.span(provider.info, cellWidth, cellHeight, columns, rows),
                )
            }
            val order = DrawerOrder(locale)
            val grouped = widgets.groupBy { it.provider.packageName to it.provider.profile }.map { (key, group) ->
                val entry = list.of(key.second).firstOrNull { it.key.packageName == key.first }
                val label = entry?.label ?: group.first().provider.info.activityInfo.applicationInfo.loadLabel(pm).toString()
                PickerApp(key.first + ":" + key.second, label, entry, order.sorted(group, label = { it.label }, tieBreak = { it.provider.component.className }))
            }
            order.sorted(grouped, label = { it.label }, tieBreak = { it.key })
        }
    }
    val query = rememberTextFieldState()
    val text = SearchMatch.normalize(query.text.toString())
    // Searched by the widget's name and the app's (SPEC §11.1)
    val shown = remember(apps, text) {
        if (text.isEmpty()) {
            apps
        } else {
            apps.mapNotNull { group ->
                val byApp = SearchMatch.normalize(group.label).contains(text)
                val matching = if (byApp) group.widgets else group.widgets.filter { SearchMatch.normalize(it.label).contains(text) }
                if (matching.isEmpty()) null else PickerApp(group.key, group.label, group.entry, matching)
            }
        }
    }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    // Only hidden or expanded (SPEC §11.1: skipPartiallyExpanded), as Calendar's color sheet
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(key = "title") {
                Text(
                    stringResource(R.string.title_widgets),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 16.dp),
                )
            }
            item(key = "search") {
                SearchField(query, stringResource(R.string.hint_search_widgets), onSearch = {}, modifier = Modifier.padding(bottom = 12.dp))
            }
            if (!bound) {
                item(key = "note") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.desc_widget_bind_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            shown.forEachIndexed { index, group ->
                // Searching unfolds every app found
                val open = text.isNotEmpty() || expanded == group.key
                item(key = group.key) {
                    SegmentedListItem(
                        onClick = { expanded = if (expanded == group.key) null else group.key },
                        shapes = groupShapes(index, shown.size),
                        colors = settingsRowColors(),
                        leadingContent = {
                            if (group.entry != null) AppIcon(group.entry, 40.dp) else Spacer(Modifier.size(40.dp))
                        },
                        trailingContent = {
                            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.rotate(if (open) 180f else 0f))
                        },
                        supportingContent = { Text(pluralStringResource(R.plurals.plural_widgets, group.widgets.size, group.widgets.size)) },
                    ) {
                        Text(group.label)
                    }
                }
                // Unfolded, its widgets one under another (the owner, 9 Dec 2026: a row scrolled sideways made the
                // sheet jump when switching apps)
                if (open) {
                    items(group.widgets, key = { group.key + "/" + it.provider.component.className }) { widget ->
                        PreviewCard(widget, group.entry, cellWidth, cellHeight) {
                            scope.launch {
                                sheetState.hide()
                                onAdd(widget.provider, widget.span)
                            }
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** The tallest a preview stands in the picker; a bigger widget is drawn smaller (and never wider than the sheet). */
private val PREVIEW_MAX_HEIGHT = 200.dp

/** One widget (SPEC §11.1): its preview on `surfaceContainerHighest`, its name, size in cells and description. */
@Composable
private fun PreviewCard(widget: PickerWidget, entry: AppEntry?, cellWidth: Float, cellHeight: Float, onClick: () -> Unit) {
    val size = Widgets.sizeOf(widget.span, cellWidth, cellHeight)
    val natural = size.width.dp to size.height.dp
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp)) {
      val fit = minOf(1f, maxWidth / natural.first, PREVIEW_MAX_HEIGHT / natural.second)
      Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .size(natural.first * fit, natural.second * fit)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            WidgetPreviewContent(widget.provider, entry, natural.first, natural.second, fit)
        }
        Spacer(Modifier.height(8.dp))
        Text(widget.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.label_widget_size, widget.span.x, widget.span.y), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        widget.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
      }
    }
}

/** What a preview shows (LOGIKA §16): Android's generated preview, the provider's preview layout, its image, its app's icon. */
private sealed interface PreviewSource {
    /** Remote views drawn by a host view of [info] (its provider's app and user). */
    class Views(val info: AppWidgetProviderInfo, val views: RemoteViews?) : PreviewSource
    class Picture(val image: ImageBitmap) : PreviewSource
    data object Icon : PreviewSource
}

/**
 * A widget's preview at its natural size [width] × [height] drawn at [fit] (also the pin sheet's, SPEC §11.7): [given]
 * remote views when the app sent its own, else as LOGIKA §16 lists.
 */
@Composable
internal fun WidgetPreviewContent(provider: WidgetProvider, entry: AppEntry?, width: Dp, height: Dp, fit: Float, given: RemoteViews? = null) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val density = LocalDensity.current.density
    val info = provider.info
    val source by produceState<PreviewSource?>(null, info, given) {
        value = withContext(Dispatchers.IO) {
            // Whatever a provider's preview throws (a package gone, a drawable without a size), its app's icon stands in
            try {
                val generated = given ?: app.widgets.manager.getWidgetPreview(info.provider, provider.user, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
                when {
                    generated != null -> PreviewSource.Views(info, generated)
                    // The preview layout as the widget's initial one, inflated by the host view from the provider's
                    // own app (in its own profile, as Launcher3 does), not looked up by package in this user
                    info.previewLayout != 0 -> PreviewSource.Views(info.clone().apply { initialLayout = info.previewLayout }, null)
                    else -> info.loadPreviewImage(context, (density * 160).toInt())?.let { drawable ->
                        PreviewSource.Picture(drawable.toBitmap().asImageBitmap())
                    } ?: PreviewSource.Icon
                }
            } catch (_: RuntimeException) {
                PreviewSource.Icon
            }
        }
    }
    when (val shown = source) {
        is PreviewSource.Views -> Box(Modifier.requiredSize(width, height).graphicsLayer { scaleX = fit; scaleY = fit }) {
            AndroidView(
                factory = { viewContext ->
                    // A host view without an id draws the provider's layout as its widget would (as Launcher3's previews)
                    PreviewView(viewContext).apply {
                        setAppWidget(-1, shown.info)
                        updateAppWidget(shown.views)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        is PreviewSource.Picture -> Image(shown.image, contentDescription = null, modifier = Modifier.padding(8.dp).fillMaxSize())
        PreviewSource.Icon -> entry?.let { AppIcon(it, 48.dp) }
        null -> Unit
    }
}

/** A preview is a picture: its buttons take no touch, the card under it does. */
private class PreviewView(context: android.content.Context) : AppWidgetHostView(context) {
    override fun onInterceptTouchEvent(event: android.view.MotionEvent): Boolean = true

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean = false
}
