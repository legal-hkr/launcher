package sh.hnet.launcher.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.ui.components.AppIcon

/** What the card at the top of the drawer proposes (SPEC §13.4), and the defaults' state it is about. */
sealed interface DefaultsCard {
    val signature: String

    /** Hiding the system apps that duplicate other default apps ([defaults]: their names for the text). */
    class Hide(override val signature: String, val duplicates: List<AppEntry>, val defaults: List<String>) : DefaultsCard

    /** Showing a default app whose icon is hidden. */
    class Show(override val signature: String, val app: AppEntry) : DefaultsCard
}

/**
 * The defaults' card at the top of the drawer's list (SPEC §13.4): `surfaceContainer`, 24 dp corners, 16 dp padding;
 * the apps' icons 40 dp, the title, the text, Not now (outlined) and Hide or Show (tonal), 40 dp. Never acts by itself.
 */
@Composable
fun DefaultsCardView(card: DefaultsCard, onNotNow: () -> Unit, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val icons = when (card) {
            is DefaultsCard.Hide -> card.duplicates
            is DefaultsCard.Show -> listOf(card.app)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            icons.forEach { AppIcon(it, 40.dp) }
        }
        val title = when (card) {
            is DefaultsCard.Hide -> stringResource(R.string.title_hide_duplicates)
            is DefaultsCard.Show -> stringResource(R.string.title_show_default, card.app.label)
        }
        val text = when (card) {
            is DefaultsCard.Hide -> stringResource(R.string.desc_hide_duplicates, card.defaults.joinToString(", "))
            is DefaultsCard.Show -> stringResource(R.string.desc_show_default, card.app.label)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            OutlinedButton(onClick = onNotNow, modifier = Modifier.height(40.dp)) { Text(stringResource(R.string.button_not_now)) }
            FilledTonalButton(onClick = onAction, modifier = Modifier.height(40.dp)) {
                Text(stringResource(if (card is DefaultsCard.Hide) R.string.button_hide else R.string.button_show))
            }
        }
    }
}
