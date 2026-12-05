package com.example

import com.example.guard.GuardKeywordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardKeywordMatcherTest {
    @Test
    fun matchesExactKeyword() {
        assertTrue(GuardKeywordMatcher.matches("where are you", "where are you"))
    }

    @Test
    fun matchesPunctuationAndEmoji() {
        assertTrue(GuardKeywordMatcher.matches("Hey… WHERE are you?? 😭", "where are you"))
    }

    @Test
    fun stripsZeroWidthCharacters() {
        assertTrue(GuardKeywordMatcher.matches("where\u200B are you", "where are you"))
    }

    @Test
    fun handlesNonBreakingSpaces() {
        assertTrue(GuardKeywordMatcher.matches("where\u00A0are\u00A0you", "where are you"))
    }

    @Test
    fun expandsChatAbbreviations() {
        assertTrue(GuardKeywordMatcher.matches("bro where u at", "where are you"))
        assertTrue(GuardKeywordMatcher.matches("where r u", "where are you"))
        assertTrue(GuardKeywordMatcher.matches("wru", "where are you"))
    }

    @Test
    fun matchesCompactPhrase() {
        assertTrue(GuardKeywordMatcher.matches("whereareyou", "where are you"))
    }

    @Test
    fun respectsWordBoundaries() {
        assertFalse(GuardKeywordMatcher.matches("that was helpful", "help"))
        assertNull(GuardKeywordMatcher.firstMatch("that was helpful", "help"))
    }

    @Test
    fun doesNotMatchUnrelatedMessage() {
        assertFalse(GuardKeywordMatcher.matches("where is the meeting", "where are you"))
    }

    @Test
    fun parsesMultipleKeywords() {
        val keywords = GuardKeywordMatcher.parseKeywords("help me, where are you; wru")
        assertEquals(listOf("help me", "where are you", "wru"), keywords)
        assertTrue(GuardKeywordMatcher.matches("please help me now", "help me, where are you"))
    }

    @Test
    fun reportsMatchedKeyword() {
        assertEquals(
            "help me",
            GuardKeywordMatcher.firstMatch("please help me now", "where are you, help me"),
        )
    }

    @Test
    fun supportsBengaliKeyword() {
        assertTrue(GuardKeywordMatcher.matches("তুমি কোথায় আছো?", "কোথায় আছো"))
    }

    @Test
    fun blankInputDoesNotMatch() {
        assertFalse(GuardKeywordMatcher.matches("   ", "where are you"))
        assertFalse(GuardKeywordMatcher.matches("where are you", "   "))
    }
}
