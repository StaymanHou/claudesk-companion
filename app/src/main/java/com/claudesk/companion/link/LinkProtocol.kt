package com.claudesk.companion.link

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * The Claudesk link's protocol v1 as Claudesk adopted it (its M21; arch → "Protocol v1 (as adopted by Claudesk M21)",
 * Claudesk's `companion-link.md` §E). Pure: newline-delimited JSON objects with a `type`, snake_case fields exactly as
 * Claudesk's serde DTOs. Unknown fields are ignored and an unknown `type` decodes to [Inbound.Unknown], never an error,
 * so a newer Claudesk can add messages without breaking this phone. Nothing here logs: callers log types and counts.
 */
object LinkProtocol {
    const val VERSION = 1

    /** Claudesk closes a connection on a longer line (64 KiB); the phone refuses one too. */
    const val MAX_LINE_BYTES = 64 * 1024
    const val MAX_KEYS = 64
    const val MAX_TOKEN_CHARS = 8
    const val MAX_TEXT_BYTES = 16 * 1024
    const val SCROLL_CLAMP = 500

    /** Named keys `keys` accepts; anything else is a text token of at most [MAX_TOKEN_CHARS] characters. */
    val NAMED_KEYS = setOf("up", "down", "left", "right", "enter", "esc", "tab", "backspace")

    private val json = Json { ignoreUnknownKeys = true }

