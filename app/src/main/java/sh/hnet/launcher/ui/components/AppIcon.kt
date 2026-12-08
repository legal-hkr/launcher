package sh.hnet.launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.RoundedPolygon
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.apps.AppEntry

/** The icon shape for every icon (SPEC §4.2); a setting from stage 2, Circle until then. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val iconShapePolygon: RoundedPolygon get() = MaterialShapes.Circle

/**
 * An app's icon in the launcher's shape, over its shadow (SPEC §4.2). Until the icon is loaded, the shape stands
 * in `surfaceContainerHigh`, so nothing jumps when it arrives.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val icons = (LocalContext.current.applicationContext as LauncherApplication).icons
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    val bitmap by produceState(icons.peek(entry, sizePx), entry.key, entry.stamp, sizePx) {
        value = icons.load(entry, sizePx)
    }
    Box(
        modifier
            .size(size)
            .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) },
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = null, modifier = Modifier.matchParentSize().clip(shape))
        } else {
            Box(Modifier.matchParentSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        }
    }
}
