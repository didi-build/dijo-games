package build.didi.dijo.tv.core.tutorial

import build.didi.dijo.tv.core.tutorial.Cast.AMA
import build.didi.dijo.tv.core.tutorial.Cast.KWESI
import build.didi.dijo.tv.core.tutorial.Cast.LEO
import build.didi.dijo.tv.core.tutorial.Cast.MAYA

/**
 * Every catalog game's tutorial, by game id (the file name). The captions and phone lines are
 * the ones in `docs/previews.md` (a test keeps them in step); the scenes follow its scene column.
 */
object Tutorials {
    fun of(gameId: String): Tutorial? = ALL[gameId]

    val ids: Set<String> get() = ALL.keys

    private val everyone = Cast.entries
    private fun slips(vararg who: Cast) = who.map(::Slip)
    private fun bars(ama: Int, kwesi: Int, leo: Int, maya: Int) =
        listOf(Bar(AMA, ama), Bar(KWESI, kwesi), Bar(LEO, leo), Bar(MAYA, maya))
    private const val PLAY = "Press OK to play."

    private val trivia = Tutorial(
        "trivia",
        run {
            val q = "Which planet is known as the Red Planet?"
            val answers = listOf("Venus", "Mars", "Jupiter", "Saturn")
            listOf(
                Beat(
                    "You're trapped in a haunted house. Ten questions get you out.", "The driver picks the categories.",
                    Scene(listOf(Title("The haunted house"), Chips(listOf("Geography", "Music", "Sport", "Film & TV", "Science"), off = setOf(2)), Peek(AMA, "Pick topics")))
                        .cued(0 to "haunted", 1 to "categories", 2 to "driver"),
                    narration = "You're all trapped in a haunted house, and trivia is the way out. Ten questions, two in every room, from the categories your driver picks.",
                ),
                Beat(
                    "Answer on your phone. Every right answer is a step towards the exit.", "Tap one of four answers.",
                    Scene(listOf(Question(q, answers, right = 1), Badge(AMA, "+1"), Badge(KWESI, "+1"), Badge(MAYA, "+1")), Pose(faces = mapOf(LEO to "woozy")))
                        .cued(0 to "question", 1 to "step"),
                    narration = "A question pops up on the TV, and everyone answers on their phone. Every right answer moves you one step down the corridor, towards the exit.",
                ),
                Beat(
                    "Wrong? You're locked in, and you face a Lock.", "Pick a door, crack a code, or unscramble a word.",
                    Scene(listOf(Card(LEO, "Locked in!", tone = Tone.BAD), Timer(12)), Pose(spotlight = LEO, faces = mapOf(LEO to "woozy")), poseCue = "locked")
                        .cued(0 to "locked", 1 to "Lock"),
                    narration = "Get it wrong and you're locked in. You face a quick Lock on your phone: pick the safe door, crack a code, or unscramble a word.",
                ),
                Beat(
                    "Fail the Lock and you're a ghost, until you catch up with the last one alive.", "Ghosts keep answering.",
                    Scene(listOf(Stamp("GHOST", over = LEO), Badge(LEO, "+1")), Pose(dim = setOf(LEO), faces = mapOf(LEO to "woozy")), poseCue = "ghost")
                        .cued(0 to "ghost", 1 to "catch"),
                    narration = "Fail it and you turn into a ghost. Ghosts keep answering, and catch up with the last one still alive to come back to life.",
                ),
                Beat(
                    "Then The Run: tap every right answer to race for the door.", "Tap every right one. A wrong tap costs a step.",
                    Scene(listOf(Prompt("Tap every planet"), Badge(AMA, "+3"), Badge(KWESI, "+1"), Badge(MAYA, "+2"), Badge(LEO, "−1", Tone.BAD)), stepMillis = 400)
                        .cued(0 to "Run", 1 to "step"),
                    narration = "After the last room comes The Run. Tap every right answer: each one is a step forward, but a wrong tap sends you back.",
                ),
                Beat(
                    "The first one alive through the door wins.", PLAY,
                    Scene(listOf(Trophy(AMA, "Escaped!"), Crown(AMA)), Pose(faces = mapOf(AMA to "wow"))).cued(0 to "door"),
                    narration = "The first one out of the door wins. The TV remembers your questions, so the next escape brings new ones. Good luck getting out!",
                ),
            )
        },
    )

