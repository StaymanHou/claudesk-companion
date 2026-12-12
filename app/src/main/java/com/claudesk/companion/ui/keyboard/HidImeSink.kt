package com.claudesk.companion.ui.keyboard

import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.HidHub

/**
 * The bridge's sink: logs each call (kinds and lengths only, never the text) and types what it asks
 * for on the Mac through [HidHub] ([ImeTranslator] decides what that is). When the link isn't ready,
 * HidHub refuses the input with a "nothing sent" notice; untypable characters are named on the strip.
 * Armed row modifiers ([mods]) apply to the first key of the next input and are then consumed ([setMods]).
 * [onLogged] gets each edit's log line (the debug screen's "Last IME call"); [log] is logcat (tests swap it).
 * Main thread only.
 */
class HidImeSink(
    private val log: (String) -> Unit = { Log.d(AppInfo.LOG_TAG, it) },
    private val onLogged: (String) -> Unit = {},
    private val mods: () -> ModifierRowState = { ModifierRowState() },
    private val setMods: (ModifierRowState) -> Unit = {},
) : ImeCallSink {
    private val translator = ImeTranslator()

    override fun onCall(call: ImeCall) {
        val line = call.logLine()
        log("IME $line")
        if (call !is ImeCall.Other && call !is ImeCall.ReportedSelection) onLogged(line)
        val action = translator.translate(call) ?: return
        val m = mods()
        if (m.bits == 0) {
            when (action) {
                is ImeAction.Type -> HidHub.sendText(action.text)
                is ImeAction.Keys -> HidHub.send(action.keys)
            }
            return
        }
        // Armed or locked row modifiers apply to this input's first key (⌘ armed + `s` = ⌘S), then disarm.
        when (val w = withMods(action, m.bits, m.caps)) {
            is WithMods.Send -> {
                HidHub.send(w.items)
                if (w.rest.isNotEmpty()) HidHub.sendText(w.rest)
            }
            is WithMods.Refused -> HidHub.setNotice(w.notice)
        }
        setMods(m.consume())
    }
}
