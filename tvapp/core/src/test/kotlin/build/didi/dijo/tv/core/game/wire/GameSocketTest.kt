package build.didi.dijo.tv.core.game.wire

import build.didi.dijo.tv.core.game.GameLoader
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Phase
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.server.websocket.WebSockets
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

/** Phones over a real WebSocket (in-memory server): join, opt in, play a round, drop out. */
class GameSocketTest {
    private var now = 0L
    private val night = Night { now }
    private val hub = GameHub(night) { now }
    private val quiz = GameLoader.load("quiz", "# Quiz\nplayers: 2-4\n## guess\nprompt: Q\n- A\n- B (correct)\n## poll\n- X\n- Y")

    private fun withServer(test: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            install(WebSockets)
            routing { gameSocket(hub) }
        }
        test()
    }

    private suspend fun ApplicationTestBuilder.phone(): Phone =
        Phone(createClient { install(ClientWebSockets) }.webSocketSession(GAME_SOCKET_PATH))

    private class Phone(val ws: DefaultClientWebSocketSession) {
        suspend fun send(json: String) = ws.send(Frame.Text(json))

        /** Reads messages until one matches (states arrive often; earlier ones are skipped). */
        suspend fun await(what: String = "message", match: (JsonObject) -> Boolean): JsonObject = withTimeout(5_000) {
            while (true) {
                val frame = ws.incoming.receive() as? Frame.Text ?: continue
                val msg = Json.parseToJsonElement(frame.readText()).jsonObject
                if (match(msg)) return@withTimeout msg
            }
            @Suppress("UNREACHABLE_CODE") error(what)
        }

        suspend fun state(match: (JsonObject) -> Boolean) = await("state") { it.str("t") == "state" && match(it) }
    }

    @Test fun `a phone gets the state on connect, then joins`() = withServer {
        val ama = phone()
        ama.state { it["you"].toString() == "null" }
        ama.send("""{"t":"join","name":"Ama","character":{"color":"mint","shape":"ghost","face":"silly"}}""")
        val joined = ama.await { it.str("t") == "joined" }
        assertEquals("ama", joined["you"]!!.jsonObject.str("id"))
        ama.state { it["you"].toString() != "null" }
    }

    @Test fun `three phones play a round, and the watcher only learns the answer at the reveal`() = withServer {
        val (ama, leo, sam) = listOf(phone(), phone(), phone())
        for ((p, name) in listOf(ama to "Ama", leo to "Leo", sam to "Sam")) {
            p.send("""{"t":"join","name":"$name"}""")
            p.await { it.str("t") == "joined" }
        }
        hub.act { it.pickGame(quiz) }
        ama.send("""{"t":"optIn","playing":true}""")
        ama.state { it.game()?.get("players").toString() == """["ama"]""" } // Ama first: she drives
        leo.send("""{"t":"optIn","playing":true}""")
        sam.send("""{"t":"optIn","playing":false}""")
        ama.state { it.game()?.get("players").toString() == """["ama","leo"]""" && it.game()?.str("driver") == "ama" }

        leo.send("""{"t":"start"}""")
        assertEquals("NOT_THE_DRIVER", leo.await { it.str("t") == "refused" }.str("why"))
        ama.send("""{"t":"start"}""")
        sam.state { it.game()?.str("phase") == "round" }

        ama.send("""{"t":"answer","answer":{"choice":1}}""")
        leo.send("""{"t":"answer","answer":{"choice":0}}""")
        val locked = sam.state { it.round()?.str("state") == "locked" }
        assertFalse("pickedBy" in locked.toString(), "no picks before the reveal")
        assertFalse("\"correct\"" in locked.toString(), "no answer key before the reveal")

        ama.send("""{"t":"reveal"}""")
        val revealed = sam.state { it.round()?.str("state") == "reveal" }
        assertEquals("1", revealed.round()!!["reveal"]!!.jsonObject.str("correct"))
        assertEquals("""{"ama":1,"leo":0}""", revealed.game()!!["scores"].toString())

        sam.send("""{"t":"react","emoji":"🎉"}""")
        withTimeout(5_000) {
            while (!hub.act { n -> n.reactions.any { it.emoji == "🎉" && it.member == "sam" } }) kotlinx.coroutines.delay(10)
        }
    }

    @Test fun `a phone that drops shows as disconnected, and rejoins as itself`() = withServer {
        val ama = phone()
        ama.send("""{"t":"join","name":"Ama"}""")
        ama.await { it.str("t") == "joined" }
        ama.ws.close()
        // Away, but still here through the grace period (D42); then shown as disconnected.
        withTimeout(5_000) { while (!hub.act { it.isAway("ama") }) kotlinx.coroutines.delay(10) }
        assertTrue(hub.act { it.isConnected("ama") })
        now += Night.DROP_GRACE_MS
        hub.act { it.tick() }
        assertTrue(hub.act { !it.isConnected("ama") })

        val again = phone()
        again.send("""{"t":"join","name":"AMA"}""")
        again.await { it.str("t") == "joined" }
        assertTrue(hub.act { it.isConnected("ama") && it.everyone.size == 1 })
    }

    @Test fun `messages before joining, and nonsense, are answered without changing anything`() = withServer {
        val p = phone()
        p.send("""{"t":"start"}""")
        assertEquals("NOT_A_MEMBER", p.await { it.str("t") == "refused" }.str("why"))
        p.send("hello")
        p.await { it.str("t") == "error" }
        p.send("""{"t":"join","name":"   "}""")
        p.await { it.str("t") == "error" }
        assertEquals(0, hub.act { it.everyone.size })
        assertEquals(null, hub.act { it.session?.phase }.takeIf { it == Phase.ROUND })
    }

    private companion object {
        fun JsonObject.str(key: String) = this[key]?.takeIf { it.toString() != "null" }?.jsonPrimitive?.content
        fun JsonObject.game() = this["game"]?.takeIf { it.toString() != "null" }?.jsonObject
        fun JsonObject.round() = game()?.get("round")?.takeIf { it.toString() != "null" }?.jsonObject
    }
}
