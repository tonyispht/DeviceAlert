package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MacAddressTest {
    @Test fun normalizesLowercaseColons() = assertEquals("AA:BB:CC:DD:EE:FF", MacAddress.normalize("aa:bb:cc:dd:ee:ff"))
    @Test fun normalizesDashes() = assertEquals("AA:BB:CC:DD:EE:FF", MacAddress.normalize("aa-bb-cc-dd-ee-ff"))
    @Test fun normalizesBare() = assertEquals("AA:BB:CC:DD:EE:FF", MacAddress.normalize("AABBCCDDEEFF"))
    @Test fun trimsWhitespace() = assertEquals("AA:BB:CC:DD:EE:FF", MacAddress.normalize("  aa:bb:cc:dd:ee:ff \n"))
    @Test fun keepsAlreadyNormalized() = assertEquals("01:23:45:67:89:AB", MacAddress.normalize("01:23:45:67:89:AB"))

    @Test fun rejectsTooShort() = assertNull(MacAddress.normalize("AA:BB:CC:DD:EE"))
    @Test fun rejectsTooLong() = assertNull(MacAddress.normalize("AA:BB:CC:DD:EE:FF:00"))
    @Test fun rejectsNonHex() = assertNull(MacAddress.normalize("GG:BB:CC:DD:EE:FF"))
    @Test fun rejectsMixedSeparators() = assertNull(MacAddress.normalize("AA:BB-CC:DD-EE:FF"))
    @Test fun rejectsEmpty() = assertNull(MacAddress.normalize(""))
    @Test fun rejectsSingleDigitGroups() = assertNull(MacAddress.normalize("A:B:C:D:E:F"))
    @Test fun rejectsBareWrongLength() = assertNull(MacAddress.normalize("AABBCCDDEEF"))

    @Test fun isValid() {
        assertTrue(MacAddress.isValid("aa:bb:cc:dd:ee:ff"))
        assertFalse(MacAddress.isValid("nope"))
    }
}
