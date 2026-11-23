package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PracticeClipOwnershipTest {
    private val ana = "ana@club.com"
    private val ben = "ben@club.com"
    private val clips = listOf(
        PracticeClip("a1", "Ana smash", 3, ownerEmail = ana),
        PracticeClip("b1", "Ben serve", 2, ownerEmail = ben),
        PracticeClip("old", "Old clip", 1) // recorded before clips were per-account
    )

    @Test
    fun eachAccountSeesOnlyItsOwnClips() {
        assertEquals(listOf("a1"), PracticeClipOwnership.visibleTo(clips, ana).map { it.id })
        assertEquals(listOf("b1"), PracticeClipOwnership.visibleTo(clips, ben).map { it.id })
        assertEquals(emptyList(), PracticeClipOwnership.visibleTo(clips, null), "signed out sees nothing")
        assertTrue(PracticeClipOwnership.canAccess(clips, "a1", ana))
        assertFalse(PracticeClipOwnership.canAccess(clips, "a1", ben), "can't open another account's clip by id")
        assertFalse(PracticeClipOwnership.canAccess(clips, "old", ben))
    }

    @Test
    fun legacyClipsGoOnlyToTheOriginalAccount() {
        assertEquals(clips, PracticeClipOwnership.claimLegacy(clips, ben, legacyOwner = ana))
        val claimed = PracticeClipOwnership.claimLegacy(clips, ana, legacyOwner = ana)
        assertEquals(listOf("a1", "old"), PracticeClipOwnership.visibleTo(claimed, ana).map { it.id })
        assertEquals(ben, claimed.single { it.id == "b1" }.ownerEmail, "other accounts' clips untouched")
        // Once the original account is gone (legacy owner cleared), nobody claims them.
        assertEquals(clips, PracticeClipOwnership.claimLegacy(clips, ben, legacyOwner = null))
    }

    @Test
    fun editsOnlyChangeTheOwnersTitleAndTag() {
        val hijack = PracticeClip("b1", "Renamed", 99, tag = "Smash", sizeBytes = 1, ownerEmail = ana)
        assertEquals(clips, PracticeClipOwnership.applyUpdate(clips, hijack, ana), "Ana can't edit Ben's clip")
        assertEquals(clips, PracticeClipOwnership.applyUpdate(clips, hijack, null))

        val edited = PracticeClipOwnership.applyUpdate(clips, hijack, ben).single { it.id == "b1" }
        assertEquals("Renamed", edited.title)
        assertEquals("Smash", edited.tag)
        assertEquals(ben, edited.ownerEmail, "owner can't be reassigned through an edit")
        assertEquals(2, edited.createdAtMillis)
    }

    @Test
    fun deletionTargetsOnlyThatAccountsClips() {
        assertEquals(listOf("a1"), PracticeClipOwnership.idsOwnedBy(clips, ana))
        assertEquals(emptyList(), PracticeClipOwnership.idsOwnedBy(clips, "nobody@club.com"))
    }
}
