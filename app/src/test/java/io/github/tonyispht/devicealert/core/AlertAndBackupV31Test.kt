package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.guard.GuardConfig
import io.github.tonyispht.devicealert.core.guard.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertAndBackupV31Test {
    private val mac = "AA:BB:CC:DD:EE:01"

    @Test fun eachKindOfAlertGetsTheRightExtraButton() {
        assertEquals(AlertAction.LOCATE, AlertActionPlan.forNotification(AlertKind.WATCH, 1, listOf(mac)))
        assertEquals(AlertAction.MINE, AlertActionPlan.forNotification(AlertKind.TRACKER, -1, listOf(mac)))
        assertEquals(AlertAction.NOT_THIS, AlertActionPlan.forNotification(AlertKind.CLUSTER, -4000, listOf("wifi:x")))
        assertNull(AlertActionPlan.forNotification(AlertKind.SENSOR, -3005, listOf(mac)))
        assertNull(AlertActionPlan.forNotification(AlertKind.WIFI, 1, listOf(mac)))
    }

    @Test fun negativeEntryIdsMapBackToTheirSource() {
        val category = DeviceCategory.entries[1]
        assertEquals(category, AlertActionPlan.categoryOf(CategoryWatch.FIRST_ID - 1))
        assertEquals(7L, AlertActionPlan.sensorRuleOf(SensorRules.entryIdFor(7)))
        assertNull(AlertActionPlan.sensorRuleOf(-4000))
        assertTrue(AlertAction.DISABLE_CATEGORY in AlertActionPlan.forDetails(AlertKind.WATCH, CategoryWatch.FIRST_ID, listOf(mac)))
    }

    @Test fun snoozesAreHandedOutForSavingAndReadBack() {
        var saved = emptyMap<String, Long>()
        val clock = FakeClock()
        SnoozeBook(clock, onChange = { saved = it }).snooze(mac, 60_000)
        assertTrue(SnoozeBook(clock, saved).isSnoozed(mac))
        clock.advance(60_000)
        assertFalse(SnoozeBook(clock, saved).isSnoozed(mac))
    }

    @Test fun backupCarriesSetupPlacesAndSounds() {
        val settings = AppSettings(snoozeMinutes = 45, trackerAlerts = true, watchedCategories = setOf("AUDIO"), soundUri = "content://s/1")
        val extras = BackupExtras(
            SettingsBackup.toMap(settings), true, GuardConfig(followPlaces = 4),
            listOf(SavedPlace(1, "Home", setOf("a"), emptySet(), setOf("fp:x|y,z"))),
            mapOf("alerting" to "hacking", "ignored" to "wifi:My Net\u001F$mac"),
        )
        val entry = WatchEntry(label = "Dog", matchType = MatchType.MAC, matchValue = mac, soundUri = "content://s/2")
        val data = Backup.parse(Backup.format(listOf(entry), DeviceNames(), extras = extras))!!
        assertEquals("content://s/2", data.entries.single().soundUri)
        assertEquals(extras, data.extras)
        assertEquals(settings, SettingsBackup.apply(AppSettings(), data.extras.settings))
        assertEquals("content://s/2", Backup.plan(data, emptyList()).entries.single().soundUri)
    }

    @Test fun oldBackupsHaveNoSetupToApply() {
        val data = Backup.parse(Backup.HEADER + "\nE\tDog\tMAC\t$mac\t0\t0\t300\t\t1\n")!!
        assertEquals(BackupExtras(), data.extras)
        assertNull(data.entries.single().soundUri)
    }

    @Test fun alertTrackerNeedsASecondPlaceOrALongWait() {
        val w = TrackerWatch()
        fun see(w: TrackerWatch, minute: Int, place: Int, saved: Boolean) =
            w.onSighting(mac, -60, minute * 60_000L, place, saved, requireMovement = true)
        assertTrue((0..120 step 2).none { see(w, it, 1, true) })
        assertTrue(see(w, 122, 2, false))
        val lingering = TrackerWatch()
        assertEquals(30, (0..40 step 2).first { see(lingering, it, 1000, false) })
    }

    @Test fun guardScansBroadlyOnScreenAndByMakerWithTheScreenOff() {
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(emptyList(), screenOn = true, guard = true))
        val off = ScanPlanner.plan(emptyList(), screenOn = false, guard = true) as ScanPlan.Filtered
        assertEquals((ScanPlanner.NEW_DEVICE_FILTERS + ScanPlanner.TRACKER_FILTERS).toSet(), off.filters.toSet())
    }
}
