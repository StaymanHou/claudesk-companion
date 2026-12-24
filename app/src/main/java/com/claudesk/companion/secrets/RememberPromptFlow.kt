package com.claudesk.companion.secrets

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.claudesk.companion.AppInfo

/**
 * A screen's [PromptFlow] with its biometric gate wired in: the flow is made first, the gate reaches it through a
 * [GatePort] set after composition, and leaving the screen disposes the flow. [onEnd] runs on the main thread.
 */
@Composable
fun <S : Any, R> rememberPromptFlow(onEnd: (FlowEnd<R>) -> Unit): PromptFlow<S, R> {
    val current by rememberUpdatedState(onEnd)
    val port = remember { GatePort() }
    val flow =
        remember {
            PromptFlow<S, R>(
                prompt = port,
                threads = VaultThreads,
                log = { Log.i(AppInfo.LOG_TAG, it) },
                onEnd = { current(it) },
            )
        }
    val gate = rememberBiometricGate { flow.onOutcome(it) }
    SideEffect { port.gate = gate }
    DisposableEffect(Unit) { onDispose { flow.dispose() } }
    return flow
}
