package sh.hnet.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import sh.hnet.launcher.R

/**
 * The home screen's placeholder until the workspace is built: the wallpaper, a line saying the app is in
 * development, and the way to the settings. Text on the wallpaper is white with a shadow – the owner's exception
 * to theme roles for labels over the wallpaper (8 Dec 2026); dark text for light wallpapers comes with the workspace.
 */
@Composable
fun HomeScreen(onOpenSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.msg_in_development),
            style = MaterialTheme.typography.bodyLarge.copy(color = Color.White, shadow = Shadow(Color.Black, Offset(0f, 2f), blurRadius = 6f)),
        )
        FilledTonalButton(onClick = onOpenSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Text(stringResource(R.string.title_settings), Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
    }
}
