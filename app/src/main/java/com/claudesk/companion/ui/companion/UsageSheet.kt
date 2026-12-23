package com.claudesk.companion.ui.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.claudesk.companion.AppInfo
import com.claudesk.companion.companion.UsageCounts
import com.claudesk.companion.companion.UsageNames
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.delay

/**
 * The ⋯ sheet (M4 WP3 spec AC 12): the usage record, every key with its count, zeros included and dimmed
 * ("never touched" is the point), in two columns in the screen's order, and Copy, which puts the
 * `name count` table on the clipboard. Reading it sends nothing, so it works with the link down. The sheet
 * is its own window, so it repeats the dry-run banner (`dry_tap` refuses without it).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(
    dryRun: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { CompanionSettings(context) }
    val usage by settings.usage.collectAsState(initial = null)
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MS)
            copied = false
        }
    }
    val colors = MaterialTheme.colorScheme
    // Fully expanded: the columns are taller than half the screen, and a half-open sheet would hide rows. It scrolls at
    // the largest text sizes.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (dryRun) {
                Text(HidHub.DRY_RUN_BANNER, color = colors.error, style = MaterialTheme.typography.labelLarge)
            }
            val counts = usage
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(USAGE_TITLE, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (counts != null) {
                    Text(
                        "${counts.total()} presses",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
            if (counts != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    UsageColumn(counts, UsageNames.top(), Modifier.weight(1f))
                    UsageColumn(counts, UsageNames.bottom(), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (copied) "Copied" else "Counted since install; refused presses aren't counted.",
                        Modifier.weight(1f),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        onClick = {
                            val text = counts.copyText()
                            context
                                .getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(USAGE_TITLE, text))
                            // A count, never the content (M4 rule: names and counts only in logcat).
                            Log.i(AppInfo.LOG_TAG, "companion usage copied lines=${text.lines().size}")
                            copied = true
                        },
                        modifier = Modifier.semantics { contentDescription = USAGE_COPY },
                    ) { Text("Copy") }
                }
            }
        }
    }
}

@Composable
private fun UsageColumn(
    counts: UsageCounts,
    names: List<String>,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((name, n) in counts.rows(names)) {
            val color = if (n == 0) colors.onSurfaceVariant.copy(alpha = 0.5f) else colors.onSurface
            // One node per row, "Usage <name> <count>", so the device driver reads a count without parsing layout.
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = usageRow(name, n) }) {
                Text(UsageNames.label(name), Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
                Text("$n", color = color, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Labels the device driver looks for. */
const val MORE_KEY = "More"
const val USAGE_TITLE = "Usage"
const val USAGE_COPY = "Copy usage"

fun usageRow(
    name: String,
    count: Int,
): String = "Usage $name $count"

private const val COPIED_MS = 2_000L
