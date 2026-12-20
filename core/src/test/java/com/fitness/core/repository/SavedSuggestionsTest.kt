package com.fitness.core.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSuggestionsTest {

    @Test
    fun `the exact name on its own opens with itself`() {
        assertTrue(SavedSuggestions.startsWithName("קוטג' 5%", "קוטג' 5%"))
    }

    @Test
    fun `an amount typed after the name still opens with it`() {
        assertTrue(SavedSuggestions.startsWithName("קוטג' 5% 50", "קוטג' 5%"))
        assertTrue(SavedSuggestions.startsWithName("קוטג' 5% 50 גרם", "קוטג' 5%"))
    }

    @Test
    fun `punctuation differences do not break the match`() {
        assertTrue(SavedSuggestions.startsWithName("קוטג׳ 5% 200", "קוטג' 5%"))
    }

    @Test
    fun `a name that was actually edited away does not match`() {
        assertFalse(SavedSuggestions.startsWithName("אבטיח 200", "קוטג' 5%"))
    }

    @Test
    fun `a name that only appears mid-text is not a prefix`() {
        assertFalse(SavedSuggestions.startsWithName("200 גרם קוטג' 5%", "קוטג' 5%"))
    }

    @Test
    fun `an empty name never matches`() {
        assertFalse(SavedSuggestions.startsWithName("קוטג' 5%", ""))
    }

    @Test
    fun `an empty box does not open with a real name`() {
        assertFalse(SavedSuggestions.startsWithName("", "קוטג' 5%"))
    }
}
