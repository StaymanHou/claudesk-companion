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
    /** The Wi-Fi address in the last QR code (`lan=`): the way in on a network that blocks the look-up by name. */
    val lan: HostPort?,
    /** Claudesk's certificate SHA-256, lowercase hex. */
    val fingerprint: String,
    /** The last `hello.identity` (`prod`/`dev`), shown on the strip when `dev`; null until a hello. */
    val identity: String?,
    /** The Mac's own `.local` name, learned from the network ([Mdns]); never shown or logged. */
    val macName: String? = null,
) {
    override fun toString() = "LinkPins(tailnet=${tailnet != null}, lan=${lan != null}, identity=$identity)" // no addresses or pin

    companion object {
        /** Stored values → pins (pure; `LinkPinsTest`): null without a fingerprint or without any address. */
        fun read(
            tailnet: String?,
            lan: String?,
            fingerprint: String?,
            identity: String?,
            macName: String? = null,
        ): LinkPins? {
            val ts = HostPort.parse(tailnet)
            val wifi = HostPort.parse(lan)
            if (fingerprint == null || (ts == null && wifi == null)) return null
            return LinkPins(ts, wifi, fingerprint, identity, macName)
        }
    }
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
        return LinkPins.read(p[TAILNET], p[LAN], p[FINGERPRINT], p[IDENTITY], p[MAC_NAME])
    }

    /** Pairing finished (WP5), or the debug seed (WP4): the payload's addresses and pin replace any older ones. */
    suspend fun setPins(payload: PairPayload) {
        store.edit {
            val ts = payload.tailnet
            if (ts != null) it[TAILNET] = ts.toString() else it.remove(TAILNET)
            val lan = payload.lan
            if (lan != null) it[LAN] = lan.toString() else it.remove(LAN)
            it.remove(MAC_NAME) // maybe another Mac
            it[FINGERPRINT] = payload.fingerprint
            it.remove(IDENTITY)
        }
    }

    /** A `hello` arrived: remember its identity. Its `lan` isn't kept: the Mac is looked up by name each time. */
    suspend fun onHello(hello: Inbound.Hello) {
        store.edit { it[IDENTITY] = hello.identity }
    }

    /** A code from the Mac this phone is already paired with, scanned for its addresses only: the pin and name stay. */
    suspend fun setAddresses(payload: PairPayload) {
        store.edit {
            if (it[FINGERPRINT] != payload.fingerprint) return@edit
            payload.tailnet?.let { ts -> it[TAILNET] = ts.toString() }
            payload.lan?.let { lan -> it[LAN] = lan.toString() }
        }
    }

    /** The debug `linkStaleLan`: [lan] in place of the last code's Wi-Fi address, as if the Mac had moved; its name and the pin stay. */
    internal suspend fun setLan(lan: HostPort) {
        store.edit {
            if (it[FINGERPRINT] != null) it[LAN] = lan.toString()
        }
    }

    /** The Mac's `.local` name, as the network gave it for an address the link is up on. */
    suspend fun setMacName(name: String) {
        store.edit { if (it[FINGERPRINT] != null) it[MAC_NAME] = name }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val TAILNET = stringPreferencesKey("tailnet")
        val LAN = stringPreferencesKey("lan")
        val MAC_NAME = stringPreferencesKey("mac_name")
        val FINGERPRINT = stringPreferencesKey("fingerprint")
        val IDENTITY = stringPreferencesKey("identity")
    }
}
