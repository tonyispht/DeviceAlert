package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HideRulesTest {
    private val byName = HideRule(HideKind.NAME, "Living Room TV")
    private val byType = HideRule(HideKind.TYPE, "Headphones / earbuds")

    @Test fun nothingHiddenWithoutRules() = assertFalse(HideRules().hides(listOf("Anything"), "Phone"))

    @Test fun nameMatchesExactlyIgnoringCase() {
        val r = HideRules().with(byName)
        assertTrue(r.hides(listOf("living room tv"), null))
        assertTrue(r.hides(listOf(null, " Living Room TV "), null))
        assertFalse(r.hides(listOf("Living Room TV 2"), null))
        assertFalse(r.hides(listOf(null), null))
    }

    @Test fun typeMatches() {
        val r = HideRules().with(byType)
        assertTrue(r.hides(listOf("Buds2"), "headphones / earbuds"))
        assertFalse(r.hides(listOf("Buds2"), "Speaker"))
        assertFalse(r.hides(listOf("Headphones / earbuds"), null)) // a type rule does not match names
    }

    @Test fun addingTwiceKeepsOneAndRemoveWorks() {
        val r = HideRules().with(byName).with(HideRule(HideKind.NAME, "living room tv")).with(byType)
        assertEquals(2, r.rules.size)
        assertEquals(listOf(byType), r.without(byName).rules)
        assertTrue(HideRules().with(HideRule(HideKind.NAME, "   ")).isEmpty())
    }

    @Test fun survivesSerialization() {
        val r = HideRules().with(byName).with(byType)
        assertEquals(r.rules, HideRules.parse(r.serialize()).rules)
        assertTrue(HideRules.parse("junk\nR\tNOPE\tx\nR\tNAME\t").isEmpty())
    }
}
