package build.didi.dijo.tv.core.game.wire

import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Owns the night for everyone: phones (through [connect]/[receive]/[disconnect]) and the TV
 * (through [act] and [revision]). Every call runs under one lock, and after any change each
 * phone is sent its own fresh [PhoneView]. Phones are always sent whole states, so a phone
 * that missed one simply gets the next.
 */
class GameHub(val night: Night, private val clock: () -> Long) {
    private val lock = Mutex()
    private val connections = linkedMapOf<Long, Connection>()
    private var nextId = 0L
    private var sentRevision = -1L
    private val _revision = MutableStateFlow(night.revision)

    /** The night's revision after each change: the TV redraws when this moves. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private class Connection(val out: SendChannel<String>) {
        var member: String? = null
        /** The last view sent, without its clock: an unchanged view isn't sent again. */
        var lastView: String? = null
    }

    /** A phone connected; [out] receives its messages. Returns the connection id. */
    suspend fun connect(out: SendChannel<String>): Long = lock.withLock {
        val id = nextId++
        connections[id] = Connection(out)
        out.trySend(PhoneView.of(night, null, clock()).toString())
        id
    }

    suspend fun receive(connection: Long, text: String) = lock.withLock {
        val conn = connections[connection] ?: return@withLock
        val message = PhoneMessage.parse(text)
        if (message == null) {
            conn.out.trySend(error("Didn't understand that message."))
            return@withLock
        }
        if (message is PhoneMessage.Join) {
            night.join(message.name, message.character)
                .onSuccess { member ->
                    conn.member = member.id
                    conn.out.trySend(buildJsonObject { put("t", "joined"); put("you", PhoneView.member(member)) }.toString())
                }
                .onFailure { conn.out.trySend(error(it.message ?: "Couldn't join.")) }
        } else {
            val me = conn.member
            val outcome = if (me == null) Outcome.Refused(Refusal.NOT_A_MEMBER) else when (message) {
                is PhoneMessage.OptIn -> night.optIn(me, message.playing)
                is PhoneMessage.Answer -> night.answer(me, message.answer)
                is PhoneMessage.React -> night.react(me, message.emoji)
                is PhoneMessage.Categories -> night.chooseCategories(me, message.chosen)
                PhoneMessage.Start -> night.start(me)
                PhoneMessage.Reveal -> night.reveal(me)
                PhoneMessage.Next -> night.next(me)
                PhoneMessage.End -> night.end(me)
                is PhoneMessage.Join -> error("handled above")
            }
            if (outcome is Outcome.Refused) {
                conn.out.trySend(buildJsonObject { put("t", "refused"); put("why", outcome.why.name) }.toString())
            }
        }
        publishIfChanged()
    }

    /** A phone's socket closed. The member stays tonight, shown as disconnected until they return. */
    suspend fun disconnect(connection: Long) = lock.withLock {
        val gone = connections.remove(connection) ?: return@withLock
        val member = gone.member ?: return@withLock
        if (connections.values.none { it.member == member }) night.disconnect(member)
        publishIfChanged()
    }

    /** The TV acts on the night (pick a game, close it) or reads it, under the same lock. */
    suspend fun <T> act(block: (Night) -> T): T = lock.withLock {
        val result = block(night)
        publishIfChanged()
        result
    }

    /** Drives timed rounds: checks the clock every [everyMs] until [scope] ends. */
    fun startTicker(scope: CoroutineScope, everyMs: Long = 250): Job = scope.launch {
        while (isActive) {
            delay(everyMs)
            act { it.tick() }
        }
    }

    private fun publishIfChanged() {
        if (night.revision == sentRevision) return
        sentRevision = night.revision
        val now = clock()
        // Most changes matter to every phone; some (a stroke of a drawing) only to the TV.
        for (c in connections.values) {
            val view = PhoneView.of(night, c.member, now)
            val withoutClock = kotlinx.serialization.json.JsonObject(view - "now").toString()
            if (withoutClock == c.lastView) continue
            c.lastView = withoutClock
            c.out.trySend(view.toString())
        }
        _revision.value = night.revision
    }

    private fun error(message: String) = buildJsonObject { put("t", "error"); put("message", message) }.toString()
}
