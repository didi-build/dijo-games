package build.didi.dijo.tv.core.launcher

/** A D-pad direction on the launcher's sticker wall. */
enum class Move { LEFT, RIGHT, UP, DOWN }

/**
 * Where the D-pad goes on the sticker wall (D34). The stickers look scattered, but they are read
 * as rows of two (left, right), in catalog order, so every press is predictable:
 * - Left/Right walk every game in order, wrapping at both ends.
 * - Down follows a column; past its bottom it continues at the top of the other column.
 * - Up follows a column; above the top row it leaves the wall (returns null), so the top bar
 *   (mute, updates) can take focus.
 */
object StickerWall {
    /** The sticker [move] lands on from [from], among [count] stickers; null when Up leaves the top row. */
    fun next(from: Int, count: Int, move: Move): Int? {
        require(count > 0 && from in 0 until count)
        val col = from % 2
        return when (move) {
            Move.RIGHT -> (from + 1) % count
            Move.LEFT -> (from - 1 + count) % count
            Move.DOWN -> when {
                from + 2 < count -> from + 2
                count == 1 -> 0
                else -> 1 - col // the top of the other column
            }
            Move.UP -> if (from >= 2) from - 2 else null
        }
    }
}
