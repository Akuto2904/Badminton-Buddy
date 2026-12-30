package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals

class PracticeClipIndexTest {
    private val clips = listOf(
        PracticeClip("a1", "Smash", 3),
        PracticeClip("b1", "Serve", 2, tag = "Serve", sizeBytes = 2048)
    )

    @Test
    fun editsOnlyChangeTitleAndTag() {
        val edit = PracticeClip("b1", "Renamed", createdAtMillis = 99, tag = "Smash", sizeBytes = 1)
        val edited = PracticeClipRules.applyEdit(clips, edit)
        val clip = edited.single { it.id == "b1" }
        assertEquals("Renamed", clip.title)
        assertEquals("Smash", clip.tag)
        assertEquals(2, clip.createdAtMillis, "timestamp can't be rewritten through an edit")
        assertEquals(2048, clip.sizeBytes, "size can't be rewritten through an edit")
        assertEquals(clips[0], edited[0], "other clips untouched")
        assertEquals(clips, PracticeClipRules.applyEdit(clips, edit.copy(id = "missing")))
    }

    /** Index entries from builds with accounts carry an owner; after the upgrade every clip is listed. */
    @Test
    fun indexFromAccountsBuildDecodesEveryClip() {
        val old = """[
            {"id":"a1","title":"Ana smash","createdAtMillis":3,"ownerEmail":"ana@club.com"},
            {"id":"b1","title":"Ben serve","createdAtMillis":2,"tag":"Serve","sizeBytes":10,"ownerEmail":"ben@club.com"},
            {"id":"old","title":"Old clip","createdAtMillis":1}
        ]"""
        val decoded = PracticeClipRules.decodeIndex(old)
        assertEquals(listOf("a1", "b1", "old"), PracticeClipRules.sorted(decoded).map { it.id })
        assertEquals("Serve", decoded.single { it.id == "b1" }.tag)
        // Rewriting the index drops the old owner field.
        assertEquals(decoded, PracticeClipRules.decodeIndex(PracticeClipRules.encodeIndex(decoded)))
        assertEquals(false, PracticeClipRules.encodeIndex(decoded).contains("ownerEmail"))
    }

    @Test
    fun unreadableIndexDecodesAsEmpty() {
        assertEquals(emptyList(), PracticeClipRules.decodeIndex("not json"))
    }
}
