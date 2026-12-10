package build.didi.dijo.tv.core.game.night

/** A player's character (D23): one of 6 colours, 5 shapes and 11 faces. */
data class Character(val color: String, val shape: String, val face: String) {
    val isValid get() = color in COLORS && shape in SHAPES && face in FACES

    companion object {
        /** Colour ids, in picker order. Hex values live with the UI (TV theme and phone CSS). */
        val COLORS = listOf("iris", "sky", "mint", "mango", "bubblegum", "lime")
        val SHAPES = listOf("round", "square", "ghost", "cat", "drop")
        val FACES = listOf("happy", "wink", "wow", "cool", "sleepy", "woozy", "silly", "kiss", "weary", "tired", "pleading")
        val DEFAULT = Character("iris", "round", "happy")
    }
}

/** The reactions a watcher can send (D22), in tray order. */
val REACTIONS = listOf("🤣", "💯", "🎉", "👎🏽", "👏🏽", "👀")
