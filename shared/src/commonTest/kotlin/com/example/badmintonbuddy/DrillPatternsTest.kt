package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrillPatternsTest {
    @Test
    fun builtInPatternsAreValidAndUnique() {
        val all = BuiltInPatterns.ALL
        assertEquals(8, all.size)
        all.forEach { assertNull(PatternRules.problem(it.name, it.description, it.steps), it.name) }
        assertTrue(all.all { it.builtIn && it.steps.all { step -> step.shot != null } })
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name.lowercase() }.toSet().size)
        assertEquals("4 steps: Front-Left net shot, Front-Right net shot, Back-Right clear, Back-Left clear",
            patternStepsText(all.single { it.id == "builtin-four-corners-clockwise" }.steps, CornerNaming()))
    }

    @Test
    fun storedStepsRoundTripAndBadOnesAreRefused() {
        BuiltInPatterns.ALL.forEach { assertEquals(it.steps, PatternRules.decodeSteps(PatternRules.encodeSteps(it.steps))) }
        val noShot = listOf(PatternStep(CourtDirection.BACK_LEFT))
        assertEquals("BACK_LEFT", PatternRules.encodeSteps(noShot))
        assertEquals(noShot, PatternRules.decodeSteps("BACK_LEFT"))
        listOf("", "NOWHERE", "BACK_LEFT:LOB", "BACK_LEFT,", "BACK_LEFT:").forEach { assertNull(PatternRules.decodeSteps(it), it) }
        assertNotNull(PatternRules.fromStored("a", "Mine", "", "BACK_LEFT", 1))
        assertNull(PatternRules.fromStored("a", "Mine", "", "BACK_LEFT", 2), "from a newer version")
        assertNull(PatternRules.fromStored("a", "Mine", "", "BACK_LEFT:KILL", 1), "not a rear-court shot")
    }

    @Test
    fun limitsAreChecked() {
        val step = PatternStep(CourtDirection.BACK_LEFT)
        assertNull(PatternRules.problem("x".repeat(40), "", List(60) { step }))
        assertNotNull(PatternRules.problem("x".repeat(41), "", listOf(step)))
        assertNotNull(PatternRules.problem(" ", "", listOf(step)))
        assertNotNull(PatternRules.problem("x", "", emptyList()))
        assertNotNull(PatternRules.problem("x", "", List(61) { step }))
        assertNotNull(PatternRules.problem("x\u202Ey", "", listOf(step)))
    }

    @Test
    fun namesStayUniqueWithinTheLimit() {
        assertEquals("Mine", PatternRules.uniqueName("Mine", listOf("Other")))
        assertEquals("Mine (3)", PatternRules.uniqueName("Mine", listOf("mine", "Mine (2)")))
        val long = "x".repeat(40)
        val renamed = PatternRules.uniqueName(long, listOf(long))
        assertEquals("x".repeat(36) + " (2)", renamed)
        assertEquals("ab", PatternRules.cleanText(" a\u0007b\u202E ", 40))
        assertEquals("x", PatternRules.cut("x😀", 2), "never half an emoji")
    }

    @Test
    fun theDraftAddsMovesAndDeletes() {
        var draft = PatternDraft().add(CourtDirection.FRONT_LEFT).add(CourtDirection.BACK_LEFT).add(CourtDirection.MIDDLE_LEFT)
        fun corners() = draft.patternSteps.map { it.corner.shortLabel }
        val backLeft = draft.steps[1].key
        draft = draft.move(1, -1)
        assertEquals(listOf("BL", "FL", "ML"), corners())
        assertEquals(backLeft, draft.steps[0].key, "the step keeps its identity, so focus follows it")
        draft = draft.move(0, -1).move(2, 1)
        assertEquals(listOf("BL", "FL", "ML"), corners(), "the ends don't wrap")
        draft = draft.setShot(0, ShotType.SMASH).setShot(1, ShotType.SMASH)
        assertEquals(listOf(ShotType.SMASH, null, null), draft.patternSteps.map { it.shot }, "no smash at the net")
        draft = draft.remove(1).add(CourtDirection.FRONT_RIGHT)
        assertEquals(listOf("BL", "ML", "FR"), corners())
        assertEquals(3, draft.steps.map { it.key }.toSet().size)
        val restored = PatternDraft.fromSaved(draft.withName("Mine").toSaved())
        assertTrue(restored.sameContent(draft.withName("Mine")))
        assertFalse(restored.sameContent(draft))
        repeat(100) { draft = draft.add(CourtDirection.BACK_RIGHT) }
        assertEquals(60, draft.steps.size)
        assertEquals(40, draft.withName("x".repeat(50)).name.length)
    }

    @Test
    fun screensOpenByDestination() {
        listOf(PatternBuilderTarget(null, false), PatternBuilderTarget("user-1", false), PatternBuilderTarget("builtin-diagonal-x", true))
            .forEach { assertEquals(it, PatternBuilderTarget.from(it.destination)) }
        val code = shareDestination(BuiltInPatterns.ALL.first().toShared()).removePrefix(SHARE_DRILL_PREFIX)
        assertTrue(DrillShareCode.decode(code) is ShareCodeResult.Valid)
        assertNull(backDestinationFor(IMPORT_DRILL_DESTINATION), "back to Footwork")
    }
}
