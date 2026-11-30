package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchEntryValidatorTest {
    private fun macDraft(value: String = "aa:bb:cc:dd:ee:ff", id: Long = 0) =
        WatchEntryDraft(id = id, label = "Test", matchType = MatchType.MAC, matchValue = value)

    private fun nameDraft(value: String = "Gadget", id: Long = 0, contains: Boolean = false, ignoreCase: Boolean = false) =
        WatchEntryDraft(
            id = id, label = "Test", matchType = MatchType.NAME, matchValue = value,
            nameContains = contains, nameIgnoreCase = ignoreCase,
        )

    private val existingMac = WatchEntry(
        id = 7, label = "Existing", matchType = MatchType.MAC, matchValue = "AA:BB:CC:DD:EE:FF",
    )
    private val existingName = WatchEntry(
        id = 8, label = "Existing name", matchType = MatchType.NAME, matchValue = "Gadget",
    )

    @Test fun validMacIsNormalized() {
        val r = WatchEntryValidator.validate(macDraft("aa-bb-cc-dd-ee-ff"), emptyList())
        assertTrue(r.isValid)
        assertEquals("AA:BB:CC:DD:EE:FF", r.entry?.matchValue)
        assertEquals(DEFAULT_COOLDOWN_SECONDS, r.entry?.cooldownSeconds)
        assertNull(r.entry?.minRssi)
    }

    @Test fun invalidMacRejected() {
        val r = WatchEntryValidator.validate(macDraft("AA:BB"), emptyList())
        assertEquals(setOf(ValidationError.MAC_INVALID), r.errors)
        assertNull(r.entry)
    }

    @Test fun duplicateMacRejectedAcrossFormats() {
        val r = WatchEntryValidator.validate(macDraft("aabbccddeeff"), listOf(existingMac))
        assertEquals(setOf(ValidationError.MAC_DUPLICATE), r.errors)
    }

    @Test fun editingSameEntryIsNotADuplicate() {
        val r = WatchEntryValidator.validate(macDraft("AA:BB:CC:DD:EE:FF", id = 7), listOf(existingMac))
        assertTrue(r.isValid)
    }

    @Test fun blankMacIsValueEmpty() =
        assertEquals(setOf(ValidationError.VALUE_EMPTY), WatchEntryValidator.validate(macDraft("  "), emptyList()).errors)

    @Test fun emptyLabelRejected() {
        val r = WatchEntryValidator.validate(macDraft().copy(label = "   "), emptyList())
        assertEquals(setOf(ValidationError.LABEL_EMPTY), r.errors)
    }

    @Test fun labelIsTrimmed() =
        assertEquals("Test", WatchEntryValidator.validate(macDraft().copy(label = "  Test "), emptyList()).entry?.label)

    @Test fun blankNameRejected() =
        assertEquals(setOf(ValidationError.VALUE_EMPTY), WatchEntryValidator.validate(nameDraft("   "), emptyList()).errors)

    @Test fun nameIsStoredAsTyped() {
        val r = WatchEntryValidator.validate(nameDraft(" Gadget "), emptyList())
        assertEquals(" Gadget ", r.entry?.matchValue)
    }

    @Test fun duplicateNameWithSameModeRejected() {
        val r = WatchEntryValidator.validate(nameDraft("Gadget"), listOf(existingName))
        assertEquals(setOf(ValidationError.NAME_DUPLICATE), r.errors)
    }

    @Test fun sameNameWithDifferentModeAllowed() {
        assertTrue(WatchEntryValidator.validate(nameDraft("Gadget", contains = true), listOf(existingName)).isValid)
        assertTrue(WatchEntryValidator.validate(nameDraft("gadget"), listOf(existingName)).isValid)
    }

    @Test fun macEntryDropsNameFlags() {
        val r = WatchEntryValidator.validate(macDraft().copy(nameContains = true, nameIgnoreCase = true), emptyList())
        assertFalse(r.entry!!.nameContains)
        assertFalse(r.entry!!.nameIgnoreCase)
    }

    @Test fun cooldownBounds() {
        fun cd(text: String) = WatchEntryValidator.validate(macDraft().copy(cooldownText = text), emptyList())
        assertTrue(cd("0").isValid)
        assertTrue(cd("86400").isValid)
        assertEquals(setOf(ValidationError.COOLDOWN_INVALID), cd("86401").errors)
        assertEquals(setOf(ValidationError.COOLDOWN_INVALID), cd("-1").errors)
        assertEquals(setOf(ValidationError.COOLDOWN_INVALID), cd("").errors)
        assertEquals(setOf(ValidationError.COOLDOWN_INVALID), cd("5 min").errors)
        assertEquals(300, cd(" 300 ").entry?.cooldownSeconds)
    }

    @Test fun minRssiBoundsAndOptional() {
        fun rssi(text: String) = WatchEntryValidator.validate(macDraft().copy(minRssiText = text), emptyList())
        assertNull(rssi("").entry?.minRssi)
        assertTrue(rssi("").isValid)
        assertEquals(-70, rssi("-70").entry?.minRssi)
        assertEquals(0, rssi("0").entry?.minRssi)
        assertEquals(-127, rssi("-127").entry?.minRssi)
        assertEquals(setOf(ValidationError.RSSI_INVALID), rssi("-128").errors)
        assertEquals(setOf(ValidationError.RSSI_INVALID), rssi("1").errors)
        assertEquals(setOf(ValidationError.RSSI_INVALID), rssi("abc").errors)
    }

    @Test fun multipleErrorsReportedTogether() {
        val r = WatchEntryValidator.validate(
            macDraft("x").copy(label = "", cooldownText = "x", minRssiText = "x"),
            emptyList(),
        )
        assertEquals(
            setOf(
                ValidationError.LABEL_EMPTY, ValidationError.MAC_INVALID,
                ValidationError.COOLDOWN_INVALID, ValidationError.RSSI_INVALID,
            ),
            r.errors,
        )
    }

    @Test fun enabledAndSoundArePreserved() {
        val r = WatchEntryValidator.validate(macDraft().copy(enabled = false, soundUri = "content://x"), emptyList())
        assertFalse(r.entry!!.enabled)
        assertEquals("content://x", r.entry!!.soundUri)
    }
}
