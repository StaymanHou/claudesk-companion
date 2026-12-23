package com.claudesk.companion.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.claudesk.companion.companion.UsageCounts
import com.claudesk.companion.hid.LinkController
import com.claudesk.companion.pointer.PointerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

    val idleStopMinutes: Flow<Int> = store.data.map { it[IDLE_STOP_MINUTES] ?: DEFAULT_IDLE_STOP_MINUTES }

    /** The trackpad's pointer speed (WP5, the Pointer panel), 1.0 until changed. */
    val pointerSpeed: Flow<Float> = store.data.map { PointerSettings.clamp(it[POINTER_SPEED] ?: PointerSettings.DEFAULT_SPEED) }

    suspend fun setPointerSpeed(speed: Float) {
        store.edit { it[POINTER_SPEED] = PointerSettings.clamp(speed) }
    }

    /** The mode selected last (M4 WP3), by `Mode.name`; null until one is chosen. `Mode.fromName` restores it. */
    suspend fun lastMode(): String? = store.data.first()[LAST_MODE]

    suspend fun setLastMode(name: String) {
        store.edit { it[LAST_MODE] = name }
    }

    /** The language Dictate listens in (M5 WP8), by its recognizer tag; null until one was chosen (English). */
    suspend fun dictationLanguage(): String? = store.data.first()[DICTATION_LANGUAGE]

    suspend fun setDictationLanguage(tag: String) {
        store.edit { it[DICTATION_LANGUAGE] = tag }
    }

    /**
     * The usage record (M4 WP3 Phase 3): one `usage.<name>` int per key that was ever pressed. Never reset in
     * WP3; the debug and release apps have separate stores, so dry-run presses never reach the release record.
     */
    val usage: Flow<UsageCounts> =
        store.data.map { p ->
            UsageCounts(
                p
                    .asMap()
                    .entries
                    .filter { (k, v) -> k.name.startsWith(USAGE_PREFIX) && v is Int }
                    .associate { (k, v) -> k.name.removePrefix(USAGE_PREFIX) to v as Int },
            )
        }

    /** One more press of [name]: a read-modify-write in one DataStore transaction, so no press is lost. */
    suspend fun countUsage(name: String) {
        val key = intPreferencesKey(USAGE_PREFIX + name)
        store.edit { it[key] = (it[key] ?: 0) + 1 }
    }

    /**
     * The settings `HidService` mirrors on its HID thread, read once when it starts. The service is their
     * only writer after that (adopt, Forget), so it never needs to watch them (WP3 review:
     * SETTINGS-MIRROR-WRITERS). A future settings screen changes them through the service.
     */
    suspend fun linkSettings(): LinkSettings {
        val p = store.data.first()
        return LinkSettings(
            pairedMac = p[PAIRED_MAC],
            // Adopt a bonded Mac automatically when none is remembered (HostPolicy); Forget turns it off.
            autoAdopt = p[AUTO_ADOPT] ?: true,
            connectTimeoutMs = p[CONNECT_TIMEOUT_MS] ?: LinkController.DEFAULT_TIMEOUT_MS,
        )
    }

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

    data class LinkSettings(
        val pairedMac: String?,
        val autoAdopt: Boolean,
        val connectTimeoutMs: Long,
    )

    companion object {
        const val DEFAULT_IDLE_STOP_MINUTES = 10
        private val PAIRED_MAC = stringPreferencesKey("pairedMac")
        private val CONNECT_TIMEOUT_MS = longPreferencesKey("connectTimeoutMs")
        private val IDLE_STOP_MINUTES = intPreferencesKey("idleStopMinutes")
        private val AUTO_ADOPT = booleanPreferencesKey("autoAdopt")
        private val POINTER_SPEED = floatPreferencesKey("pointerSpeed")
        private val LAST_MODE = stringPreferencesKey("lastMode")
        private val DICTATION_LANGUAGE = stringPreferencesKey("dictationLanguage")
        private const val USAGE_PREFIX = "usage."
    }
}
