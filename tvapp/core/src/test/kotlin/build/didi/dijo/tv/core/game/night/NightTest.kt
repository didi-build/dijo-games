package build.didi.dijo.tv.core.game.night

import build.didi.dijo.tv.core.game.GameLoader
import build.didi.dijo.tv.core.game.LoadedGame
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The D22 rules on a hand-driven clock: joining, opting in, driving, rounds, reactions. */
class NightTest {
    private var now = 0L
    private val night = Night { now }

    /** [id]'s phone drops and stays away past the grace period. */
    private fun gone(id: String) {
        night.disconnect(id)
        now += Night.DROP_GRACE_MS
        night.tick()
    }
    private fun choice(i: Int) = Json.parseToJsonElement("""{"choice":$i}""")
    private val ok = Outcome.Ok
    private fun refused(why: Refusal) = Outcome.Refused(why)

    private fun game(players: String = "2-4", rounds: String = TWO_ROUNDS): LoadedGame =
        GameLoader.load("g", "# Quiz\nplayers: $players\n$rounds")

    private fun joinAll(vararg names: String) = names.forEach { night.join(it, null).getOrThrow() }
    private val s get() = night.session!!

    // Joining the night

    @Test fun `the same name in any case or spacing is the same person`() {
        night.join("  Ama  ", Character("mint", "ghost", "silly"))
        val again = night.join("ama", null).getOrThrow()
        assertEquals(1, night.everyone.size)
        assertEquals("Ama", again.name)
        assertEquals(Character("mint", "ghost", "silly"), again.character)
    }

    @Test fun `a rejoin can change the character`() {
        night.join("Leo", Character("mint", "ghost", "silly"))
        night.join("Leo", Character("lime", "cat", "cool"))
        assertEquals(Character("lime", "cat", "cool"), night.member("leo")!!.character)
    }

    @Test fun `empty names and unknown characters are refused`() {
        assertTrue(night.join("   ", null).isFailure)
        assertTrue(night.join("Ama", Character("gold", "round", "happy")).isFailure)
        assertEquals(16, Night.cleanName("x".repeat(30))!!.length)
    }

    // Opting in

    @Test fun `picking a game asks everyone connected in-or-watch`() {
        joinAll("Ama", "Leo")
        gone("leo")
        assertEquals(ok, night.pickGame(game()))
        assertEquals(listOf("ama"), s.undecided)
        assertNull(s.roleOf("leo"))
    }

    @Test fun `the first to opt in drives`() {
        joinAll("Ama", "Leo", "Kwesi")
        night.pickGame(game())
        night.optIn("leo", true)
        night.optIn("ama", true)
        assertEquals("leo", s.driver)
        assertEquals(refused(Refusal.NOT_THE_DRIVER), night.start("ama"))
    }