    private val mostLikely = Tutorial(
        "most-likely-to",
        run {
            val prompt = Prompt("Who's most likely to cry at a TV advert?")
            listOf(
                Beat(
                    "First, everyone secretly writes two \"most likely to…\" about the group.", "Type two. Nobody will know they're yours.",
                    Scene(listOf(Bowl()) + slips(AMA, KWESI, LEO, MAYA, AMA, LEO, KWESI, MAYA), stepMillis = 320).cued(1 to "writes"),
                    narration = "First, everyone secretly writes two \"who's most likely to\" questions about the group. Nobody will know who wrote which.",
                ),
                Beat(
                    "Up comes one: who's most likely to cry at a TV advert?", "Everyone's faces appear on your phone.",
                    Scene(listOf(Bowl(), prompt), Pose(faces = everyone.associateWith { "wow" }), carried = 1, poseCue = "cry").cued(1 to "like"),
                    narration = "Then the questions come up one at a time, like: who's most likely to cry at a TV advert?",
                ),
                Beat(
                    "Vote for whoever fits best. Picking yourself is allowed.", "Tap who fits best.",
                    Scene(listOf(Bowl(ballot = true)) + slips(AMA, KWESI, LEO, MAYA), stepMillis = 500).cued(1 to "votes"),
                    narration = "Everyone votes on their phone for the friend who fits best. And yes, you're allowed to vote for yourself.",
                ),
                Beat(
                    "The room's pick wins the crown, and you see who voted for whom.", "\"It's you!\" if the room picked you.",
                    Scene(listOf(Arrows(KWESI, listOf(AMA, LEO, MAYA)), Crown(KWESI)), Pose(faces = mapOf(KWESI to "wow")), stepMillis = 1_400, poseCue = "crown")
                        .cued(0 to "room's pick", 1 to "crown"),
                    narration = "The room's pick gets the crown, and you'll see exactly who voted for whom. No hiding!",
                ),
                Beat(
                    "At the end: tonight's verdicts, and who got called out most.", PLAY,
                    Scene(listOf(Answers(listOf("Cry at a TV advert", "Forget a birthday", "Sing in the shower")), Trophy(KWESI, "Most called out")), stepMillis = 900)
                        .cued(0 to "verdicts", 1 to "trophy"),
                    narration = "At the end, there's a recap of tonight's verdicts, and a trophy for whoever got called out the most.",
                ),
            )
        },
    )

