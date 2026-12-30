package com.example.badmintonbuddy

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class RoutineCuesTest {
    private class FakeSounds(var hasClips: Boolean = true) : DrillSounds {
        val heard = mutableListOf<String>()
        var prepared: Set<CuePack> = emptySet()
        override val spokenSupported = true
        override val clipsVersion = MutableStateFlow(0)
        override suspend fun prepare(packs: Set<CuePack>) = hasClips.also { prepared = packs }
        override suspend fun refresh(packs: Set<CuePack>) = hasClips
        override fun prepareTick() = Unit
        override fun clipMillis(phrase: CuePhrase): Long? = 500L.takeIf { hasClips }
        override fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean): Boolean {
            if (hasClips) heard += phrase.text
            return hasClips
        }
        override fun beep() { heard += "beep" }
        override fun tick() { heard += "tick" }
        override fun stop() = Unit
    }

    private val clock = TestCoroutineScheduler()

    @BeforeTest
    fun useVirtualTime() = Dispatchers.setMain(StandardTestDispatcher(clock))

    @AfterTest
    fun useRealTime() = Dispatchers.resetMain()

    private fun routine(sounds: FakeSounds, phase: RoutinePhase = RoutinePhase.WARM_UP, audio: Boolean = true) =
        WarmUpViewModel(phase, RoutineCues(sounds, { DrillCueSettings() }, { audio }))

    @Test
    fun theWholeWarmUpCanBeFollowedByEar() = runTest(clock) {
        val sounds = FakeSounds()
        val viewModel = routine(sounds)
        val exercises = viewModel.routine.exercises
        viewModel.start(exercises.first())
        runCurrent()
        assertEquals(listOf("Court jog and skip"), sounds.heard)
        assertEquals(setOf(CuePack.CORE, CuePack.ROUTINES), sounds.prepared)
        advanceTimeBy(viewModel.routine.totalSeconds * 1_000L + 500)
        assertTrue(viewModel.isOver)
        val expected = exercises.flatMap { listOf(CuePhrases.exercise(it).text, "Three", "Two", "One") } + "Warm-Up done"
        assertEquals(expected, sounds.heard)
    }

    @Test
    fun withoutGoingStraightOnTheEndOfAnExerciseIsSaid() = runTest(clock) {
        val sounds = FakeSounds()
        val viewModel = routine(sounds, RoutinePhase.COOL_DOWN)
        viewModel.toggleAutoAdvance()
        viewModel.start(viewModel.routine.exercises.first())
        advanceTimeBy(61_000)
        assertEquals(listOf("Calf stretch", "Three", "Two", "One", "Done"), sounds.heard)
    }

    @Test
    fun pausingKeepsQuiet() = runTest(clock) {
        val sounds = FakeSounds()
        val viewModel = routine(sounds)
        viewModel.start(viewModel.routine.exercises.first())
        advanceTimeBy(118_500)
        viewModel.pause()
        advanceTimeBy(60_000)
        assertEquals(listOf("Court jog and skip", "Three", "Two"), sounds.heard)
    }

    @Test
    fun withoutAVoiceItBeepsAndTicksAndWithSoundOffItIsSilent() = runTest(clock) {
        fun heard(hasClips: Boolean, audio: Boolean) = FakeSounds(hasClips).also {
            routine(it, audio = audio).run { start(routine.exercises.last()) }
            advanceTimeBy(61_000)
        }.heard
        assertEquals(listOf("beep", "tick", "tick", "tick", "beep"), heard(hasClips = false, audio = true))
        assertEquals(emptyList(), heard(hasClips = true, audio = false))
    }

    @Test
    fun everyClipHasItsOwnFile() {
        val clips = CuePack.entries.flatMap { it.phrases }
        assertEquals(clips.size, clips.map { it.id }.distinct().size)
        assertTrue(CuePack.ROUTINES.phrases.none { '&' in it.text })
    }
}
