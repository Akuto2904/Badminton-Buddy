package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EquipmentAdviceTest {
    private val skillLevels = listOf("Beginner", "Intermediate", "Advanced")

    @Test
    fun budgetLabelsMatchPersistedValuesAndFallBackToValue() {
        assertEquals(listOf("Value", "Balanced", "Premium"), BudgetTier.entries.map { it.label })
        assertEquals(BudgetTier.BALANCED, BudgetTier.fromLabel("Balanced"))
        assertEquals(BudgetTier.VALUE, BudgetTier.fromLabel("unknown"))
    }

    @Test
    fun selectedTierIsListedFirstWithEveryTierOnce() {
        val order = BudgetTier.orderedFor(BudgetTier.PREMIUM)
        assertEquals(BudgetTier.PREMIUM, order.first())
        assertEquals(BudgetTier.entries.toSet(), order.toSet())
        assertEquals(3, order.size)
    }

    @Test
    fun everyTierIsExplainedForTieredSections() {
        listOf("Racquets", "Strings & Tension", "Shoes", "Shuttles").forEach { section ->
            skillLevels.forEach { level ->
                val advice = adviceFor(section, level)
                BudgetTier.entries.forEach { tier ->
                    assertTrue(
                        advice.optionsFor(tier).isNotEmpty() || advice.noteFor(tier) != null,
                        "$section/$level/${tier.label} has no picks or note"
                    )
                }
            }
        }
    }

    @Test
    fun adviceIsScopedToOneSkillLevel() {
        val beginner = adviceFor("Racquets", "Beginner").options.map { it.name }
        val advanced = adviceFor("Racquets", "Advanced").options.map { it.name }
        assertTrue(beginner.intersect(advanced.toSet()).isEmpty())
        assertFalse(beginner.any { "100 ZZ" in it })
    }

    @Test
    fun gripAdviceAppliesToAllBudgets() {
        skillLevels.forEach { level ->
            val advice = adviceFor("Grip Types", level)
            assertNotNull(advice.general)
            assertTrue(advice.options.isEmpty())
        }
    }

    @Test
    fun bookmarkIdFormatIsUnchanged() {
        assertEquals("equipment:Racquets:Beginner", equipmentBookmarkId("Racquets", "Beginner"))
    }

    @Test
    fun focusedRecommendationShowsOnlyTheSelectedTier() {
        listOf("Racquets", "Strings & Tension", "Shoes", "Shuttles").forEach { section ->
            skillLevels.forEach { level ->
                BudgetTier.entries.forEach { tier ->
                    val focused = focusedRecommendation(section, level, tier)
                    assertTrue(focused.options.all { it.tier == tier }, "$section/$level/${tier.label} leaked another tier")
                    assertEquals(adviceFor(section, level).optionsFor(tier), focused.options)
                    // Exactly one source of advice: picks, or a tier note when there are none.
                    assertTrue(focused.options.isNotEmpty() xor (focused.note != null))
                    assertNull(focused.general)
                }
            }
        }
    }

    @Test
    fun focusedRecommendationNeverMixesSkillLevelsOrSections() {
        val beginnerValue = focusedRecommendation("Racquets", "Beginner", BudgetTier.VALUE).options.map { it.name }
        val advancedPicks = adviceFor("Racquets", "Advanced").options.map { it.name }.toSet()
        val stringPicks = adviceFor("Strings & Tension", "Beginner").options.map { it.name }.toSet()
        assertTrue(beginnerValue.isNotEmpty())
        assertTrue(beginnerValue.none { it in advancedPicks || it in stringPicks })

        val advancedValue = focusedRecommendation("Racquets", "Advanced", BudgetTier.VALUE)
        assertTrue(advancedValue.options.isEmpty())
        assertNotNull(advancedValue.note)
    }

    @Test
    fun focusedGripAdviceIsTheSameGeneralTipForEveryTier() {
        skillLevels.forEach { level ->
            val tips = BudgetTier.entries.map { focusedRecommendation("Grip Types", level, it) }
            assertTrue(tips.all { it.options.isEmpty() && it.note == null && it.general != null })
            assertEquals(1, tips.map { it.general }.distinct().size)
        }
    }

    @Test
    fun shoesAndShuttlesAreSelectableCategories() {
        assertTrue("Shoes" in equipmentSections)
        assertTrue("Shuttles" in equipmentSections)
        assertTrue(listOf("Racquets", "Strings & Tension", "Grip Types").all { it in equipmentSections }, "existing sections kept")
    }

    @Test
    fun shoesAndShuttlesHaveADistinctPickForEveryTierAndSkillLevel() {
        listOf("Shoes", "Shuttles").forEach { section ->
            val all = skillLevels.flatMap { level ->
                BudgetTier.entries.map { tier ->
                    val focused = focusedRecommendation(section, level, tier)
                    assertTrue(focused.options.isNotEmpty(), "$section/$level/${tier.label} has no pick")
                    assertNull(focused.note, "$section/$level/${tier.label} should be a real pick, not a note")
                    assertNotNull(focused.keyPoint)
                    focused.options.single()
                }
            }
            assertEquals(9, all.size)
            assertEquals(9, all.map { it.name to it.benefit }.toSet().size, "$section picks repeat")
            skillLevels.forEach { level ->
                val names = BudgetTier.entries.map { focusedRecommendation(section, level, it).options.single().name }
                assertEquals(3, names.toSet().size, "$section/$level tiers must differ")
            }
        }
    }

    @Test
    fun shoeAndShuttleGuidanceCoversTheEssentials() {
        val shoes = focusedRecommendation("Shoes", "Intermediate", BudgetTier.BALANCED)
        val shoeTip = assertNotNull(shoes.keyPoint)
        assertTrue("non-marking" in shoeTip)
        assertTrue("Running shoes" in shoeTip)
        assertTrue("ankle" in shoeTip)

        val beginnerShuttles = BudgetTier.entries.map { focusedRecommendation("Shuttles", "Beginner", it).options.single().name }
        assertTrue(beginnerShuttles.all { "Mavis" in it }, "beginners get durable nylon at every budget")
        val advancedPremium = focusedRecommendation("Shuttles", "Advanced", BudgetTier.PREMIUM)
        assertTrue("Aerosensa" in advancedPremium.options.single().name)
        val shuttleTip = assertNotNull(advancedPremium.keyPoint)
        listOf("76", "77", "78").forEach { assertTrue(it in shuttleTip) }
    }
}