    private val quipClash = Tutorial(
        "quip-clash",
        run {
            val prompt = Prompt("A terrible name for a goldfish")
            val quips = listOf("Mr. Wet", "Sushi", "Steve", "Dinner")
            val authors = listOf(MAYA, KWESI, LEO, AMA)
            listOf(
                Beat(
                    "First, everyone secretly writes a prompt.", "Type one, like \"A terrible name for a goldfish\".",
                    Scene(listOf(Bowl()) + slips(AMA, KWESI, LEO, MAYA), stepMillis = 500).cued(1 to "writes"),
                    narration = "First, everyone secretly writes a prompt, like: a terrible name for a goldfish.",
                ),
                Beat(
                    "Each round, everyone answers the same prompt. Funny beats right.", "Write your funniest answer.",
                    Scene(listOf(prompt, Typing(AMA), Typing(KWESI), Typing(LEO), Typing(MAYA)), stepMillis = 300).cued(0 to "same prompt", 1 to "phone"),
                    narration = "Each round, everyone answers the same prompt on their phone. Go for funny, not right: the best answers are the silliest.",
                ),
                Beat(
                    "Then vote for the best answer. No names, and not your own.", "Tap your favourite.",
                    Scene(listOf(Answers(quips), Vote(AMA, 0), Vote(KWESI, 0), Vote(LEO, 0), Vote(MAYA, 2)), stepMillis = 550).cued(0 to "answers show", 1 to "Vote for"),
                    narration = "Then all the answers show up, with no names. Vote for your favourite, but you can't vote for your own.",
                ),
                Beat(
                    "One point for every vote you get.", "See who wrote what.",
                    Scene(listOf(Answers(quips, authors), Vote(AMA, 0), Vote(KWESI, 0), Vote(LEO, 0), Vote(MAYA, 2), Badge(MAYA, "+3"), Badge(LEO, "+1")), carried = 5)
                        .cued(0 to "names", 5 to "point"),
                    narration = "Then the names are revealed. You get a point for every vote your answer gets.",
                ),
                Beat(
                    "Five rounds. Most votes wins.", PLAY,
                    Scene(bars(4, 3, 5, 8) + Crown(MAYA), stepMillis = 250).cued(4 to "wins"),
                    narration = "After five rounds, whoever has the most votes wins. May the funniest friend win!",
                ),
            )
        },
    )

    private val wavelength = Tutorial(
        "wavelength",
        run {
            val scale = Scale("Cold", "Hot")
            val pins = listOf(Pin(KWESI, 0.68f), Pin(LEO, 0.80f), Pin(MAYA, 0.52f))
            listOf(
                Beat(
                    "Each round, one player sees a secret spot on the scale.", "The clue-giver sees the target.",
                    Scene(listOf(scale, Target(0.7f, seenBy = AMA)), Pose(dim = setOf(KWESI, LEO, MAYA)), stepMillis = 700, poseCue = "Only")
                        .cued(1 to "secret target"),
                    narration = "Each round, one player is the clue-giver. Only their phone shows the secret target, somewhere on a scale, like cold to hot.",
                ),
                Beat(
                    "They give a clue, like \"a cup of tea\".", "Type a clue that lands on the target.",
                    Scene(listOf(scale, Bubble(AMA, "A cup of tea")), carried = 1).cued(1 to "cup of tea"),
                    narration = "They give a clue that lands on that spot. If it's near the hot end, maybe: a cup of tea.",
                ),
                Beat(
                    "Everyone else turns their dial to where they think it lands.", "Drag your dial.",
                    Scene(listOf(scale, Bubble(AMA, "A cup of tea")) + pins, carried = 2, stepMillis = 600).cued(2 to "drags"),
                    narration = "Everyone else drags their dial to where they think that clue lands.",
                ),
                Beat(
                    "Reveal the target. The closer you are, the more you score.", "Bullseye 3, close 2, nearby 1.",
                    Scene(listOf(scale) + pins + listOf(Target(0.7f), Badge(KWESI, "+3"), Badge(LEO, "+2"), Badge(MAYA, "+1")), carried = 4, stepMillis = 550)
                        .cued(4 to "revealed", 5 to "three", 6 to "two", 7 to "nearby"),
                    narration = "Then the target is revealed. A bullseye scores three points, close gets two, and nearby gets one.",
                ),
                Beat(
                    "The clue-giver scores too. Take turns; most points wins.", PLAY,
                    Scene(listOf(scale, Badge(AMA, "+2"), Peek(KWESI, "Your clue next")), carried = 1, stepMillis = 900)
                        .cued(1 to "average", 2 to "next player"),
                    narration = "The clue-giver scores the average of everyone's points, then the next player takes a turn. Most points wins!",
                ),
            )
        },
    )

    /** Fake Out's word in its tutorial; never one the game deals (a test checks), so the tutorial gives nothing away. */
    const val TUTORIAL_WORD = "Turkey"

    private val clues = listOf(Bubble(AMA, "gravy"), Bubble(KWESI, "roast"), Bubble(LEO, "tasty", wobbly = true), Bubble(MAYA, "gobble"))

