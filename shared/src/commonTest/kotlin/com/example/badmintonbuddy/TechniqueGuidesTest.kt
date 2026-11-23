package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TechniqueGuidesTest {
    private val techniqueCategories = listOf("Serving", "Court Movement", "Positioning", "Shot Selection")

    @Test
    fun everyTechniqueCategoryHasACompleteOfflineGuide() {
        techniqueCategories.forEach { category ->
            val guide = assertNotNull(TechniqueGuides.forCategory(category), "Missing guide for $category")
            assertTrue(guide.summary.isNotBlank())
            assertTrue(guide.steps.size >= 3 && guide.steps.none(String::isBlank), "Steps for $category")
            assertTrue(guide.mistakes.isNotEmpty() && guide.mistakes.none(String::isBlank), "Mistakes for $category")
        }
        assertEquals(techniqueCategories.size, TechniqueGuides.all.map { it.category }.distinct().size)
    }

    @Test
    fun lookupIgnoresCaseAndWhitespaceAndRejectsUnknown() {
        assertEquals("Court Movement", TechniqueGuides.forCategory("  court movement ")?.category)
        assertNull(TechniqueGuides.forCategory("Juggling"))
        assertNull(TechniqueGuides.forCategory(""))
    }
}