    /** One received line → a message. Never throws: a line that isn't a JSON object with a string `type` is [Inbound.Malformed]. */
    fun decode(line: String): Inbound {
        val obj =
            try {
                json.parseToJsonElement(line) as? JsonObject
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } ?: return Inbound.Malformed
        val type = obj.str("type") ?: return Inbound.Malformed
        return try {
            when (type) {
                "hello" ->
                    Inbound.Hello(
                        protocol = obj.int("protocol") ?: return Inbound.Malformed,
                        claudeskVersion = obj.str("claudesk_version") ?: "",
                        identity = obj.str("identity") ?: "",
                        lan = obj.str("lan")?.takeIf { it.isNotEmpty() },
                    )
                "workspaces" -> Inbound.Workspaces((obj["items"] as? JsonArray ?: return Inbound.Malformed).map(::workspaceItem))
                "status" ->
                    Inbound.Status(
                        workspaceId = obj.str("workspace_id") ?: return Inbound.Malformed,
                        displayState = DisplayState.of(obj.str("display_state")),
                        link = obj.str("link"),
                    )
                "focus" ->
                    Inbound.Focus(
                        claudeskActive = obj.bool("claudesk_active") ?: false,
                        workspaceId = obj.str("workspace_id"),
                        panel = Panel.of(obj.str("panel")),
                    )
                "result" ->
                    Inbound.Result(
                        reqId = (obj["req_id"] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content,
                        ok = obj.bool("ok") ?: false,
                        error =
                            (obj["error"] as? JsonObject)?.let {
                                LinkError(ErrorCode.of(it.str("code")), it.str("message") ?: "")
                            },
                    )
                "remote_session" -> remoteSession(obj) ?: return Inbound.Malformed
                "ping" -> Inbound.Ping
                "pong" -> Inbound.Pong
                else -> Inbound.Unknown(type)
            }
        } catch (_: MalformedItem) {
            Inbound.Malformed
        }
    }

    /** Null (malformed) without a `req_id` or a workspace, or with a state this phone doesn't know. */
    private fun remoteSession(o: JsonObject): Inbound.RemoteSession? {
        val id = o.str("req_id") ?: return null
        val ws = o.str("workspace_id") ?: return null
        return when (o.str("state")) {
            "on" -> Inbound.RemoteSession.On(id, ws, o.str("session_id") ?: "")
            "failed" -> Inbound.RemoteSession.Failed(id, ws, o.str("message") ?: "")
            else -> null
        }
    }

    private val SESSION_ID = Regex("(cse|session)_[A-Za-z0-9]+")

    /** Whether [s] is a session ID, all of it: it goes into a link that another app opens. */
    fun isSessionId(s: String): Boolean = SESSION_ID.matches(s)

    private class MalformedItem : Exception()

    private fun workspaceItem(e: JsonElement): WorkspaceItem {
        val o = e as? JsonObject ?: throw MalformedItem()
        return WorkspaceItem(
            // 1–9 as ⌘⇧digit addresses the tile, null from the 10th tile on (Claudesk M21 WP3): the item is kept.
            slot = o.int("slot"),
            workspaceId = o.str("workspace_id") ?: throw MalformedItem(),
            name = o.str("name") ?: "",
            displayState = DisplayState.of(o.str("display_state")),
            remote = o.bool("remote") ?: false,
            agent = o.str("agent") ?: "claude",
            // Unknown command names are dropped: the phone only offers the keys it knows.
            commands =
                (o["commands"] as? JsonArray)
                    ?.mapNotNull {
                        (it as? JsonPrimitive)?.contentOrNull?.let(
                            Command::of,
                        )
                    }?.toSet() ?: emptySet(),
        )
    }

    /** `hello` → null when this phone speaks its protocol, else the refusal. */
    fun checkHello(hello: Inbound.Hello): LinkState.Refused? {
        val speaksOurs = hello.protocol == VERSION
        return if (speaksOurs) null else LinkState.Refused(RefuseReason.Protocol)
    }

    /**
     * Checks a request against Claudesk's limits before it is sent (a refusal here sends nothing). Returns null when it
     * may go. `scroll` is clamped at encoding rather than refused, as Claudesk clamps it.
     */
    fun check(request: Request): ErrorCode? =
        when (request) {
            is Request.Keys ->
                when {
                    request.keys.isEmpty() -> ErrorCode.BadRequest
                    request.keys.size > MAX_KEYS -> ErrorCode.TooLarge
                    request.keys.any { it.isEmpty() } -> ErrorCode.BadRequest
                    request.keys.any { it !in NAMED_KEYS && it.codePointCount(0, it.length) > MAX_TOKEN_CHARS } -> ErrorCode.TooLarge
                    else -> null
                }
            is Request.DeliverText -> if (utf8Bytes(request.text) > MAX_TEXT_BYTES) ErrorCode.TooLarge else null
            else -> null
        }

    fun utf8Bytes(s: String): Int = s.encodeToByteArray().size

    /** One request as its line (no trailing newline), `type` and `req_id` first, then the fields in the arch table's order. */
    fun encode(
        request: Request,
        reqId: String,
    ): String =
        buildJsonObject {
            put("type", request.type)
            put("req_id", reqId)
            when (request) {
                is Request.FocusWorkspace -> put("workspace_id", request.workspaceId)
                is Request.DeliverText -> {
                    put("workspace_id", request.workspaceId)
                    put("text", request.text)
                }
                is Request.SendPrompt -> put("workspace_id", request.workspaceId)
                is Request.RunCommand -> {
                    put("workspace_id", request.workspaceId)
                    put("command", request.command.wire)
                }
                is Request.Scroll -> {
                    put("workspace_id", request.workspaceId)
                    put("panel", request.panel.wire)
                    put("lines", request.lines.coerceIn(-SCROLL_CLAMP, SCROLL_CLAMP))
                }
                is Request.Keys -> {
                    put("workspace_id", request.workspaceId)
                    put("keys", buildJsonArray { request.keys.forEach { add(JsonPrimitive(it)) } })
                }
                is Request.Picker -> put("action", request.action.wire)
                Request.Activate, Request.NewWorkspace, Request.Unpair -> Unit
            }
        }.toString()

    /**
     * The pairing message (Claudesk §D), the only line a pairing connection may send. [code] and [phoneLabel] are
     * never logged.
     */
    fun encodePair(
        reqId: String,
        code: String,
        phoneLabel: String,
    ): String =
        buildJsonObject {
            put("type", "pair")
            put("req_id", reqId)
            put("code", code)
            put("phone_label", phoneLabel)
        }.toString()

    /** The heartbeat lines (no `req_id`: Claudesk answers a ping with a pong, not a `result`). */
    const val PING_LINE = """{"type":"ping"}"""
    const val PONG_LINE = """{"type":"pong"}"""

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
}

/** Messages from Claudesk. */
sealed interface Inbound {
    data class Hello(
        val protocol: Int,
        val claudeskVersion: String,
        /** `prod` or `dev` (a dev build paired for testing is shown as such). */
        val identity: String,
        /** The Wi-Fi listener's `host:port`, present only while Claudesk's network is trusted. */
        val lan: String?,
    ) : Inbound

    data class Workspaces(
        val items: List<WorkspaceItem>,
    ) : Inbound

    data class Status(
        val workspaceId: String,
        val displayState: DisplayState,
        val link: String?,
    ) : Inbound

    data class Focus(
        val claudeskActive: Boolean,
        val workspaceId: String?,
        val panel: Panel,
    ) : Inbound

    data class Result(
        val reqId: String?,
        val ok: Boolean,
        val error: LinkError?,
    ) : Inbound

    /** A `remote_session` command's outcome (M6), pushed once per accepted request, whose `req_id` it carries. */
    sealed interface RemoteSession : Inbound {
        val reqId: String
        val workspaceId: String

        data class On(
            override val reqId: String,
            override val workspaceId: String,
            /** Unchecked ([LinkProtocol.isSessionId]). Never logged. */
            val sessionId: String,
        ) : RemoteSession {
            override fun toString() = "On(reqId=$reqId, workspaceId=$workspaceId)" // never the ID
        }

        data class Failed(
            override val reqId: String,
            override val workspaceId: String,
            /** Plain words Claudesk wrote, or empty. Never logged. */
            val message: String,
        ) : RemoteSession
    }

