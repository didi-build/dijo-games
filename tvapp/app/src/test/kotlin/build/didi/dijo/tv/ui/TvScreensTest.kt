package build.didi.dijo.tv.ui

import build.didi.dijo.tv.core.game.escape.CodeContent
import build.didi.dijo.tv.core.game.escape.LockPlay
import build.didi.dijo.tv.core.game.escape.LockType
import build.didi.dijo.tv.core.game.escape.RoomQuestion
import build.didi.dijo.tv.core.game.escape.RunContent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.tutorial.Tutorials
import build.didi.dijo.tv.ui.preview.LocalNarrator
import build.didi.dijo.tv.ui.preview.Narrator
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Drives the TV screens with D-pad keys on a 1080p TV-sized screen, fed by a real night (the
 * core rules and a real game file), and saves what they draw to build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Plain Application: the real one starts the update engine, which has no place in a screen test.
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class TvScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val out = File(System.getProperty("screensDir") ?: "build/screens").apply { mkdirs() }
    // The catalog, then test-only games (D31) whose round types the screens still draw.
    private val games: List<LoadedGame> = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable +
        GameLibrary.fromDir(File(System.getProperty("fixturesDir") ?: "../fixtures/games")).playable +
        GameLibrary.fromFiles(
            mapOf(
                "hot-takes.md" to "# Hot Takes\ndescription: Say what you really think. No right answers, just the room.\nplayers: 2-12\n## poll\nprompt: Cats or dogs?\n- Cats\n- Dogs",
                "everyone.md" to "# Everyone In\ndescription: The whole room plays.\nplayers: 2-16\n## poll\nprompt: Q\n- A\n- B",
                "big-quiz.md" to "# The Big Quiz\ndescription: For bigger groups.\nplayers: 5-12\ncolor: lime\n## guess\nprompt: Q\n- A (correct)\n- B",
            ),
        ).playable

    private var now = 1_000_000L
    private val night = Night { now }
    private var tv by mutableStateOf(TvState.EMPTY)
    private val picked = mutableListOf<String>()
    private var closed = 0
    private var musicToggles = 0
    private val voice = mutableListOf<Boolean>()

    /** Hands the night's new state to the screens, on the UI thread, as the app does. */
    private fun refresh() {
        val next = TvState.of(night)
        compose.runOnUiThread { tv = next }
        settle()
    }

    /**
     * Lets state changes reach the screen. The screens have endless animations (the lobby's
     * bobbing), so the test steps time itself; with a hand-driven clock, state changes must be
     * flushed explicitly before the frame that draws them.
     */
    private fun settle(ms: Long = 100) {
        compose.runOnUiThread { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(ms)
    }
    private fun pick(i: Int) = Json.parseToJsonElement("""{"choice":$i}""")
    private val trivia get() = games.first { it.id == "trivia-night" }

    private fun show(narrator: Narrator? = null, intro: Boolean = false) = compose.also { it.mainClock.autoAdvance = false }.setContent {
        CompositionLocalProvider(LocalNarrator provides narrator) { TvApp(
            tv = tv, games = games, joinUrl = "http://192.168.1.24:8090/", joinAddress = "192.168.1.24:8090",
            now = now, musicOn = true, update = UpdateUi("Check for updates", null),
            actions = TvActions(
                onPlay = { picked += it.id; night.pickGame(it); refresh() },
                onClose = { closed++; night.closeGame(); refresh() },
                onPlayAgain = { night.closeGame(); night.pickGame(it); refresh() },
                onToggleMusic = { musicToggles++ }, onCheckUpdates = {}, onInstallUpdate = {},
                onVoice = { voice += it },
            ),
            intro = intro,
        ) }
    }

    private fun save(name: String, wait: Long = 1500) {
        settle(wait)
        // captureToImage() waits for a hardware frame that never comes under Robolectric, so
        // draw the window's views into a bitmap in software instead.
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bmp)) }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun joinFour() {
        night.join("Ama", Character("iris", "cat", "happy"))
        night.join("Kwesi", Character("sky", "square", "cool"))
        night.join("Leo", Character("mint", "ghost", "silly"))
        night.join("Maya", Character("mango", "round", "pleading"))
    }

    @Test fun `launcher - browse the sticker wall, music, pick a game`() {
        joinFour()
        refresh()
        show()
        save("1-launcher")
        val root = compose.onRoot()
        fun selected() = compose.onNodeWithTag("sticker-selected").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()
        check(selected() == games[0].title)
        compose.onAllNodesWithContentDescription(games[0].title).assertCountEquals(2) // the hero logo and its sticker

        // Right walks the games in order; Down follows a column (D34).
        root.performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        check(selected() == games[1].title) { "Right should select the next game, got ${selected()}" }
        root.performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        check(selected() == games[3].title) { "Down should go two on, got ${selected()}" }
        save("2-launcher-next-game")

        // Up from the top row reaches the top bar: the music button.
        root.performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.DirectionUp) }
        settle()
        compose.onNodeWithTag("music").assertIsFocused()
        root.performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        check(musicToggles == 1) { "OK on the music button should toggle music, got $musicToggles" }
        save("3-launcher-music")

        // Down returns to the wall, where OK picks the selected game.
        root.performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        compose.onNodeWithTag("sticker-wall").assertIsFocused()
        root.performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        check(picked == listOf(games[1].id)) { "OK on the wall should pick the selected game, got $picked" }
        check(night.session?.phase == Phase.LOBBY)
    }

    @Test fun `a game from the lobby to the results`() {
        joinFour()
        night.join("Sam", Character("bubblegum", "drop", "kiss"))
        night.pickGame(trivia)
        night.optIn("kwesi", true); night.optIn("ama", true); night.optIn("leo", true); night.optIn("sam", false)
        refresh()
        show()
        save("4-lobby")
        compose.onAllNodesWithText("Kwesi starts it from their phone").onFirst().assertExists() // the ticker

        night.start("kwesi")
        night.answer("ama", pick(1)); night.answer("leo", pick(0))
        now += 6_000
        refresh()
        save("5-guess-open")
        compose.onNodeWithTag("game-stage").assertExists()
        compose.onAllNodesWithText("✓").assertCountEquals(2) // two ticks in the players' strip

        night.answer("kwesi", pick(1))
        night.reveal("kwesi")
        night.react("sam", "🎉")
        refresh()
        compose.onNodeWithText("It's ", substring = true).assertExists() // the banner says the answer
        compose.onNodeWithTag("answer-right").assertExists()
        save("6-guess-reveal")

        // Round 3 is a poll: skip ahead to it and reveal the split.
        night.next("kwesi"); night.reveal("kwesi"); night.next("kwesi")
        night.answer("ama", pick(0)); night.answer("leo", pick(0)); night.answer("kwesi", pick(2))
        night.reveal("kwesi")
        refresh()
        save("7-poll-reveal")

        // Back mid-game asks first.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithText("Leave this game?").assertExists()
        save("8-leave-confirm")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // "Keep playing" has focus
        settle()
        check(closed == 0)

        night.end("kwesi")
        refresh()
        settle(6_000) // everyone drops in, then the winner's banner
        save("9-results")
        compose.onNodeWithText("Play again").assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // "Play again" has focus
        settle()
        check(night.session?.phase == Phase.LOBBY) { "Play again should reopen the lobby" }
    }

    /** A big night: how the launcher's "here tonight" row and the lobby cope with many people. */
    @Test fun `a crowded night - launcher and lobby`() {
        val names = listOf("Ama", "Kwesi", "Leo", "Maya", "Sam", "Efua", "Kojo", "Nana", "Zoe", "Ben", "Abena", "Yaw", "Ivy", "Tom", "Esi", "Kofi")
        names.forEachIndexed { i, n ->
            night.join(n, Character(Character.COLORS[i % 6], Character.SHAPES[i % 5], Character.FACES[i % Character.FACES.size]))
        }
        refresh()
        show()
        save("10-crowded-launcher")
        compose.onNodeWithText("+10").assertExists() // 16 here: 6 faces, then "+10"
        night.pickGame(trivia)
        names.take(12).forEach { night.optIn(it.lowercase(), true) }
        refresh()
        save("11-crowded-lobby-12")
        night.closeGame()
        night.pickGame(games.first { it.id == "everyone" })
        names.forEach { night.optIn(it.lowercase(), true) }
        refresh()
        save("12-crowded-lobby-16")
        // In the game, the strip fits all 16 and the watch code is never pushed off the screen.
        night.start("ama")
        refresh()
        save("12b-crowded-game-16")
        val screen = compose.onNodeWithTag("player-strip").fetchSemanticsNode().boundsInRoot
        val qr = compose.onNodeWithTag("watch-qr").fetchSemanticsNode().boundsInRoot
        check(qr.right <= screen.right && qr.width > 50f) { "watch code cut off: $qr in $screen" }
    }

    /** Wave 1: "most likely to", from voting to the verdicts, with a self-vote and a tie. */
    /** A small group's vote: three big nominee cards fill the stage, not a corner of it. */
    @Test fun `most likely to - three players vote`() {
        joinFour()
        night.pickGame(games.first { it.id == "most-likely-to" })
        listOf("ama", "kwesi", "leo").forEach { night.optIn(it, true) }
        night.start("ama")
        fun write(who: String, vararg t: String) = night.answer(who, Json.parseToJsonElement(t.joinToString(",", """{"texts":[""", "]}") { "\"$it\"" }))
        write("ama", "cry at a wedding", "adopt five cats"); write("kwesi", "sleep through an alarm", "win a dance-off"); write("leo", "eat dessert first", "talk to plants")
        refresh()
        show()
        save("16b-ml-three-vote")
        listOf("Ama", "Kwesi", "Leo").forEach { compose.onAllNodesWithText(it).onFirst().assertExists() }
    }

    @Test fun `most likely to - voting, reveal, verdicts`() {
        joinFour()
        night.join("Sam", Character("bubblegum", "drop", "kiss"))
        night.join("Kojo", Character("lime", "square", "wink"))
        val ml = games.first { it.id == "most-likely-to" }
        night.pickGame(ml)
        listOf("ama", "kwesi", "leo", "maya", "sam", "kojo").forEach { night.optIn(it, true) }
        night.start("ama")
        // The Input round first. The same prompt written twice is played once, as round 1.
        fun write(who: String, vararg t: String) = night.answer(who, Json.parseToJsonElement(t.joinToString(",", """{"texts":[""", "]}") { "\"$it\"" }))
        write("ama", "cry at a TV advert", "Cry at a TV advert!")
        write("kwesi", "cry at a tv advert", "CRY AT A TV ADVERT")
        refresh()
        show()
        save("12b-ml-input")
        compose.onNodeWithText("Everyone writes", substring = true).assertExists()
        compose.onAllNodesWithText("Written ✓").assertCountEquals(2)
        night.reveal("ama") // the driver closes the writing early: round 1 opens
        fun vote(who: String, whom: String) = night.answer(who, Json.parseToJsonElement("""{"choice":"$whom"}"""))
        vote("ama", "kojo"); vote("leo", "kojo"); vote("maya", "kojo")
        refresh()
        save("13-ml-voting")
        compose.onNodeWithText("Who's most likely to cry at a TV advert?").assertExists()

        vote("sam", "maya"); vote("kwesi", "kwesi"); vote("kojo", "maya")
        night.reveal("ama")
        refresh()
        save("14-ml-reveal")
        compose.onNodeWithText("The room has spoken", substring = true).assertExists()
        compose.onNodeWithText("Kwesi picked Kwesi. Respect.").assertExists()

        // Round 2 ends in a tie; then straight to the verdicts.
        night.next("ama")
        vote("ama", "leo"); vote("leo", "sam")
        night.reveal("ama")
        refresh()
        save("15-ml-tie")
        compose.onNodeWithText("The room has spoken: Leo & Sam!").assertExists()
        night.end("ama")
        refresh()
        settle(6_000) // everyone drops in, then the winner's banner
        save("16-ml-verdicts")
        compose.onNodeWithText("Most called out is…").assertExists()
        compose.onNodeWithTag("winner-banner").assertExists()
        compose.onAllNodesWithText("vote", substring = true).onFirst().assertExists() // votes, not points
    }

    /** Wave 2a: Hivemind (typing, the hive's answer) and Quip Clash (anonymous vote, who wrote what). */
    @Test fun `hivemind and quip clash - typing, reveals, results`() {
        joinFour()
        night.join("Sam", Character("bubblegum", "drop", "kiss"))
        fun text(who: String, t: String) = night.answer(who, Json.parseToJsonElement("""{"text":"$t"}"""))
        night.pickGame(games.first { it.id == "hivemind" })
        listOf("ama", "kwesi", "leo", "maya", "sam").forEach { night.optIn(it, true) }
        night.start("ama")
        text("ama", "Batteries"); text("kwesi", "the batteries!")
        refresh()
        show()
        save("17-hive-typing")
        compose.onAllNodesWithText("Written ✓").assertCountEquals(2)
        text("leo", "Rubber bands"); text("maya", "rubber bands"); text("sam", "Takeaway menus")
        night.reveal("ama")
        refresh()
        save("18-hive-reveal")
        compose.onNodeWithText("The hive says", substring = true).assertExists()
        compose.onNodeWithText("Batteries").assertExists()

        night.closeGame()
        night.pickGame(games.first { it.id == "quip-clash" })
        listOf("ama", "kwesi", "leo", "maya", "sam").forEach { night.optIn(it, true) }
        night.start("ama")
        night.reveal("ama") // nobody writes a prompt: the file's own are played
        text("ama", "Do you mind if my mum joins?"); text("kwesi", "I've already named our kids"); text("leo", "Is that your real face?")
        text("maya", "I don't really like music"); text("sam", "So what's your credit score?")
        refresh()
        save("19-quip-vote")
        compose.onNodeWithTag("banner").assertExists()
        compose.onNodeWithText("Vote on your phone", substring = true).assertExists()
        val vote = night.session!!.play as build.didi.dijo.tv.core.game.block.QuipVotePlay
        val kids = vote.entries.indexOfFirst { it.author == "kwesi" }
        val mum = vote.entries.indexOfFirst { it.author == "ama" }
        listOf("ama", "leo", "maya").forEach { night.answer(it, Json.parseToJsonElement("""{"choice":$kids}""")) }
        listOf("kwesi", "sam").forEach { night.answer(it, Json.parseToJsonElement("""{"choice":$mum}""")) }
        night.reveal("ama")
        refresh()
        save("20-quip-reveal")
        compose.onNodeWithText("Kwesi takes the round!").assertExists()
        night.end("ama")
        refresh()
        settle(6_000) // everyone drops in, then the winner's banner
        save("21-quip-results")
        compose.onNodeWithText("★ 3 pts").assertExists() // not "3 of 0 right"
    }

    /** Wave 2b: Fib Finder, Mad Libs and Split the Room, from the vote to the reveal. */
    @Test fun `fib finder, mad libs and split the room - votes and reveals`() {
        joinFour()
        val everyone = listOf("ama", "kwesi", "leo", "maya")
        fun send(who: String, json: String) = night.answer(who, Json.parseToJsonElement(json))
        fun startGame(id: String) {
            night.closeGame()
            night.pickGame(games.first { it.id == id })
            everyone.forEach { night.optIn(it, true) }
            night.start("ama")
        }

        startGame("fib-finder")
        send("ama", """{"text":"goldfish"}"""); send("kwesi", """{"text":"sock"}"""); send("leo", """{"text":"cactus"}"""); send("maya", """{"text":"parrot"}""")
        refresh()
        show()
        save("22-fib-vote")
        compose.onNodeWithTag("banner").assertExists()
        compose.onNodeWithText("Vote on your phone", substring = true).assertExists()
        val fib = night.session!!.play as build.didi.dijo.tv.core.game.block.FibVotePlay
        val goldfish = fib.entries.indexOfFirst { it.text == "goldfish" }
        send("ama", """{"choice":${fib.truthIndex}}"""); send("kwesi", """{"choice":$goldfish}"""); send("leo", """{"choice":$goldfish}"""); send("maya", """{"choice":${fib.truthIndex}}""")
        night.reveal("ama")
        refresh()
        save("23-fib-reveal")
        compose.onNodeWithText("The truth: ", substring = true).assertExists()
        compose.onNodeWithText("✓ guinea pig").assertExists() // the truth, ticked

        startGame("mad-libs")
        val words = mapOf("ama" to listOf("goose", "fish fingers", "moonwalk"), "kwesi" to listOf("grandma", "candles", "yodel"), "leo" to listOf("octopus", "samosas", "apologise"), "maya" to listOf("DJ", "rings", "crawl"))
        words.forEach { (who, w) -> send(who, """{"values":{"animal":"${w[0]}","food":"${w[1]}","verb":"${w[2]}"}}""") }
        refresh()
        save("24-madlib-vote")
        compose.onNodeWithText("At my wedding…").assertExists()
        val story = night.session!!.play as build.didi.dijo.tv.core.game.block.QuipVotePlay
        val goose = story.entries.indexOfFirst { it.author == "ama" }
        val grandma = story.entries.indexOfFirst { it.author == "kwesi" }
        listOf("kwesi", "leo", "maya").forEach { send(it, """{"choice":$goose}""") }
        send("ama", """{"choice":$grandma}""")
        night.reveal("ama")
        refresh()
        save("25-madlib-reveal")
        compose.onNodeWithText("Ama takes the round!").assertExists()

        startGame("split-the-room")
        val dilemmas = mapOf("ama" to "shave your head", "kwesi" to "eat a live spider", "leo" to "move to Antarctica", "maya" to "never use your phone")
        dilemmas.forEach { (who, x) -> send(who, """{"values":{"x":"$x"}}""") }
        val split = night.session!!.play as build.didi.dijo.tv.core.game.block.SplitVotePlay
        fun idx(who: String) = split.entries.indexOfFirst { it.author == who }
        val yes = mapOf("ama" to setOf("leo", "maya"), "kwesi" to setOf("ama"), "leo" to setOf("ama", "maya"), "maya" to setOf("leo"))
        everyone.forEach { voter ->
            val votes = everyone.filter { it != voter }.joinToString(",") { "\"${idx(it)}\":\"${if (it in yes.getValue(voter)) "yes" else "no"}\"" }
            send(voter, """{"votes":{$votes}}""")
        }
        refresh()
        save("26-split-voted")
        night.reveal("ama")
        refresh()
        save("27-split-reveal")
        compose.onNodeWithText("How the room split").assertExists()
        compose.onNodeWithText("Closer to 50/50 scores more: up to 3 points").assertExists()
    }

    /** Wave 3 (D31): Wavelength, Imposter and Heads Up, step by step. Nothing secret shows before its reveal. */
    @Test fun `wavelength, imposter and heads up - turns, secrets and reveals`() {
        joinFour()
        fun js(t: String) = Json.parseToJsonElement(t)
        fun everyone() = listOf("ama", "kwesi", "leo", "maya").forEach { night.optIn(it, true) }

        // Wavelength: Ama gives the clue; the target appears only at the reveal.
        night.pickGame(games.first { it.id == "wavelength" }); everyone(); night.start("ama")
        refresh()
        show()
        save("28-wl-clue")
        compose.onNodeWithText("Ama is thinking of a clue").assertExists()
        night.answer("ama", js("""{"text":"A cup of tea"}"""))
        val target = (night.session!!.play as build.didi.dijo.tv.core.game.block.WavelengthGuessPlay).target
        night.answer("kwesi", js("""{"dial":$target}"""))
        night.answer("leo", js("""{"dial":${(target + 9).coerceAtMost(100)}}"""))
        refresh()
        save("29-wl-guess")
        compose.onNodeWithText("Ama's clue: \u201CA cup of tea\u201D").assertExists()
        compose.onNodeWithText("2 of 3 dials set").assertExists()
        compose.onNodeWithText("+", substring = true).assertDoesNotExist() // nobody's dial shows before the reveal
        night.answer("maya", js("""{"dial":${if (target > 50) 5 else 95}}"""))
        night.reveal("ama")
        refresh()
        save("30-wl-reveal")
        compose.onNodeWithText("Ama scores the average: +", substring = true).assertExists()

        // Imposter (D41): everyone writes at once (clues hidden until the round closes), talk, a second round, vote, caught, steal.
        night.closeGame()
        night.pickGame(games.first { it.id == "imposter" }); everyone(); night.start("ama")
        val first = night.session!!.play as build.didi.dijo.tv.core.game.block.ImposterCluePlay
        val imp = first.imposterCase.imposter!!
        val secret = first.content.case.word
        val clues = mutableListOf("gravy", "roast", "crispy", "Christmas", "oven", "feathers", "carve", "golden")
        fun say(who: String) { night.answer(who, js("""{"text":"${clues.removeAt(0)}"}""")) }
        val order = first.imposterCase.order
        say(order[0]); say(order[1])
        refresh()
        save("31-imp-clues")
        compose.onNodeWithText("Everyone, write a clue!").assertExists()
        compose.onNodeWithText("gravy").assertDoesNotExist() // hidden until everyone's in
        compose.onNodeWithText(secret).assertDoesNotExist() // the word never shows on the TV
        say(order[2]); say(order[3])
        refresh()
        save("32-imp-talk")
        compose.onNodeWithText("Talk it over!").assertExists()
        night.next("ama"); order.forEach(::say)
        refresh()
        save("32b-imp-every-clue")
        // Every clue from both rounds is on the TV, the long ones and the last ones too.
        listOf("gravy", "Christmas", "oven", "golden").forEach { compose.onNodeWithText(it, substring = true).assertExists() }
        night.next("ama")
        val others = listOf("ama", "kwesi", "leo", "maya").filter { it != imp }
        others.take(2).forEach { night.answer(it, js("""{"choice":"$imp"}""")) }
        refresh()
        save("33-imp-vote")
        compose.onNodeWithText("Who's the imposter?").assertExists()
        night.answer(others[2], js("""{"choice":"$imp"}"""))
        night.answer(imp, js("""{"choice":"${others[0]}"}"""))
        refresh()
        save("34-imp-caught")
        compose.onNodeWithText("CAUGHT!").assertExists()
        compose.onNodeWithText(secret).assertDoesNotExist()
        night.answer(imp, js("""{"text":"${secret.lowercase()}"}""")) // lower case: the guess shows apart from the word
        night.reveal("ama")
        refresh()
        save("35-imp-reveal")
        compose.onNodeWithText(secret).assertExists()

        // Heads Up: the hot seat's turn (no word on the TV), between turns, the round's summary.
        night.closeGame()
        night.pickGame(games.first { it.id == "heads-up" }); everyone(); night.start("ama")
        night.answer("ama", js("""{"start":true}"""))
        val hu = night.session!!.play as build.didi.dijo.tv.core.game.block.HeadsUpPlay
        repeat(3) { night.answer("ama", js("""{"got":true}""")) }
        night.answer("ama", js("""{"pass":true}"""))
        val word = hu.word!!
        refresh()
        save("36-hu-turn")
        compose.onNodeWithText("Help Ama guess the word").assertExists()
        compose.onNodeWithText(word).assertDoesNotExist()
        now += 60_000; night.tick()
        refresh()
        save("37-hu-next")
        compose.onNodeWithText("Kwesi is up next").assertExists()
        listOf("kwesi", "leo", "maya").forEach { who ->
            night.answer(who, js("""{"start":true}"""))
            repeat(if (who == "leo") 5 else 1) { night.answer(who, js("""{"got":true}""")) }
            now += 60_000; night.tick()
        }
        refresh()
        save("38-hu-summary")
        compose.onNodeWithText("Leo got 5!").assertExists()
    }

    /** Wave 4 (D31): Pictionary and Telestrations. The word and the chains stay hidden until their reveal. */
    @Test fun `pictionary and telestrations - drawing live, chains, votes`() {
        joinFour()
        fun js(t: String) = Json.parseToJsonElement(t)
        fun everyone() = listOf("ama", "kwesi", "leo", "maya").forEach { night.optIn(it, true) }
        // A lighthouse-ish doodle, stroke by stroke.
        val doodle = listOf(
            "[150,280,170,80,230,80,250,280,150,280]", "[160,60,240,60,240,80,160,80]", "[150,60,200,30,250,60]",
            "[250,70,380,30]", "[250,80,380,120]", "[20,290,80,270,140,290,200,270,260,290,320,270,380,290]",
        )
        fun draw(who: String) = doodle.forEachIndexed { i, p -> night.answer(who, js("""{"draw":{"id":${i + 1},"c":${if (i == 5) 2 else if (i >= 3) 4 else 0},"w":${if (i == 0) 1 else 0},"p":$p}}""")) }

        night.pickGame(games.first { it.id == "pictionary" }); everyone(); night.start("ama")
        refresh()
        show()
        save("38b-pic-writing")
        compose.onNodeWithText("Everyone writes two things for the others to draw").assertExists() // the game's own words
        listOf("ama", "kwesi", "leo", "maya").forEachIndexed { i, who -> night.answer(who, js("""{"texts":["Teapot$i","Kite$i"]}""")) }
        refresh()
        save("39-pic-choosing")
        compose.onNodeWithText("Ama is picking a word").assertExists()
        night.answer("ama", js("""{"pick":0}"""))
        val pic = night.session!!.play as build.didi.dijo.tv.core.game.block.PictionaryPlay
        val word = pic.word!!
        draw("ama")
        night.answer("leo", js("""{"text":"tower"}""")); night.answer("maya", js("""{"text":"rocket"}"""))
        night.answer("kwesi", js("""{"text":"$word"}"""))
        refresh()
        save("40-pic-live")
        compose.onNodeWithText("Ama is drawing").assertExists()
        compose.onNodeWithText(word).assertDoesNotExist() // never the word while it's being drawn
        night.answer("leo", js("""{"text":"$word"}""")); night.answer("maya", js("""{"text":"$word"}"""))
        refresh()
        save("41-pic-between")
        compose.onNodeWithText(word).assertExists()
        repeat(3) { night.answer(pic.drawer!!, js("""{"pick":0}""")); draw(pic.drawer!!); now += 60_000; night.tick() }
        refresh()
        save("42-pic-summary")
        compose.onNodeWithText("Everyone has drawn").assertExists()

        night.closeGame()
        night.pickGame(games.first { it.id == "telestrations" }); everyone(); night.start("ama")
        val tel = night.session!!.play as build.didi.dijo.tv.core.game.block.TelestrationsPlay
        night.answer("ama", js("""{"text":"A lighthouse at night"}""")); night.answer("kwesi", js("""{"text":"A cat on a skateboard"}"""))
        refresh()
        save("43-tel-writing")
        compose.onNodeWithText("Everyone's writing something to draw").assertExists()
        compose.onNodeWithText("A lighthouse at night").assertDoesNotExist() // nothing shows until the reveal
        night.answer("leo", js("""{"text":"A snowman in summer"}""")); night.answer("maya", js("""{"text":"Grandma at a rave"}"""))
        repeat(4) { s ->
            listOf("ama", "kwesi", "leo", "maya").forEach { who ->
                if (tel.phase == build.didi.dijo.tv.core.game.block.TelestrationsPhase.DRAW) { draw(who); night.answer(who, js("""{"done":true}""")) }
                else night.answer(who, js("""{"text":"a lighthouse ${listOf("tower", "rocket", "candle", "beacon")[s % 4]}"}"""))
            }
        }
        repeat(2) { night.answer("ama", js("""{"next":true}""")) }
        refresh()
        save("44-tel-show")
        compose.onNodeWithText("Ama's chain").assertExists()
        repeat(3) { night.answer("ama", js("""{"next":true}""")) }
        listOf("kwesi", "leo", "maya").forEach { night.answer(it, js("""{"vote":1}""")) }
        refresh()
        save("45-tel-vote")
        compose.onNodeWithText("Vote for the funniest moment").assertExists()
        night.answer("ama", js("""{"vote":2}"""))
        refresh()
        save("46-tel-result")
        compose.onNodeWithText("The room's favourite").assertExists()
    }

    /** Trivia (D32): the categories are the driver's business (their phone only), on the lobby. */
    @Test fun `trivia - categories stay off the TV in the lobby`() {
        joinFour()
        night.pickGame(games.first { it.id == "trivia" })
        listOf("ama", "kwesi", "leo").forEach { night.optIn(it, true) }
        night.chooseCategories("ama", listOf("General knowledge", "Geography", "Science & nature", "Film & TV", "Music", "Food & drink"))
        refresh()
        show()
        save("47-trivia-lobby")
        compose.onNodeWithText("Geography", substring = true).assertDoesNotExist() // not on the TV
    }

    /** Trivia Escape (D36): a room question, a Lock of each kind, a ghost and a revival, The Run, the results. */
    @Test fun `trivia escape - rooms, the three Locks, ghosts, The Run, the results`() {
        joinFour()
        fun js(t: String) = Json.parseToJsonElement(t)
        val all = listOf("ama", "kwesi", "leo", "maya")
        night.pickGame(games.first { it.id == "trivia" }); all.forEach { night.optIn(it, true) }
        night.start("ama")
        val s = night.session!!
        fun q() = s.play!!.content as RoomQuestion
        fun lock() = s.play as LockPlay
        fun ask(wrong: Set<String>) {
            val g = q().guess
            all.forEach { night.answer(it, js("""{"choice":${if (it in wrong) (g.correct + 1) % g.options.size else g.correct}}""")) }
        }
        night.answer("ama", js("""{"choice":${q().guess.correct}}"""))
        refresh()
        show()
        save("48-escape-question")
        compose.onNodeWithTag("room").assertExists()
        compose.onNodeWithTag("corridor").assertExists()
        compose.onNodeWithTag("player-strip").assertDoesNotExist()
        compose.onNodeWithTag("watch-qr").assertExists() // someone arriving now can still scan in to watch

        ask(wrong = setOf("maya")); night.reveal("ama"); refresh()
        save("48b-escape-reveal")
        compose.onNodeWithText("Maya is locked in", substring = true).assertExists()

        night.next("ama")
        check(lock().type == LockType.DOOR)
        listOf("ama", "kwesi", "leo").forEach { night.answer(it, js("""{"trap":1}""")) }
        refresh()
        save("48c-escape-door")
        compose.onNodeWithText("Maya’s Lock: pick a door").assertExists()
        night.answer("maya", js("""{"door":1}""")); night.reveal("ama"); refresh()
        save("48d-escape-ghost")
        compose.onNodeWithText("Trapped door! Maya is a ghost").assertExists()
        compose.onNodeWithTag("door-trapped").assertExists()

        night.next("ama")
        ask(wrong = setOf("leo")); night.reveal("ama"); refresh()
        save("48e-escape-revive")
        compose.onNodeWithText("back!").assertExists()

        night.next("ama")
        check(lock().type == LockType.CODE)
        refresh()
        save("48f-escape-code")
        val code = lock().item as CodeContent
        night.answer("leo", js("""{"number":${code.answer}}""")); night.reveal("ama"); refresh()
        save("48g-escape-code-reveal")
        compose.onNodeWithText("free!").assertExists()

        night.next("ama")
        ask(wrong = setOf("kwesi")); night.reveal("ama"); night.next("ama")
        check(lock().type == LockType.SCRAMBLE)
        refresh()
        save("48h-escape-scramble")
        night.reveal("ama"); night.next("ama")

        while (s.play!!.content !is RunContent) {
            if (s.play is LockPlay) night.reveal("ama") else { ask(wrong = emptySet()); night.reveal("ama") }
            night.next("ama")
        }
        refresh()
        save("48i-escape-run")
        compose.onNodeWithTag("run-hall").assertExists()
        var shown = false
        while (s.phase == Phase.ROUND) {
            val run = s.play!!.content as RunContent
            val right = run.correct.joinToString(",")
            all.forEachIndexed { k, p -> night.answer(p, js("""{"picks":[${if (k == 0) right else run.correct.first().toString()}]}""")) }
            night.reveal("ama")
            if (!shown) { refresh(); save("48j-escape-run-reveal"); compose.onAllNodesWithTag("run-right").assertCountEquals(run.correct.size); shown = true }
            night.next("ama")
        }
        refresh()
        settle(6_000)
        save("49-escape-results")
        compose.onNodeWithText("★ escaped!").assertExists()
        compose.onNodeWithTag("watch-qr").assertExists()
    }

    /** Screens the prototype walkthrough needs that the other tests don't stop on. */
    @Test fun `prototype extras - writing steps, a trivia reveal, heads up before the first turn`() {
        joinFour()
        fun js(t: String) = Json.parseToJsonElement(t)
        fun everyone() = listOf("ama", "kwesi", "leo", "maya").forEach { night.optIn(it, true) }

        night.pickGame(games.first { it.id == "quip-clash" }); everyone(); night.start("ama")
        listOf("ama", "kwesi").forEach { night.answer(it, js("""{"texts":["A terrible name for a boat"]}""")) }
        refresh()
        show()
        save("50-quip-input")
        night.reveal("ama") // close the writing: round 1 opens
        night.answer("ama", js("""{"text":"Unsinkable II"}""")); night.answer("leo", js("""{"text":"The Leaky Lady"}"""))
        refresh()
        save("51-quip-write")

        night.closeGame()
        night.pickGame(games.first { it.id == "mad-libs" }); everyone(); night.start("ama")
        refresh()
        save("52-madlib-write")

        night.closeGame()
        night.pickGame(games.first { it.id == "trivia" }); everyone(); night.start("ama")
        val q = (night.session!!.play!!.content as RoomQuestion).guess
        night.answer("ama", js("""{"choice":${q.correct}}""")); night.answer("kwesi", js("""{"choice":${q.correct}}"""))
        night.answer("leo", js("""{"choice":${(q.correct + 1) % q.options.size}}"""))
        night.reveal("ama")
        refresh()
        save("48b-trivia-reveal")

        night.closeGame()
        night.pickGame(games.first { it.id == "heads-up" }); everyone(); night.start("ama")
        refresh()
        save("36a-hu-first")

        night.closeGame()
        night.pickGame(games.first { it.id == "imposter" }); everyone(); night.start("ama")
        refresh()
        save("30b-imp-start")
    }

    /** The lobby's How to play (D33): focused when the lobby opens, plays the tutorial over it. */
    @Test fun `previews - lobby tutorial`() {
        joinFour()
        refresh()
        show()
        val imposter = Tutorials.of("imposter")!!
        settle()
        // The launcher shows each game's moment of play instead of playing the tutorial (D34).
        compose.onNodeWithTag("launcher-preview").assertExists()
        // OK picks the game; its lobby offers How to play, focused.
        val at = games.indexOfFirst { it.id == "imposter" }
        repeat(at) { compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        check(picked.last() == "imposter")
        compose.onNodeWithTag("how-to-play").assertIsFocused()
        save("61-lobby-how-to-play")

        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        compose.onNodeWithTag("tutorial").assertExists()
        compose.onNodeWithText(imposter.beats[0].phone).assertExists()
        save("62-tutorial-beat-1")
        // Back skips to the lobby (and doesn't close the game).
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithTag("tutorial").assertDoesNotExist()
        compose.onNodeWithTag("how-to-play").assertIsFocused()
        check(closed == 0)

        // Left to run, it ends by itself and the lobby comes back.
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(imposter.silentMillis + 500)
        compose.onNodeWithTag("tutorial").assertDoesNotExist()
        compose.onNodeWithTag("how-to-play").assertExists()
    }

    /** With a voice, each beat waits for its line to be read, and the music dips meanwhile. */
    @Test fun `previews - the tutorial voice sets the pace`() {
        val spoken = mutableListOf<String>()
        val narrator = object : Narrator {
            override suspend fun speak(gameId: String, beat: Int, text: String) { spoken += "$gameId-${beat + 1}"; kotlinx.coroutines.delay(12_000) }
            override fun stop() {}
        }
        joinFour()
        night.pickGame(games.first { it.id == "imposter" })
        refresh()
        show(narrator)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        check(voice == listOf(true)) { "the music should dip: $voice" }
        val beats = Tutorials.of("imposter")!!.beats
        settle(11_000) // past the beat's own length and its last cued moment, but the voice is still reading
        compose.onNodeWithText(beats[0].caption).assertExists()
        settle(1_500)
        compose.onNodeWithText(beats[1].caption).assertExists()
        check(spoken == listOf("imposter-1", "imposter-2")) { "spoken: $spoken" }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        check(voice == listOf(true, false)) { "the music should come back: $voice" }
    }

    /** Every catalog game's tutorial, beat by beat, saved to look at (screens 70+). */
    @Test fun `previews - every game's scenes`() {
        joinFour()
        refresh()
        show()
        for ((g, id) in Tutorials.ids.sorted().withIndex()) {
            night.closeGame()
            night.pickGame(games.first { it.id == id })
            refresh()
            compose.onNodeWithTag("how-to-play").assertIsFocused()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            settle(50)
            for ((b, beat) in Tutorials.of(id)!!.beats.withIndex()) {
                // Late in each beat, when everything in it is on stage (save waits 1.5 s).
                settle(beat.millis - 600 - 1_500)
                compose.onNodeWithText(beat.caption).assertExists()
                save("7$g-$id-${b + 1}")
                settle(600)
            }
            settle(500)
            compose.onNodeWithTag("tutorial").assertDoesNotExist()
        }
    }

    /** Left alone, the launcher tours the games; any key stops the tour for a while. */
    @Test fun `launcher - left alone, it tours the games`() {
        joinFour()
        refresh()
        show()
        settle()
        fun selected() = compose.onNodeWithTag("sticker-selected").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()
        check(selected() == games[0].title)
        settle(TOUR_IDLE_MS + 500)
        check(selected() == games[1].title) { "the tour should move on, got ${selected()}" }
        settle(TOUR_STEP_MS)
        check(selected() == games[2].title)
        save("63-launcher-tour-next-game")

        // A button press stops it: the selection stays put until the launcher is left alone again.
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(TOUR_IDLE_MS - 1_000)
        check(selected() == games[1].title)
    }

    /** Back from the lobby tutorial returns to the lobby as it was: nothing rebuilt, How to play still focused. */
    @Test fun `previews - back from the tutorial keeps the lobby as it was`() {
        joinFour()
        night.pickGame(games.first { it.id == "imposter" })
        night.optIn("ama", true)
        refresh()
        show()
        settle(2_000)
        compose.onNodeWithTag("how-to-play").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(3_000)
        compose.onNodeWithTag("tutorial").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(50)
        compose.onNodeWithTag("tutorial").assertDoesNotExist()
        compose.onNodeWithTag("how-to-play").assertIsFocused()
        compose.onNodeWithText("Ama").assertExists() // the lobby's crowd, still there
        check(closed == 0) { "Back from the tutorial must not leave the game" }
    }

    /** The start-up picture (D40): it pops in on cream, then glides into the launcher. */
    @Test fun `start-up picture glides into the launcher`() {
        joinFour()
        refresh()
        show(intro = true)
        settle(800)
        compose.onNodeWithTag("intro").assertExists()
        save("0a-intro", wait = 0)
        settle(1000)
        save("0b-intro-gliding", wait = 0)
        settle(3_000)
        compose.onNodeWithTag("intro").assertDoesNotExist()
        save("0c-intro-done")
    }

    /**
     * The remote's Back key in a lobby (a real key event, as the TV sends it) returns to the
     * launcher, without the app's start-up picture playing again (it looked like a restart).
     */
    @Test fun `back key in the lobby goes to the launcher, no replay of the start-up`() {
        joinFour()
        refresh()
        show(intro = true)
        settle(3_000)
        compose.onNodeWithTag("intro").assertDoesNotExist() // played once, at start-up
        night.pickGame(games.first { it.id == "imposter" })
        night.optIn("ama", true)
        refresh()
        settle(2_000)
        compose.onNodeWithTag("how-to-play").assertIsFocused()
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        settle(100)
        check(closed == 1) { "Back in the lobby should close the game (closed=$closed)" }
        compose.onNodeWithTag("intro").assertDoesNotExist()
        compose.onNodeWithTag("sticker-wall").assertExists() // the launcher, straight away
    }
}