    @Test fun `if the driver switches to watching, the next player drives`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("leo", true)
        night.optIn("ama", true)
        night.optIn("leo", false)
        assertEquals("ama", s.driver)
        assertEquals(WatchReason.CHOSE, s.watchReason("leo"))
    }

    @Test fun `if the driver disconnects, the next connected player drives`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("leo", true)
        night.optIn("ama", true)
        gone("leo")
        assertEquals("ama", s.driver)
        night.join("Leo", null)
        assertEquals("leo", s.driver)
    }

    @Test fun `arriving while the lobby is open asks you straight away`() {
        joinAll("Ama")
        night.pickGame(game())
        night.join("Leo", null)
        assertEquals(Role.UNDECIDED, s.roleOf("leo"))
    }

    @Test fun `arriving during a game makes you a watcher`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        night.join("Sam", null)
        assertEquals(Role.WATCHER, s.roleOf("sam"))
        assertEquals(WatchReason.LATE, s.watchReason("sam"))
        assertEquals(refused(Refusal.WRONG_PHASE), night.optIn("sam", true))
    }

    @Test fun `once the game is full, everyone else becomes a watcher`() {
        joinAll("A", "B", "C", "D")
        night.pickGame(game(players = "2-3"))
        night.optIn("a", true); night.optIn("b", true); night.optIn("c", true)
        assertEquals(Role.WATCHER, s.roleOf("d"))
        assertEquals(WatchReason.FULL, s.watchReason("d"))
        night.join("E", null)
        assertEquals(WatchReason.FULL, s.watchReason("e"))
    }

    @Test fun `the ninth player in an eight-player game is a watcher`() {
        joinAll(*Array(9) { "P$it" })
        night.pickGame(game(players = "3-8"))
        (0 until 9).forEach { night.optIn("p$it", true) }
        assertEquals(8, s.players.size)
        assertEquals(WatchReason.FULL, s.watchReason("p8"))
    }

    @Test fun `a full-game watcher can take a seat that frees up`() {
        joinAll("A", "B", "C")
        night.pickGame(game(players = "1-2"))
        night.optIn("a", true); night.optIn("b", true)
        night.optIn("a", false)
        night.optIn("c", true)
        assertEquals(listOf("b", "c"), s.players)
    }

    @Test fun `the game can't start with fewer players than it needs, and undecided people then watch`() {
        joinAll("Ama", "Leo")
        night.pickGame(game(players = "2-4"))
        night.optIn("ama", true)
        assertEquals(refused(Refusal.TOO_FEW_PLAYERS), night.start("ama"))
        night.join("Kwesi", null)
        night.optIn("leo", true)
        assertEquals(ok, night.start("ama"))
        assertEquals(WatchReason.LATE, s.watchReason("kwesi"))
    }

    // Rounds

    @Test fun `a full game - answers, reveal, points, next round, results`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        assertEquals(Phase.ROUND, s.phase)
        assertEquals(RoundState.OPEN, s.roundState)
        night.answer("ama", choice(1))
        assertEquals(RoundState.OPEN, s.roundState)
        night.answer("leo", choice(0))
        assertEquals(RoundState.LOCKED, s.roundState, "everyone answered")
        assertEquals(ok, night.reveal("ama"))
        assertEquals(mapOf("ama" to 1, "leo" to 0), s.scores)
        assertEquals(ok, night.next("ama"))
        assertEquals(1, s.roundIndex)
        night.reveal("ama")
        night.next("ama")
        assertEquals(Phase.RESULTS, s.phase)
        assertEquals(mapOf("ama" to 1, "leo" to 0), s.scores)
    }

    @Test fun `a timed round locks itself at its deadline`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        assertEquals(20_000L, s.deadline)
        now = 19_999; night.tick()
        assertEquals(RoundState.OPEN, s.roundState)
        now = 20_000; night.tick()
        assertEquals(RoundState.LOCKED, s.roundState)
        assertEquals(refused(Refusal.WRONG_PHASE), night.answer("leo", choice(0)))
    }

    @Test fun `an untimed round waits for answers or the driver`() {
        joinAll("Ama", "Leo")
        night.pickGame(game(rounds = "## poll\n- A\n- B"))
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        assertNull(s.deadline)
        now = 10_000_000; night.tick()
        assertEquals(RoundState.OPEN, s.roundState)
        assertEquals(ok, night.reveal("ama"))
        assertEquals(RoundState.REVEAL, s.roundState)
    }

    @Test fun `a disconnected player doesn't hold up the round`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        night.answer("ama", choice(1))
        gone("leo")
        assertEquals(RoundState.LOCKED, s.roundState)
    }

    @Test fun `a phone that sleeps a while is still here - the round waits and the driver keeps driving`() {
        joinAll("Ama", "Leo")
        night.pickGame(game(rounds = "## guess\ntimer: none\nprompt: Q1\n- A\n- B (correct)\n")) // untimed: only the grace period is at play
        night.optIn("leo", true); night.optIn("ama", true)
        night.start("leo")
        night.answer("ama", choice(1))
        night.disconnect("leo") // the screen went off
        now += Night.DROP_GRACE_MS - 1_000
        night.tick()
        assertTrue(night.isConnected("leo") && night.isAway("leo"))
        assertEquals(RoundState.OPEN, s.roundState) // not closed without them
        assertEquals("leo", s.driver)
        night.join("Leo", null) // woken: back, and nothing was lost
        assertFalse(night.isAway("leo"))
        now += 5_000
        night.tick()
        assertTrue(night.isConnected("leo"))
        assertEquals(ok, night.answer("leo", choice(0)))
    }

    @Test fun `watchers can't answer and only the driver moves the game on`() {
        joinAll("Ama", "Leo", "Sam")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true); night.optIn("sam", false)
        night.start("ama")
        assertEquals(refused(Refusal.NOT_A_PLAYER), night.answer("sam", choice(0)))
        assertEquals(refused(Refusal.NOT_THE_DRIVER), night.reveal("leo"))
        assertEquals(refused(Refusal.WRONG_PHASE), night.next("ama"))
    }

    @Test fun `the driver can end early, and a finished game can be replaced`() {
        joinAll("Ama", "Leo")
        night.pickGame(game())
        assertEquals(refused(Refusal.WRONG_PHASE), night.pickGame(game()), "a game is in its lobby")
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        assertEquals(ok, night.end("ama"))
        assertEquals(Phase.RESULTS, s.phase)
        assertEquals(ok, night.pickGame(game()))
        assertEquals(listOf("ama", "leo"), s.undecided, "play again asks everyone again")
    }

    @Test fun `the TV can always close the game`() {
        joinAll("Ama")
        night.pickGame(game())
        night.closeGame()
        assertNull(night.session)
    }

    @Test fun `an unplayable game can't be picked`() {
        assertEquals(refused(Refusal.INVALID), night.pickGame(game(rounds = "## draw\nprompt: Cat")))
    }

    // Reactions

    @Test fun `players and watchers react, someone still deciding doesn't, and spam is slowed down`() {
        joinAll("Ama", "Leo", "Sam", "Kojo")
        night.pickGame(game())
        night.optIn("ama", true); night.optIn("leo", true); night.optIn("sam", false)
        assertEquals(refused(Refusal.NOT_A_MEMBER), night.react("kojo", "🎉"), "Kojo hasn't said if he's in")
        assertEquals(refused(Refusal.INVALID), night.react("sam", "🍕"))
        assertEquals(ok, night.react("ama", "🤣"), "a player reacts too (D39)")
        assertEquals(ok, night.react("sam", "🎉"))
        now = 300
        assertEquals(refused(Refusal.TOO_SOON), night.react("sam", "👀"))
        now = 800
        assertEquals(ok, night.react("sam", "👀"))
        assertEquals(listOf("🤣", "🎉", "👀"), night.reactions.map { it.emoji })
        now = 5_500
        assertEquals(listOf("👀"), night.reactions.map { it.emoji }, "old ones float away")
    }

    @Test fun `every change bumps the revision, refusals don't`() {
        val r0 = night.revision
        night.join("Ama", null)
        val r1 = night.revision
        assertTrue(r1 > r0)
        night.start("ama")
        assertEquals(r1, night.revision)
    }

    private companion object {
        const val TWO_ROUNDS = """
## guess
prompt: Q1
- A
- B (correct)
## guess
prompt: Q2
timer: none
- C (correct)
- D
"""
    }
}
