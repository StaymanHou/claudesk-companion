package com.claudesk.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.claudesk.companion.settings.CompanionSettings
import com.claudesk.companion.ui.companion.CompanionMode
import com.claudesk.companion.ui.keyboard.KeyboardMode
import kotlinx.coroutines.launch

/**
 * The app frame: the mode switcher on top, the active mode in the middle, the connection strip at the
 * bottom. Edge-to-edge is enforced from target SDK 36, so every bar pads itself by the safe-drawing
 * insets (status bar, cutout, gesture bar) and the content gets Scaffold's inner padding.
 */
@Composable
fun CompanionApp(actions: StripActions) {
    val context = LocalContext.current
    val settings = remember { CompanionSettings(context) }
    val scope = rememberCoroutineScope()
    // The mode is remembered across launches (M4 WP3, `lastMode`); null until the saved one is read, so the
    // screen never flashes the default mode first.
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (name == null) name = Mode.fromName(settings.lastMode()).name
    }
    val mode = name?.let { Mode.fromName(it) }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ModeSwitcher(selected = mode ?: Mode.DEFAULT, onSelect = {
                name = it.name
                scope.launch { settings.setLastMode(it.name) }
            })
        },
        bottomBar = { ConnectionStrip(actions) },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.KeyboardMouse -> KeyboardMode()
                Mode.Companion -> CompanionMode()
                null -> Unit
            }
        }
    }
}

@Composable
fun ModeSwitcher(
    selected: Mode,
    onSelect: (Mode) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            // Full width: modes share it evenly as M4/M6 add theirs, and labels never wrap.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Mode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = m == selected,
                        onClick = { onSelect(m) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = Mode.entries.size),
                    ) { Text(m.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}