    private val imposter = Tutorial(
        "imposter",
        listOf(
            Beat(
                "One of you is the imposter. Everyone else knows the secret word.", "The word is on your phone. The imposter gets a close one.",
                Scene(listOf(Title("Category: Food"), Card(AMA, TUTORIAL_WORD), Card(KWESI, TUTORIAL_WORD), Card(MAYA, TUTORIAL_WORD), Card(LEO, "?", note = "hint: Chicken", tone = Tone.BAD)))
                    .cued(1 to "Everyone else", 4 to "close"),
                narration = "Each round, one of you is secretly the imposter. Everyone else sees the secret word on their phone. The imposter gets a close, but wrong, word.",
            ),
            Beat(
                "Everyone writes a clue at once. Don't make it too easy.", "Type your clue before the timer runs out.",
                // A tick as each one sends, then every clue at once (D41).
                Scene(listOf(Tick(AMA), Tick(KWESI), Tick(LEO), Tick(MAYA)) + clues, Pose(faces = mapOf(LEO to "wink")), stepMillis = 160, poseCue = "catches on")
                    .cued(0 to "writes", 1 to "same", 2 to "ninety", 3 to "clock", 4 to "together"),
                narration = "Everyone writes a clue at the same time, with ninety seconds on the clock. The clues appear together. Make one too obvious, and the imposter catches on.",
            ),
            Beat(
                "Talk it over. Who doesn't really know the word?", "Two rounds of clues, then…",
                // The clues stay up while they talk, until everyone starts insisting they know it.
                Scene(
                    clues + listOf(Bubble(AMA, "I know it!"), Bubble(KWESI, "Easy one!"), Bubble(MAYA, "Obviously!"), Bubble(LEO, "Me too!", wobbly = true), Badge(LEO, "?", Tone.BAD)),
                    Pose(bob = true), carried = clues.size, stepMillis = 550,
                ).cued(4 to "prove", 8 to "bluffing"),
                narration = "Between rounds of clues, talk it over. Everyone's trying to prove they know the word, without giving it away. Who's bluffing?",
            ),
            Beat(
                "Everyone votes for the imposter.", "Tap who you suspect.",
                Scene(listOf(Arrows(LEO, listOf(AMA, KWESI, MAYA)), Badge(LEO, "3", Tone.BAD)), stepMillis = 1_500).cued(0 to "votes", 1 to "imposter is"),
                narration = "Then everyone votes on their phone for who they think the imposter is.",
            ),
            Beat(
                "Caught? The imposter can still steal the win by guessing the word.", "The imposter gets one guess.",
                Scene(
                    listOf(Badge(AMA, "+1"), Badge(KWESI, "+1"), Badge(MAYA, "+1"), Bubble(LEO, "$TUTORIAL_WORD?"), Stamp("Stolen! +2", over = LEO)),
                    Pose(spotlight = LEO, wobble = LEO, faces = mapOf(LEO to "wow")).dimAllBut(LEO), stepMillis = 300, poseCue = "But",
                ).cued(0 to "scores", 3 to "guess", 4 to "steal"),
                narration = "Catch the imposter, and everyone who voted for them scores a point. But if the imposter can guess the secret word, they steal the round.",
            ),
            Beat(
                "Three cases. Most points wins.", PLAY,
                Scene(bars(3, 2, 5, 1) + Crown(LEO), Pose(faces = mapOf(LEO to "wink")), stepMillis = 250).cued(4 to "wins"),
                narration = "You'll play three cases, and whoever has the most points at the end wins. Good luck, detectives!",
            ),
        ),
    )

