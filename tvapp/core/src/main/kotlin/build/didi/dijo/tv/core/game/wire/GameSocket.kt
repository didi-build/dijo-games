package build.didi.dijo.tv.core.game.wire

import io.ktor.server.routing.Route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Path phones connect to. */
const val GAME_SOCKET_PATH = "/ws"

/**
 * The phones' WebSocket: frames in go to the [hub], messages out come from it. Needs the
 * WebSockets plugin installed on the application.
 */
fun Route.gameSocket(hub: GameHub) {
    webSocket(GAME_SOCKET_PATH) {
        val out = Channel<String>(capacity = 64)
        val id = hub.connect(out)
        val sender = launch { for (text in out) send(Frame.Text(text)) }
        try {
            for (frame in incoming) if (frame is Frame.Text) hub.receive(id, frame.readText())
        } finally {
            hub.disconnect(id)
            out.close()
            sender.cancel()
        }
    }
}
