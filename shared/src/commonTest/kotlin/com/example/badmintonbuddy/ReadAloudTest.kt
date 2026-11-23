package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadAloudTest {
    /** Records calls; [finishLast] simulates the engine finishing the latest utterance. */
    private class FakeEngine(override val isSupported: Boolean = true) : SpeechEngine {
        val spoken = mutableListOf<List<String>>()
        val callbacks = mutableListOf<() -> Unit>()
        var stops = 0
        var shutdowns = 0
        override fun speak(chunks: List<String>, onFinished: () -> Unit) {
            spoken += chunks
            callbacks += onFinished
        }
        override fun stop() { stops++ }
        override fun shutdown() { shutdowns++ }
        fun finishLast() = callbacks.last()()
    }

    @Test
    fun toggleStartsAndStopsReading() {
        val engine = FakeEngine()
        val controller = ReadAloudController(engine)
        controller.toggle("rules", "Serve below 1.15 m.")
        assertTrue(controller.isSpeaking("rules"))
        assertEquals(listOf(listOf("Serve below 1.15 m.")), engine.spoken)

        controller.toggle("rules", "ignored")
        assertNull(controller.speakingKey)
        assertEquals(1, engine.stops)
    }

    @Test
    fun finishingClearsStateButStaleCallbacksAreIgnored() {
        val engine = FakeEngine()
        val controller = ReadAloudController(engine)
        controller.speak("a", "First")
        val first = engine.callbacks.last()
        controller.speak("b", "Second")
        first() // the engine reports the replaced utterance ending
        assertTrue(controller.isSpeaking("b"), "an old callback must not clear the new utterance")
        engine.finishLast()
        assertNull(controller.speakingKey)
    }

    @Test
    fun releaseStopsShutsDownOnceAndBlocksFurtherSpeech() {
        val engine = FakeEngine()
        val controller = ReadAloudController(engine)
        controller.speak("a", "Text")
        controller.release()
        controller.release()
        assertNull(controller.speakingKey)
        assertEquals(1, engine.shutdowns)
        assertFalse(controller.isSupported)

        controller.speak("a", "Text again")
        engine.finishLast() // late callback after release is harmless
        assertEquals(1, engine.spoken.size, "nothing speaks after release")
        assertNull(controller.speakingKey)
        controller.stop() // safe after release
    }

    @Test
    fun unsupportedOrBlankTextNeverStartsSpeaking() {
        val unsupported = FakeEngine(isSupported = false)
        ReadAloudController(unsupported).speak("a", "Hello")
        assertTrue(unsupported.spoken.isEmpty())

        val engine = FakeEngine()
        val controller = ReadAloudController(engine)
        controller.speak("a", "  \n ")
        assertTrue(engine.spoken.isEmpty())
        assertNull(controller.speakingKey)
        controller.stop()
        assertEquals(0, engine.stops, "stopping while silent doesn't touch the engine")
    }

    @Test
    fun textIsCleanedForSpeech() {
        assertEquals("0.70 mm, 20 to 24 lb", ReadAloudText.clean("0.70 mm • 20–24 lb"))
        assertEquals("Yonex BG80 or BG80 Power", ReadAloudText.clean("Yonex BG80 / BG80 Power"))
        assertEquals("At 20 all you need a 2-point lead.", ReadAloudText.clean("At 20–20 you need a 2-point lead."))
        assertEquals("Line one\nLine two", ReadAloudText.clean("  Line one  \n\n  Line two "))
    }

    @Test
    fun longTextIsSplitIntoEngineSizedChunksWithoutLosingWords() {
        val sentence = "Keep the racket up and recover to the base. "
        val text = sentence.repeat(200).trim()
        val chunks = ReadAloudText.chunks(text, max = 300)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 300 })
        assertEquals(text.split(" ").size, chunks.joinToString(" ").split(Regex("\\s+")).size)

        assertEquals(listOf("a\nb"), ReadAloudText.chunks("a\nb", max = 10), "short lines are batched")
        assertTrue(ReadAloudText.chunks("").isEmpty())
    }

    @Test
    fun spokenTextMatchesWhatEachScreenShows() {
        val focused = focusedRecommendation("Shoes", "Beginner", BudgetTier.VALUE)
        val spoken = focused.spokenText("Shoes")
        assertTrue(spoken.startsWith("Shoes for beginner players, value budget."))
        focused.options.forEach { assertTrue(it.name in spoken) }
        assertTrue("Running shoes" in spoken)
        // Only the focused tier is read, never the other tiers' picks.
        adviceFor("Shoes", "Beginner").options.filter { it.tier != BudgetTier.VALUE }
            .forEach { assertFalse(it.name in spoken) }

        val serving = badmintonRuleSections.first { it.title == "Serving" }
        assertTrue(serving.spokenText().startsWith("Serving."))
        assertEquals(serving.points.size + 1, serving.spokenText().lines().size)

        val guide = TechniqueGuides.all.first()
        assertTrue("Step 1." in guide.spokenText())
        guide.mistakes.forEach { assertTrue(it in guide.spokenText()) }
    }
}