    private val headsUp = Tutorial(
        "heads-up",
        listOf(
            Beat(
                "Take turns in the hot seat.", "Tap Start my turn when you're ready.",
                Scene(listOf(Title("Hot seat: Leo"), Peek(LEO, "Start my turn")), Pose(spotlight = LEO, forward = LEO)).cued(1 to "tap"),
                narration = "Take turns in the hot seat. When you're ready, tap Start my turn on your phone.",
            ),
            Beat(
                "Everyone else sees the word on their phone. Not you, and not the TV.", "Helpers see the word.",
                Scene(listOf(Peek(AMA, "Giraffe"), Peek(KWESI, "Giraffe"), Peek(MAYA, "Giraffe"), Badge(LEO, "?", Tone.PLAIN)), Pose(forward = LEO), stepMillis = 600)
                    .cued(0 to "Everyone else", 3 to "Not you"),
                narration = "Everyone else sees the word on their phone. Not you, and not the TV, so no peeking!",
            ),
            Beat(
                "Describe it, act it out, hum it. Just don't say it.", "Shout out hints.",
                Scene(listOf(Bubble(AMA, "Tall!"), Bubble(KWESI, "Long neck!"), HeldSketch(MAYA, Doodle.GIRAFFE)), Pose(forward = LEO, stretch = MAYA), stepMillis = 800, poseCue = "act it out")
                    .cued(0 to "describe", 1 to "act it out", 2 to "hum"),
                narration = "Your friends describe it, act it out, or hum it. They just can't say the word itself.",
            ),
            Beat(
                "Got it? Tap Got it. Stuck? Pass.", "Got it or Pass, on the hot seat's phone.",
                Scene(listOf(Timer(60), Counter("Got it", 3), Peek(LEO, "Got it")), Pose(forward = LEO)).cued(1 to "next word", 2 to "Tap"),
                narration = "Got it? Tap Got it, and the next word comes up. Stuck? Pass. You've got sixty seconds.",
            ),
            Beat(
                "One point per word in 60 seconds. Most words wins.", PLAY,
                Scene(bars(5, 4, 7, 3) + Crown(LEO), stepMillis = 250).cued(4 to "wins"),
                narration = "You score a point for every word you get. Everyone takes a turn, and the most words wins.",
            ),
        ),
    )

    private val pictionary = Tutorial(
        "pictionary",
        run {
            val sketch = Sketch(Doodle.LIGHTHOUSE)
            listOf(
                Beat(
                    "First, everyone secretly writes two things to draw.", "Type two words.",
                    Scene(listOf(Bowl()) + slips(AMA, KWESI, LEO, MAYA, KWESI, AMA, MAYA, LEO), stepMillis = 320).cued(1 to "writes"),
                    narration = "First, everyone secretly writes two things to draw. They get mixed in with the game's own words.",
                ),
                Beat(
                    "On your turn, pick one of three words and draw it.", "Pick a word, then draw with your finger.",
                    Scene(listOf(Picks(MAYA, listOf("Lighthouse", "Pizza", "Volcano"), chosen = 0)), Pose(forward = MAYA)).cued(0 to "three words"),
                    narration = "On your turn, pick one of three words to draw. You'll never get one you wrote yourself.",
                ),
                Beat(
                    "Your drawing appears live on the TV.", "Draw on your phone.",
                    Scene(listOf(sketch), Pose(forward = MAYA)).cued(0 to "shows up"),
                    narration = "Then draw it with your finger on your phone. It shows up live on the TV, stroke by stroke.",
                ),
                Beat(
                    "Everyone else races to guess on their phone.", "Guess as often as you like.",
                    Scene(listOf(sketch, Bubble(LEO, "tower?", struck = true), Bubble(AMA, "rocket?", struck = true), Tick(KWESI), Tick(AMA)), Pose(forward = MAYA), carried = 1, stepMillis = 650)
                        .cued(1 to "guess", 3 to "More than"),
                    narration = "Everyone else races to guess it on their phone, as many times as they like. More than one person can get it.",
                ),
                Beat(
                    "The quicker you get it, the more you score. The drawer scores for everyone who gets it.", "Got it? Keep it to yourself.",
                    Scene(listOf(sketch, Badge(KWESI, "+3"), Badge(AMA, "+2"), Badge(LEO, "+1"), Badge(MAYA, "+3")), carried = 1, stepMillis = 600)
                        .cued(1 to "first", 2 to "next two", 3 to "one each", 4 to "drawer"),
                    narration = "The first to get it scores three, the next two, then one each. The drawer gets a point for everyone who gets it.",
                ),
                Beat(
                    "Everyone draws once. Most points wins.", PLAY,
                    Scene(bars(6, 8, 4, 7) + Crown(KWESI), stepMillis = 250).cued(4 to "wins"),
                    narration = "Everyone draws once, and the most points wins. Time to find out who can really draw!",
                ),
            )
        },
    )

