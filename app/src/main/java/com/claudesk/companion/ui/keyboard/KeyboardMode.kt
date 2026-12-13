package com.claudesk.companion.ui.keyboard

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.DebugSequences
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.pointer.PointerController
import com.claudesk.companion.pointer.PointerMotion
import com.claudesk.companion.pointer.PointerPad
import com.claudesk.companion.pointer.PointerSettings
import com.claudesk.companion.pointer.PointerSpeedSheet
import com.claudesk.companion.pointer.SPEED_KEY
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.launch

/**
 * Keyboard & mouse mode: typing and pointing in one mode, one tap apart (WP5.4; priors
 * `one-interface-no-app-switching`, `input-device-first`). Which half shows follows the soft keyboard:
 * - **Keyboard up:** the WP4 layout. A "Type here" target on our own [HidInputConnection] (what the
 *   keyboard sends is typed on the Mac, [HidImeSink]; nothing is echoed) and the [ModifierRow], whose
 *   armed modifiers also apply to the next Gboard key. The Pointer key hides the keyboard.
 * - **Keyboard down:** "Type here" shrinks to a bar (tapping it brings the keyboard back) and the
 *   [PointerPad] fills the rest: the trackpad (two fingers scroll) and Left/Right click.
 * Launch Claudesk and the Unlock key (M3 WP4, [UnlockKey]) stay on top in both. Every control is disabled until the link is ready (prior
 * `visible-block-over-silent-buffer`). The type area stays in the composition in both layouts, so its
 * focus and input session survive the switch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardMode(modifier: Modifier = Modifier) {
    val debuggable = (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val dryRun by HidHub.dryRun.collectAsState()
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    val enabled = controlsEnabled(ready, dryRun)
    val keyboardUp = WindowInsets.isImeVisible
    var lastCall by remember { mutableStateOf("—") }
    var focused by remember { mutableStateOf(false) }
    var restartKey by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    val mods = remember { mutableStateOf(ModifierRowState()) }
    val sink =
        remember {
            HidImeSink(onLogged = { line -> lastCall = line }, mods = { mods.value }, setMods = { mods.value = it })
        }
    val pointer = remember { PointerController() }
    val context = LocalContext.current
    val settings = remember { CompanionSettings(context) }
    val speed by settings.pointerSpeed.collectAsState(initial = PointerSettings.DEFAULT_SPEED)
    val scope = rememberCoroutineScope()
    var speedPanel by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (dryRun) {
            Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { KeyboardActions.launchClaudesk() },
                enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(LaunchClaudesk.LABEL) }
            UnlockKey(ready = ready, dryRun = dryRun, modifier = Modifier.heightIn(min = 48.dp))
            if (!keyboardUp) {
                OutlinedButton(onClick = { speedPanel = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(SPEED_KEY) }
            } else {
                // Hide the keyboard: the pointer pad takes the space.
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus()
                        softKeyboard?.hide()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(POINTER_KEY) }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (keyboardUp) Modifier.weight(1f) else Modifier.height(TYPE_BAR_HEIGHT))
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(12.dp),
                ).clickable {
                    if (focused) restartKey++ else focusRequester.requestFocus()
                }.hidTextInput(sink, restartKey)
                .onFocusChanged { focused = it.isFocused }
                .focusRequester(focusRequester)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                typeAreaLabel(focused, ready, dryRun),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (keyboardUp) {
            if (debuggable) {
                // Kinds and lengths only, never the text (ImeCall.logLine).
                Text(
                    "Last IME call: $lastCall",
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                HidDebugButtons()
            }
            ModifierRow(
                mods = mods.value,
                onMods = { mods.value = it },
                onKey = { key -> mods.value = KeyboardActions.pressRowKey(key, mods.value) },
                enabled = enabled,
            )
        } else {
            // Leaving composition (the keyboard came up) cancels any gesture in progress: its finally stops it.
            PointerPad(
                controller = pointer,
                enabled = enabled,
                motion = { PointerMotion(PointerSettings.gain(speed)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (speedPanel) {
        PointerSpeedSheet(
            speed = speed,
            dryRun = dryRun,
            onSave = { v -> scope.launch { settings.setPointerSpeed(v) } },
            onDismiss = { speedPanel = false },
        )
    }
}

/** What the type area says (pure; `TypeAreaLabelTest`). "Type here" is also what device checks tap. */
fun typeAreaLabel(
    focused: Boolean,
    ready: Boolean,
    dryRun: Boolean,
): String =
    when {
        !focused -> TYPE_HERE
        dryRun -> "Dry run — nothing is sent"
        ready -> "Typing goes to the Mac"
        else -> "Not connected — nothing is sent"
    }

const val TYPE_HERE = "Type here"

/** The key that hides the soft keyboard so the pointer pad shows. */
const val POINTER_KEY = "Pointer"

private val TYPE_BAR_HEIGHT = 56.dp

/**
 * Whether Launch Claudesk and the modifier row take input: only while the link is ready (prior
 * `visible-block-over-silent-buffer`), or in a dry run, where nothing reaches the Mac and phone-side
 * checks need them. Pure (`TypeAreaLabelTest`).
 */
fun controlsEnabled(
    ready: Boolean,
    dryRun: Boolean,
): Boolean = ready || dryRun

/**
 * WP3.7 device check, debug builds only: fixed sequences straight to `HidService` (not companion UI,
 * so not through `ClaudeskActions`). Labels are what the adb drivers look for; they type into
 * whatever window has focus on the Mac, so every driver checks the Mac side first
 * (`scripts/lib-mac-focus.sh`).
 */
@Composable
private fun HidDebugButtons() {
    // Enabled only when the link is ready for keys (prior visible-block-over-silent-buffer).
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { HidHub.send(DebugSequences.HELLO) }, enabled = ready) { Text(HELLO_LABEL) }
        OutlinedButton(onClick = { HidHub.send(DebugSequences.CMD_SHIFT_O) }, enabled = ready) { Text("⌘⇧O") }
        OutlinedButton(onClick = { HidHub.send(DebugSequences.CMD_ENTER) }, enabled = ready) { Text("⌘↵") }
    }
}

private const val HELLO_LABEL = "Type \"hello\""
