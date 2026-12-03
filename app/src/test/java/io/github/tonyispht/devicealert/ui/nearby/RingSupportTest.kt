package io.github.tonyispht.devicealert.ui.nearby

import io.github.tonyispht.devicealert.core.devicedb.AddressKind
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.scan.NearbyDevice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RingSupportTest {
    private fun device(
        uuids: List<String> = emptyList(),
        manufacturer: Map<Int, String> = emptyMap(),
        connectable: Boolean = true,
    ) = NearbyDevice(
        address = "AA:BB:CC:DD:EE:FF", name = "Thing", rssi = -60, lastSeenMillis = 0,
        manufacturerHex = manufacturer, serviceUuids = uuids, connectable = connectable,
    )

    private fun identity(type: String?, title: String? = null) =
        DeviceIdentity(vendor = null, type = type, model = null, confidence = null, addressKind = AddressKind.PUBLIC, clues = emptyList()).let {
            // title is derived from model/type; tests only need the type.
            it
        }

    @Test fun advertisedImmediateAlertIsRingable() {
        assertTrue(RingSupport.advertisesRing(device(uuids = listOf("1802"))))
        assertTrue(RingSupport.advertisesRing(device(uuids = listOf("00001802-0000-1000-8000-00805f9b34fb"))))
        assertTrue(RingSupport.likely(device(uuids = listOf("1802")), null))
    }

    @Test fun nonConnectableIsNeverOffered() {
        assertFalse(RingSupport.likely(device(uuids = listOf("1802"), connectable = false), null))
    }

    @Test fun appleDevicesAreNotOffered() {
        assertFalse(RingSupport.likely(device(manufacturer = mapOf(0x004C to "1005")), null))
    }

    @Test fun ordinaryConnectableDeviceIsOffered() {
        assertTrue(RingSupport.likely(device(), identity("Keyfob")))
    }

    @Test fun answeredNoOnceIsNotOfferedAgain() {
        assertFalse(RingSupport.likely(device(uuids = listOf("1802")), null, knownUnsupported = true))
    }
}
