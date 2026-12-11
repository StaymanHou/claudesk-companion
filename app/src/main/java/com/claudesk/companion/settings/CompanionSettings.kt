package com.claudesk.companion.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.claudesk.companion.hid.LinkController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * The app's settings (arch → UI shell → Settings). App-private, never backed up (`allowBackup=false`
 * and `data_extraction_rules.xml`). `pairedMac` is the remembered Mac's Bluetooth address: it never
 * goes to logcat.
 */
class CompanionSettings(
    context: Context,
) {
    private val store = context.applicationContext.store

    val pairedMac: Flow<String?> = store.data.map { it[PAIRED_MAC] }
    val connectTimeoutMs: Flow<Long> = store.data.map { it[CONNECT_TIMEOUT_MS] ?: LinkController.DEFAULT_TIMEOUT_MS }
    val idleStopMinutes: Flow<Int> = store.data.map { it[IDLE_STOP_MINUTES] ?: DEFAULT_IDLE_STOP_MINUTES }

    /** Adopt a bonded Mac automatically when none is remembered (HostPolicy). Forget this Mac turns it off. */
    val autoAdopt: Flow<Boolean> = store.data.map { it[AUTO_ADOPT] ?: true }

    suspend fun setPairedMac(address: String?) {
        store.edit { if (address == null) it.remove(PAIRED_MAC) else it[PAIRED_MAC] = address }
    }

    /** Forget this Mac: no remembered Mac, and no automatic adoption until a pairing window adopts one. */
    suspend fun forgetMac() {
        store.edit {
            it.remove(PAIRED_MAC)
            it[AUTO_ADOPT] = false
        }
    }

    companion object {
        const val DEFAULT_IDLE_STOP_MINUTES = 10
        private val PAIRED_MAC = stringPreferencesKey("pairedMac")
        private val CONNECT_TIMEOUT_MS = longPreferencesKey("connectTimeoutMs")
        private val IDLE_STOP_MINUTES = intPreferencesKey("idleStopMinutes")
        private val AUTO_ADOPT = booleanPreferencesKey("autoAdopt")
    }
}
