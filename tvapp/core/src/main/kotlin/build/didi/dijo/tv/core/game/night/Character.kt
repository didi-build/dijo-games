package build.didi.dijo.tv.core.game.night

/** A player's character (D23): one of 6 colours, 5 shapes and 10 faces (D35). */
data class Character(val color: String, val shape: String, val face: String) {
    val isValid get() = color in COLORS && shape in SHAPES && face in FACES

    /** The same character with a retired face (D35) swapped for the one that replaced it. */
    fun migrated() = RETIRED_FACES[face]?.let { copy(face = it) } ?: this

    companion object {
        /** Colour ids, in picker order. Hex values live with the UI (TV theme and phone CSS). */
        val COLORS = listOf("iris", "sky", "mint", "mango", "bubblegum", "lime")
        val SHAPES = listOf("round", "square", "ghost", "cat", "drop")
        val FACES = listOf("happy", "wink", "wow", "cool", "sleepy", "woozy", "silly", "kiss", "suspicious", "pleading")
        /** Faces taken out in D35, and what a phone that still remembers one gets instead. */
        val RETIRED_FACES = mapOf("tired" to "sleepy", "weary" to "suspicious")
        val DEFAULT = Character("iris", "round", "happy")
    }
}

/** The reactions a watcher can send (D22), in tray order. */
val REACTIONS = listOf("🤣", "💯", "🎉", "👎🏽", "👏🏽", "👀")
