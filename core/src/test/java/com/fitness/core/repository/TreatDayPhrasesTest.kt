package com.fitness.core.repository

import com.fitness.core.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TreatDayPhrasesTest {

    @Test
    fun `the same day always gets the same words`() {
        val first = TreatDayPhrases.of("2026-09-07", Profile.SEX_FEMALE)
        val again = TreatDayPhrases.of("2026-09-07", Profile.SEX_FEMALE)

        assertEquals(first, again)
    }

    @Test
    fun `different days do not all get the same phrase`() {
        val picks = (1..28).map { day ->
            TreatDayPhrases.of("2026-09-%02d".format(day), Profile.SEX_MALE)
        }

        assertTrue("every day picked the same phrase", picks.toSet().size > 1)
    }

    @Test
    fun `an unknown sex never gets a gendered phrase`() {
        // The pool has to be safe by construction, not by luck of the hash.
        val gendered = listOf("איזו אלופה את", "תיהני מזה", "איזה אלוף אתה", "תיהנה מזה")

        (1..31).forEach { day ->
            val phrase = TreatDayPhrases.of("2026-01-%02d".format(day), null)
            assertFalse("day $day got \"$phrase\"", phrase in gendered)
        }
    }

    @Test
    fun `each pool can produce its own gendered line`() {
        val feminine = (1..31).map { TreatDayPhrases.of("2026-03-%02d".format(it), Profile.SEX_FEMALE) }
        val masculine = (1..31).map { TreatDayPhrases.of("2026-03-%02d".format(it), Profile.SEX_MALE) }

        assertTrue(feminine.any { it == "איזו אלופה את" })
        assertTrue(masculine.any { it == "איזה אלוף אתה" })
        assertFalse(feminine.any { it == "איזה אלוף אתה" })
        assertFalse(masculine.any { it == "איזו אלופה את" })
    }

    @Test
    fun `nothing is ever blank`() {
        listOf(Profile.SEX_MALE, Profile.SEX_FEMALE, null, "unset").forEach { sex ->
            assertTrue(TreatDayPhrases.of("2026-09-07", sex).isNotBlank())
        }
    }
}
