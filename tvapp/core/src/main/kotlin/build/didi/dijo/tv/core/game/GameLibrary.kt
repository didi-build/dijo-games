package build.didi.dijo.tv.core.game

import java.io.File

/**
 * The games on this TV: every `*.md` file, its id the file name without `.md`. Games that
 * can't be played yet (an unsupported block) are kept in [all] with their reasons, and
 * left out of [playable], which is what the launcher shows.
 */
class GameLibrary(val all: List<LoadedGame>) {
    val playable: List<LoadedGame> get() = all.filter { it.playable }
    fun byId(id: String): LoadedGame? = all.firstOrNull { it.id == id }

    companion object {
        fun fromFiles(files: Map<String, String>): GameLibrary = GameLibrary(
            files.entries.map { (name, md) -> GameLoader.load(name.removeSuffix(".md"), md) }.sortedBy { it.title.lowercase() },
        )

        fun fromDir(dir: File): GameLibrary = fromFiles(
            dir.listFiles { f -> f.isFile && f.name.endsWith(".md") }.orEmpty().associate { it.name to it.readText() },
        )
    }
}
