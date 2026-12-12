package com.claudesk.companion.pointer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.HidHub

/**
 * The Pointer panel (WP5 task 5.5, spec revision R5): one slider for pointer speed and a Default
 * button. The value is saved when the finger leaves the slider ([onSave]); the next touch on the
 * trackpad uses it. Nothing here is destructive, so there's no confirmation (Default is one tap and
 * can be slid back).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PointerSpeedSheet(
    speed: Float,
    dryRun: Boolean,
    onSave: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(speed) { mutableFloatStateOf(PointerSettings.clamp(speed)) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The sheet is its own window: repeat the dry-run banner here, so it's visible (and so
            // dry_tap, which refuses without it, can drive the panel).
            if (dryRun) {
                Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(SPEED_TITLE, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text(PointerSettings.label(value), style = MaterialTheme.typography.titleMedium)
            }
            // The value overload is deprecated in Material3 1.5 in favour of a SliderState one; it still works,
            // and onValueChangeFinished is the save point we need. Revisit when the BOM moves.
            @Suppress("DEPRECATION")
            Slider(
                value = value,
                onValueChange = { value = it },
                onValueChangeFinished = { onSave(value) },
                valueRange = PointerSettings.MIN_SPEED..PointerSettings.MAX_SPEED,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = SPEED_SLIDER },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Slower", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text("Faster", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "The Mac's own Mouse → Tracking speed applies on top.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = {
                value = PointerSettings.DEFAULT_SPEED
                onSave(value)
            }) { Text(SPEED_DEFAULT) }
        }
    }
}

/** Labels the device drivers look for. */
const val SPEED_KEY = "Speed"
const val SPEED_TITLE = "Pointer speed"
const val SPEED_SLIDER = "Pointer speed slider"
const val SPEED_DEFAULT = "Default speed"