    private val telestrations = Tutorial(
        "telestrations",
        run {
            val start = Card(AMA, "A cat on a skateboard")
            val chain = Chain(
                listOf(
                    Link(AMA, text = "A cat on a skateboard"),
                    Link(KWESI, doodle = Doodle.CAT_SKATEBOARD),
                    Link(LEO, text = "A cat surfing"),
                    Link(MAYA, doodle = Doodle.CAT_SURFING),
                    Link(AMA, text = "A dog on a hoverboard"),
                ),
            )
            listOf(
                Beat(
                    "Everyone writes something to draw. It starts your chain.", "Type a word or phrase, or tap a suggestion.",
                    Scene(listOf(start, Card(KWESI, "•••"), Card(LEO, "•••"), Card(MAYA, "•••")), stepMillis = 400).cued(0 to "writes"),
                    narration = "Everyone writes something for someone else to draw. Type your own, or tap one of the suggestions. That's the start of your chain.",
                ),
                Beat(
                    "Then phones pass it on: the next person draws it…", "Draw what you're given.",
                    Scene(listOf(start, Arrows(KWESI, listOf(AMA)), HeldSketch(KWESI, Doodle.CAT_SKATEBOARD)), carried = 1, stepMillis = 800)
                        .cued(1 to "pass it on", 2 to "draw them"),
                    narration = "Then the phones pass it on. The next person gets your words, and has to draw them.",
                ),
                Beat(
                    "…and the next guesses what the drawing is. And so on.", "Guess the drawing you're given.",
                    Scene(
                        listOf(HeldSketch(KWESI, Doodle.CAT_SKATEBOARD), Arrows(LEO, listOf(KWESI)), Bubble(LEO, "A cat surfing"), Arrows(MAYA, listOf(LEO)), HeldSketch(MAYA, Doodle.CAT_SURFING)),
                        carried = 1, stepMillis = 700,
                    ).cued(1 to "next person", 2 to "guesses", 3 to "drawn again"),
                    narration = "The next person only sees the drawing, and guesses what it is. Then it's drawn again, and guessed again.",
                ),
                Beat(
                    "Every chain goes all the way round, and comes back as something else.", "Watch the TV.",
                    Scene(listOf(chain), stepMillis = 600).cued(0 to "shows"),
                    narration = "Once every chain has gone all the way round, the TV shows how it changed. It rarely ends where it started!",
                ),
                Beat(
                    "Vote for the funniest moment in each chain. One point per vote.", "Tap the funniest. Not your own.",
                    Scene(listOf(chain, Vote(AMA, 2), Vote(KWESI, 2), Vote(MAYA, 2)), carried = 1, stepMillis = 600).cued(1 to "Vote for"),
                    narration = "Vote for the funniest moment in each chain, but not your own. Every vote is a point.",
                ),
                Beat(
                    "Most votes wins.", PLAY,
                    Scene(bars(4, 3, 7, 5) + Crown(LEO), stepMillis = 250).cued(4 to "wins"),
                    narration = "Add up the votes, and whoever has the most wins. Get ready for some terrible drawings!",
                ),
            )
        },
    )

    private val ALL: Map<String, Tutorial> =
        listOf(trivia, mostLikely, quipClash, wavelength, imposter, headsUp, pictionary, telestrations).associateBy { it.gameId }
}
