package build.didi.dijo.tv.core

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readAvailable
import java.io.File
import java.util.UUID

/**
 * Stand-in for Doot's blob API, which its static build lacks (spike S1). Phones offload big
 * relay values (drawings, photos, results) here. Same contract as S1's reference server,
 * which passed Doot's own Doodle Chain offload smoke test:
 *
 *   POST /api/rooms/{code}/blobs  raw body, allowed Content-Type, 1 byte..5 MiB -> {"url": ...}
 *   GET  /api/rooms/{code}/blobs/{uuid}.{ext}                                  -> the bytes
 *
 * Blobs live on disk ([root] = the app's cache dir on the TV), never in memory, and anything
 * older than [maxAgeMillis] is deleted by [cleanup] (called on start and on every upload).
 */
class BlobStore(
    private val root: File,
    private val maxBytes: Int = 5 * 1024 * 1024,
    private val maxAgeMillis: Long = 24 * 60 * 60 * 1000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    sealed interface PutResult {
        data class Stored(val url: String) : PutResult
        data class Rejected(val status: HttpStatusCode, val message: String) : PutResult
    }

    /** Store a blob, reading at most [maxBytes]+1 bytes from [read] (returns -1 at EOF). */
    suspend fun put(code: String, contentType: String?, read: suspend (ByteArray) -> Int): PutResult {
        val ext = TYPES[contentType?.substringBefore(';')?.trim()?.lowercase()]
            ?: return PutResult.Rejected(HttpStatusCode.BadRequest, "Unsupported blob type.")
        val dir = File(root, code).apply { mkdirs() }
        val id = "${UUID.randomUUID()}.$ext"
        val tmp = File(dir, ".$id.part")
        var total = 0L
        try {
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = read(buf); if (n < 0) break
                    total += n
                    if (total > maxBytes) return PutResult.Rejected(HttpStatusCode.PayloadTooLarge, "Blob is too large.")
                    out.write(buf, 0, n)
                }
            }
            if (total == 0L) return PutResult.Rejected(HttpStatusCode.BadRequest, "Empty blob.")
            check(tmp.renameTo(File(dir, id))) { "rename failed" }
        } finally {
            tmp.delete()
        }
        cleanup()
        return PutResult.Stored("/api/rooms/$code/blobs/$id")
    }

    /** The stored file and its content type, or null. [id] must already match [ID]. */
    fun get(code: String, id: String): Pair<File, String>? {
        val f = File(File(root, code), id)
        if (!f.isFile) return null
        val type = TYPES.entries.first { it.value == id.substringAfterLast('.') }.key
        return f to type
    }

    /** Delete blobs older than the max age, and empty room dirs. */
    fun cleanup() {
        val cutoff = now() - maxAgeMillis
        root.listFiles()?.forEach { room ->
            room.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
            if (room.isDirectory && room.list()?.isEmpty() == true) room.delete()
        }
    }

    companion object {
        val TYPES = mapOf("application/json" to "json", "image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp")
        val CODE = Regex("^[A-Za-z0-9]{4}$")
        val ID = Regex("^[0-9a-f-]{36}\\.(json|png|jpg|webp)$")
    }
}

/** Doot's API surface on the TV: session stub, blob API, and 404 for every other /api/ path. */
fun Route.dootApi(blobs: BlobStore) {
    route("/api") {
        // Doot's layout calls this on every page; `null` = not signed in, which suits the TV.
        get("/auth/get-session") { call.respondText("null", ContentType.Application.Json) }
        post("/rooms/{code}/blobs") {
            val code = call.parameters["code"]!!
            if (!BlobStore.CODE.matches(code)) return@post call.notFound()
            val channel = call.receiveChannel()
            val result = blobs.put(code, call.request.headers[HttpHeaders.ContentType]) { buf ->
                channel.readAvailable(buf, 0, buf.size)
            }
            when (result) {
                is BlobStore.PutResult.Stored -> call.respondText("""{"url":"${result.url}"}""", ContentType.Application.Json)
                is BlobStore.PutResult.Rejected -> call.respondText(result.message, status = result.status)
            }
        }
        get("/rooms/{code}/blobs/{id}") {
            val code = call.parameters["code"]!!; val id = call.parameters["id"]!!
            if (!BlobStore.CODE.matches(code) || !BlobStore.ID.matches(id)) return@get call.notFound()
            val (file, type) = blobs.get(code, id) ?: return@get call.respondText("Blob not found or expired.", status = HttpStatusCode.NotFound)
            call.response.header(HttpHeaders.CacheControl, "private, max-age=300")
            call.respondBytes(file.readBytes(), ContentType.parse(type))   // <= 5 MiB by construction
        }
        route("{rest...}") { handle { call.notFound() } }
    }
}

private suspend fun ApplicationCall.notFound() = respondText("not found", status = HttpStatusCode.NotFound)
