package build.didi.dijo.tv.core.game.wire

import build.didi.dijo.tv.core.game.GameLoader
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Night
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What each phone is sent: the withholding rule and the per-phone parts. */
class PhoneViewTest {
    private var now = 1_000L
    private val night = Night { now }
    private val quiz = GameLoader.load("quiz", "# Quiz\nplayers: 2-4\n## guess\nprompt: Q\n- A\n- B (correct)")

    private fun view(id: String?) = PhoneView.of(night, id, now)
    private fun JsonObject.obj(key: String) = this[key]!!.jsonObject

    private fun playing() {
        night.join("Ama", Character("mint", "ghost", "silly"))
        night.join("Leo", null)
        night.join("Sam", null)
        night.pickGame(quiz)
        night.optIn("ama", true); night.optIn("leo", true); night.optIn("sam", false)
        night.start("ama")
        night.answer("ama", Json.parseToJsonElement("""{"choice":1}"""))
    }

    @Test fun `before joining, a phone sees who is here but no you`() {
        night.join("Ama", null)
        val v = view(null)
        assertEquals(JsonNull, v["you"])
        assertEquals("Ama", v["here"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, v["game"])
    }

    @Test fun `you carries your character, role and whether you drive`() {
        playing()
        val ama = view("ama").obj("you")
        assertEquals("mint", ama.obj("character")["color"]!!.jsonPrimitive.content)
        assertEquals("player", ama["role"]!!.jsonPrimitive.content)
        assertEquals("true", ama["driving"]!!.jsonPrimitive.content)
        val sam = view("sam").obj("you")
        assertEquals("watcher", sam["role"]!!.jsonPrimitive.content)
        assertEquals("chose", sam["watchReason"]!!.jsonPrimitive.content)
        assertEquals("false", sam["driving"]!!.jsonPrimitive.content)
    }

    @Test fun `while answering, nobody's phone sees the answer key or anyone else's pick`() {
        playing()
        for (who in listOf("ama", "leo", "sam", null)) {
            val text = view(who).toString()
            assertFalse("\"correct\"" in text, "$who: $text")
            assertFalse("pickedBy" in text, "$who: $text")
        }
        val round = view("leo").obj("game").obj("round")
        assertEquals(listOf("ama"), round["answered"]!!.jsonArray.map { it.jsonPrimitive.content }, "who answered, not what")
        assertEquals(JsonNull, round["yourAnswer"])
        assertEquals("""{"choice":1}""", view("ama").obj("game").obj("round")["yourAnswer"].toString())
    }

    @Test fun `after the reveal everyone sees the answer, the picks and the points`() {
        playing()
        night.reveal("ama")
        val round = view("sam").obj("game").obj("round")
        assertEquals("reveal", round["state"]!!.jsonPrimitive.content)
        assertEquals(1, round.obj("reveal")["correct"]!!.jsonPrimitive.content.toInt())
        assertEquals("""{"ama":1}""", round["points"].toString())
        assertEquals("""{"ama":1,"leo":0}""", view("sam").obj("game")["scores"].toString())
    }

    @Test fun `a countdown can be drawn from the deadline and the server time`() {
        playing()
        val round = view("leo").obj("game").obj("round")
        assertEquals(21_000, round["deadline"]!!.jsonPrimitive.content.toLong())
        assertEquals(1_000, view("leo")["now"]!!.jsonPrimitive.content.toLong())
    }

    @Test fun `phone messages parse, and nonsense doesn't`() {
        assertEquals(PhoneMessage.Join("Leo", Character("mint", "ghost", "silly")),
            PhoneMessage.parse("""{"t":"join","name":"Leo","character":{"color":"mint","shape":"ghost","face":"silly"}}"""))
        assertEquals(PhoneMessage.OptIn(false), PhoneMessage.parse("""{"t":"optIn","playing":false}"""))
        assertEquals(PhoneMessage.Start, PhoneMessage.parse("""{"t":"start"}"""))
        for (bad in listOf("", "nope", "[]", """{"t":"fly"}""", """{"t":"join"}""", """{"t":"optIn","playing":"yes"}""", """{"t":"answer"}""")) {
            assertEquals(null, PhoneMessage.parse(bad), bad)
        }
        assertTrue(PhoneMessage.parse("""{"t":"answer","answer":{"choice":0}}""") is PhoneMessage.Answer)
    }
}
