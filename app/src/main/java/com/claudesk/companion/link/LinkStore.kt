package com.claudesk.companion.link

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.linkStore: DataStore<Preferences> by preferencesDataStore(name = "link")

/** What pairing leaves on the phone (plan D-f): where Claudesk listens and which certificate it must present. */
data class LinkPins(
    /** The tailnet address; null when paired from a Wi-Fi-only code (no `ts=`, Claudesk M21 WP5). */
    val tailnet: HostPort?,
    /** The last Wi-Fi address Claudesk reported (the QR's `lan=`, then any `hello.lan`; plan D-a). */
    val lan: HostPort?,
    /** Claudesk's certificate SHA-256, lowercase hex. */
    val fingerprint: String,
    /** The last `hello.identity` (`prod`/`dev`), shown on the strip when `dev`; null until a hello. */
    val identity: String?,
) {
    override fun toString() = "LinkPins(tailnet=${tailnet != null}, lan=${lan != null}, identity=$identity)" // no addresses or pin

    companion object {
        /** Stored values → pins (pure; `LinkPinsTest`): null without a fingerprint or without any address. */
        fun read(
            tailnet: String?,
            lan: String?,
            fingerprint: String?,
            identity: String?,
        ): LinkPins? {
            val ts = HostPort.parse(tailnet)
            val wifi = HostPort.parse(lan)
            if (fingerprint == null || (ts == null && wifi == null)) return null
            return LinkPins(ts, wifi, fingerprint, identity)
        }
    }
}

/**
 * The one cached Wi-Fi address (plan D-a, operator-confirmed at WP4 Phase 5): pure, so the rule is unit-tested
 * (`LanCacheTest`); [LinkStore] applies it.
 */
object LanCache {
    /** Pairing (or the debug seed) replaces the cache with the QR's `lan=`, or clears it when the QR has none. */
    fun afterPairing(qrLan: HostPort?): HostPort? = qrLan

    /** A `hello` with a (parsable) `lan` replaces the cache; one without keeps it. */
    fun afterHello(
        cached: HostPort?,
        helloLan: String?,
    ): HostPort? = HostPort.parse(helloLan) ?: cached
}

/**
 * The link's pins (plan D-f), in their own DataStore file next to the settings: app-private, never backed up
 * (`allowBackup=false` + `data_extraction_rules.xml`). Not secrets (an address and a public-key hash), but never
 * logged. `workspace_id`s are never stored: they last one Claudesk launch.
 */
class LinkStore(
    context: Context,
) {
    private val store = context.applicationContext.linkStore

    suspend fun pins(): LinkPins? {
        val p = store.data.first()
        return LinkPins.read(p[TAILNET], p[LAN], p[FINGERPRINT], p[IDENTITY])
    }

    /** Pairing finished (WP5), or the debug seed (WP4): the payload's addresses and pin replace any older ones. */
    suspend fun setPins(payload: PairPayload) {
        store.edit {
            val ts = payload.tailnet
            if (ts != null) it[TAILNET] = ts.toString() else it.remove(TAILNET)
            val lan = LanCache.afterPairing(payload.lan)
            if (lan != null) it[LAN] = lan.toString() else it.remove(LAN)
            it[FINGERPRINT] = payload.fingerprint
            it.remove(IDENTITY)
        }
    }

    /**
     * A `hello` arrived: remember its identity, and its `lan` when it has one. A hello **without** `lan` keeps the
     * cached address (plan D-a): until Claudesk ships its Wi-Fi listener no hello carries one, and a stale address
     * costs only one failed parallel attempt.
     */
    suspend fun onHello(hello: Inbound.Hello) {
        store.edit {
            it[IDENTITY] = hello.identity
            val lan = LanCache.afterHello(HostPort.parse(it[LAN]), hello.lan)
            if (lan != null) it[LAN] = lan.toString()
        }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val TAILNET = stringPreferencesKey("tailnet")
        val LAN = stringPreferencesKey("lan")
        val FINGERPRINT = stringPreferencesKey("fingerprint")
        val IDENTITY = stringPreferencesKey("identity")
    }
}
