package build.didi.dijo.tv.core.game.wire

import build.didi.dijo.tv.core.game.block.MostLikelySummary
import build.didi.dijo.tv.core.game.escape.EscapeTrack
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.night.Session
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The state one phone may see, built fresh from the night for that phone. This is the only
 * place game state becomes wire data, so the withholding rule lives here: a round's answer
 * key and who picked what appear only once the round is revealed.
 *
 * Shape (`t: "state"`): `you` (null before joining), `here` (everyone tonight),
 * `game` (null on the launcher), `now` (server time, for countdowns). At the results, a game
 * with "most likely" rounds also carries `verdicts` and `calledOut`.
 */
object PhoneView {
    fun of(night: Night, memberId: String?, now: Long): JsonObject = buildJsonObject {
        put("t", "state")
        put("now", now)
        val me = memberId?.let(night::member)
        val session = night.session
        put("you", me?.let { you(it, session) } ?: JsonNull)
        put("here", JsonArray(night.everyone.map(::member)))
        put("game", session?.let { game(it, me?.id) } ?: JsonNull)
    }

    private fun you(m: Member, s: Session?) = buildJsonObject {
        put("id", m.id)
        put("name", m.name)
        put("character", character(m.character))
        put("role", s?.roleOf(m.id)?.name?.lowercase())
        put("watchReason", s?.watchReason(m.id)?.name?.lowercase())
        put("driving", s != null && s.driver == m.id)
    }

    fun member(m: Member) = buildJsonObject {
        put("id", m.id)
        put("name", m.name)
        put("character", character(m.character))
        put("connected", m.connected)
    }

    fun character(c: Character) = buildJsonObject {
        put("color", c.color)
        put("shape", c.shape)
        put("face", c.face)
    }

    private fun game(s: Session, me: String?) = buildJsonObject {
        put("id", s.game.id)
        put("title", s.game.title)
        put("description", s.game.spec.description)
        putJsonArray("range") { add(JsonPrimitive(s.minPlayers)); add(JsonPrimitive(s.maxPlayers)) }
        put("phase", s.phase.name.lowercase())
        put("players", ids(s.players))
        put("watchers", ids(s.watchers))
        put("undecided", ids(s.undecided))
        put("driver", s.driver)
        put("round", if (s.phase == Phase.ROUND) round(s, me) else JsonNull)
        put("rounds", s.roundTotal)
        // A game that picks its questions (D32): its categories, and the ones chosen.
        if (s.game.pick != null && s.game.categories.isNotEmpty()) {
            put("categories", ids(s.game.categories))
            put("chosen", ids(s.game.categories.filter { it in s.categories }))
        }
        val track = TvState.escapeTrack(s)
        putJsonObject("scores") { (track?.positions ?: s.scores).forEach { (id, pts) -> put(id, pts) } }
        // An escape game (D36): the rooms, and everyone's place in the corridor (all public).
        if (s.game.isEscape) put("escape", buildJsonObject {
            put("rooms", ids(s.game.rooms))
            put("exit", EscapeTrack.exitFor(s.game.rooms.size))
            putJsonObject("positions") { track?.positions?.forEach { (id, p) -> put(id, p) } }
            put("ghosts", ids(track?.ghosts?.toList().orEmpty()))
            put("escaped", ids(track?.escaped.orEmpty()))
            putJsonObject("moves") { track?.moves?.forEach { (id, m) -> put(id, m) } }
            put("newGhosts", ids(track?.newGhosts?.toList().orEmpty()))
            put("revived", ids(track?.revived?.toList().orEmpty()))
            put("standings", ids(track?.standings.orEmpty()))
        })
        // "Most likely" verdicts, only at the end (each was already public at its reveal).
        val summary = if (s.phase == Phase.RESULTS) MostLikelySummary.of(s.revealed) else null
        put("verdicts", summary?.let { sm ->
            JsonArray(sm.verdicts.map { (c, winners) -> buildJsonObject { put("prompt", c.prompt); put("winners", ids(winners)) } })
        } ?: JsonNull)
        put("calledOut", summary?.let { sm ->
            JsonArray(sm.calledOut.map { (id, n) -> buildJsonObject { put("id", id); put("votes", n) } })
        } ?: JsonNull)
    }

    private fun round(s: Session, me: String?): JsonObject {
        val play = s.play!!
        return buildJsonObject {
            // Rounds as players count them (a vote shares its writing round's number).
            put("index", s.roundNumber(s.roundIndex) - 1)
            put("count", s.roundTotal)
            put("state", s.roundState.name.lowercase())
            // A timer inside the round (a hot-seat turn, a clue) shows in place of the round's.
            put("deadline", play.turnDeadline ?: s.deadline)
            put("question", play.questionViewFor(me, me != null && me in s.players))
            put("answered", ids(s.players.filter(play::hasAnswered)))
            put("yourAnswer", me?.let(play::ownAnswerView) ?: JsonNull)
            put("reveal", if (s.roundState == RoundState.REVEAL) play.revealView() else JsonNull)
            put("points", if (s.roundState == RoundState.REVEAL) JsonObject(play.points().mapValues { JsonPrimitive(it.value) }) else JsonNull)
        }
    }

    private fun ids(list: List<String>) = JsonArray(list.map(::JsonPrimitive))
}
