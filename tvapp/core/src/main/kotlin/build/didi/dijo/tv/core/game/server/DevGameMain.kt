package build.didi.dijo.tv.core.game.server

import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.wire.GameHub
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Runs the game server on a desktop JVM, for the phone pages' end-to-end test and for trying
 * the phone pages in a browser: `./gradlew :core:runGame -Pport=8095`.
 *
 * The TV's remote is stood in for by dev-only routes (never in the app):
 * `POST /__dev/pick/{id}` picks a game, `POST /__dev/close` closes it, and `POST /__dev/timeup`
 * closes the open round's answers as its timer running out would (so a test needn't wait).
 */
fun main(args: Array<String>) {
    val phone = File(args.getOrElse(0) { "phone" })
    // One or more game folders, separated like a path (the catalog, plus test fixtures).
    val games = args.getOrElse(1) { "../games" }.split(File.pathSeparator).map(::File)
    val port = args.getOrElse(2) { "8095" }.toInt()
    val library = GameLibrary.fromFiles(
        games.flatMap { dir -> dir.listFiles { f -> f.isFile && f.name.endsWith(".md") }.orEmpty().toList() }.associate { it.name to it.readText() },
    )
    val hub = GameHub(Night(clock = System::currentTimeMillis), System::currentTimeMillis)
    hub.startTicker(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    val server = GameServer(phone, port, hub, extraRoutes = {
        post("/__dev/pick/{id}") {
            val game = library.byId(call.parameters["id"].orEmpty())
                ?: return@post call.respondText("no such game", status = HttpStatusCode.NotFound)
            call.respondText(hub.act { it.pickGame(game) }.toString())
        }
        post("/__dev/close") {
            hub.act { it.closeGame() }
            call.respondText("ok")
        }
        post("/__dev/timeup") {
            call.respondText(hub.act { n -> n.session?.driver?.let(n::reveal) }.toString())
        }
    })
    server.start()
    println("dijo game server on 0.0.0.0:$port: phone pages from $phone, ${library.playable.size} playable games from $games")
    library.all.filterNot { it.playable }.forEach { println("  not playable: ${it.id}: ${it.warnings.joinToString(" ")}") }
    Runtime.getRuntime().addShutdownHook(Thread { server.stop() })
    Thread.currentThread().join()
}