    data object Ping : Inbound

    data object Pong : Inbound

    /** A `type` this phone doesn't know: ignored (a newer Claudesk). */
    data class Unknown(
        val type: String,
    ) : Inbound

    /** Not a JSON object with a string `type`, or a known message missing a required field. */
    data object Malformed : Inbound
}

data class WorkspaceItem(
    /** The filmstrip slot, 1–9; null from the 10th tile on (no ⌘⇧digit reaches it). */
    val slot: Int?,
    val workspaceId: String,
    val name: String,
    val displayState: DisplayState,
    val remote: Boolean,
    /** `claude` or `agy`. */
    val agent: String,
    /** What the workspace supports right now: a key whose command is absent is hidden (WP7). */
    val commands: Set<Command>,
)

/** Claudesk's filmstrip funnel (`displayStateFor`); anything else reads as [Unknown]. */
enum class DisplayState(
    val wire: String,
) {
    Idle("idle"),
    Running("running"),
    AwaitingInput("awaiting_input"),
    BackgroundWork("background_work"),
    Unknown("unknown"),
    ;

    companion object {
        fun of(s: String?): DisplayState = entries.firstOrNull { it.wire == s } ?: Unknown
    }
}

/** Where keys land in the center-stage workspace (`focus.panel`). */
enum class Panel(
    val wire: String,
) {
    Prompt("prompt"),
    Terminal("terminal"),
    Picker("picker"),
    Other("other"),
    ;

    companion object {
        fun of(s: String?): Panel = entries.firstOrNull { it.wire == s } ?: Other
    }
}

enum class Command(
    val wire: String,
) {
    Clear("clear"),
    SessionRestore("session_restore"),

    /** Front the workspace's Docs tab; listed only while it has one (Claudesk `959ca2c`, M5 WP8). */
    ShowDocs("show_docs"),

    /** Turn Remote Control on if it is off, then push the session's ID ([Inbound.RemoteSession]; M6). */
    RemoteSession("remote_session"),
    ;

    companion object {
        fun of(s: String): Command? = entries.firstOrNull { it.wire == s }
    }
}

enum class ScrollPanel(
    val wire: String,
) {
    Left("left"),
    Right("right"),
}

enum class PickerAction(
    val wire: String,
) {
    Up("up"),
    Down("down"),
    Enter("enter"),
    Cancel("cancel"),
}

/** Claudesk's error codes; one it adds later reads as [Other] (its `message` is still shown). */
enum class ErrorCode(
    val wire: String,
) {
    UnknownWorkspace("unknown_workspace"),
    SurfaceAbsent("surface_absent"),
    TooLarge("too_large"),
    BadRequest("bad_request"),
    Timeout("timeout"),
    PairingDeclined("pairing_declined"),
    NotInPairingMode("not_in_pairing_mode"),
    Internal("internal"),

    /** `remote_session` while the session has a question open: typing `/rc` would answer it (M6). */
    WaitingForAnswer("waiting_for_answer"),
    Other("other"),
    ;

    companion object {
        fun of(s: String?): ErrorCode = entries.firstOrNull { it.wire == s && it != Other } ?: Other
    }
}

data class LinkError(
    val code: ErrorCode,
    /** Plain words Claudesk wrote; the phone may show them. Never logged. */
    val message: String,
)

/** Requests the phone sends; each gets a `req_id` and is answered by one `result`. */
sealed class Request(
    val type: String,
) {
    /** The workspace a request names, if any (the `keys` hold after a `timeout` is per workspace). */
    open val workspace: String? get() = null

    data class FocusWorkspace(
        val workspaceId: String,
    ) : Request("focus_workspace") {
        override val workspace get() = workspaceId
    }

    /** Appends to the Prompt draft; never sends. */
    data class DeliverText(
        val workspaceId: String,
        val text: String,
    ) : Request("deliver_text") {
        override val workspace get() = workspaceId

        override fun toString() = "DeliverText(workspaceId=$workspaceId, bytes=${LinkProtocol.utf8Bytes(text)})" // never the text
    }

    data class SendPrompt(
        val workspaceId: String,
    ) : Request("send_prompt") {
        override val workspace get() = workspaceId
    }

    data class RunCommand(
        val workspaceId: String,
        val command: Command,
    ) : Request("run_command") {
        override val workspace get() = workspaceId
    }

    data class Scroll(
        val workspaceId: String,
        val panel: ScrollPanel,
        val lines: Int,
    ) : Request("scroll") {
        override val workspace get() = workspaceId
    }

    data class Keys(
        val workspaceId: String,
        val keys: List<String>,
    ) : Request("keys") {
        override val workspace get() = workspaceId
    }

    data class Picker(
        val action: PickerAction,
    ) : Request("picker")

    data object Activate : Request("activate")

    data object NewWorkspace : Request("new_workspace")

    data object Unpair : Request("unpair")
}
