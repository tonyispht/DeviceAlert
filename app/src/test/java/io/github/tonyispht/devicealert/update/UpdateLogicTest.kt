package io.github.tonyispht.devicealert.update

import io.github.tonyispht.devicealert.core.AppVersion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateLogicTest {
    @get:Rule val folder = TemporaryFolder()

    private val base = "https://github.com/tonyispht/DeviceAlert/releases/download"

    private fun release(tag: String, pre: Boolean = false, draft: Boolean = false, asset: String = "DeviceAlert-${tag.removePrefix("v")}.apk", digest: String? = "sha256:ABCD", url: String? = null) = """
        {"tag_name":"$tag","draft":$draft,"prerelease":$pre,"body":"notes for $tag","assets":[
          {"name":"$asset","size":1000,"digest":${if (digest == null) "null" else "\"$digest\""},
           "browser_download_url":"${url ?: "$base/$tag/$asset"}"}]}
    """.trimIndent()

    @Test fun versionOrdering() {
        assertTrue(AppVersion.isNewer("v0.2.1", "0.2.0"))
        assertTrue(AppVersion.isNewer("0.10.0", "0.9.9"))
        assertFalse(AppVersion.isNewer("0.2.0", "0.2.0"))
        assertFalse(AppVersion.isNewer("v0.1.9", "0.2.0"))
        assertTrue(AppVersion.isNewer("1.0", "0.9.9"))
        assertFalse(AppVersion.isNewer("not-a-version", "0.2.0"))
    }

    @Test fun picksNewestAndLowercasesDigest() {
        val json = "[" + release("v0.2.1") + "," + release("v0.3.0") + "," + release("v0.2.0") + "]"
        val u = ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = true)
        assertNotNull(u)
        assertEquals("0.3.0", u!!.versionName)
        assertEquals("abcd", u.sha256)
    }

    @Test fun upToDateGivesNull() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.2.0") + "]", "0.2.0", true))
    }

    @Test fun skipsDraftsAndHonoursPrereleaseSetting() {
        val json = "[" + release("v0.3.0", draft = true) + "," + release("v0.2.5", pre = true) + "]"
        assertNull(ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = false))
        assertEquals("0.2.5", ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = true)?.versionName)
    }

    @Test fun ignoresReleasesWithoutApkOrWithForeignUrls() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", asset = "notes.txt") + "]", "0.2.0", true))
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", url = "https://evil.example/x.apk") + "]", "0.2.0", true))
    }

    @Test fun missingDigestIsNullAndBadJsonIsNull() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", digest = null) + "]", "0.2.0", true)?.sha256)
        assertNull(ReleaseParser.newestUpdate("not json", "0.2.0", true))
    }

    @Test fun downloadUrlAndHostAllowlist() {
        assertTrue(UpdateConfig.isAllowedDownloadUrl("$base/v1/a.apk"))
        assertFalse(UpdateConfig.isAllowedDownloadUrl("http://github.com/tonyispht/DeviceAlert/releases/download/v1/a.apk"))
        assertFalse(UpdateConfig.isAllowedDownloadUrl("$base/../../evil.apk"))
        assertTrue(UpdateConfig.isAllowedFinalHost("objects.githubusercontent.com"))
        assertFalse(UpdateConfig.isAllowedFinalHost("evil.example"))
        assertFalse(UpdateConfig.isAllowedFinalHost("githubusercontent.com.evil.example"))
    }

    @Test fun sha256OfKnownBytes() {
        val f = File(folder.root, "x").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.hex(f))
    }

    @Test fun autoCheckRule() {
        val day = AutoUpdateCheck.INTERVAL_MILLIS
        assertFalse(AutoUpdateCheck.isDue(false, 0, 1_000))
        assertTrue(AutoUpdateCheck.isDue(true, 0, 1_000))
        assertFalse(AutoUpdateCheck.isDue(true, 1_000, 1_000 + day - 1))
        assertTrue(AutoUpdateCheck.isDue(true, 1_000, 1_000 + day))
        assertTrue(AutoUpdateCheck.isDue(true, 5_000, 1_000)) // clock went backwards
    }
}

class FlashSpecTest {
    @Test fun flashDurationIsClamped() {
        assertEquals(5, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(1))
        assertEquals(10, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(10))
        assertEquals(30, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(120))
    }
}

class NearbyOrderTest {
    private data class D(val id: String, val rssi: Int)
    private fun merge(shown: List<D>, latest: List<D>) =
        io.github.tonyispht.devicealert.core.NearbyOrder.merge(shown, latest, { it.id }, { it.rssi })

    @Test fun shownRowsKeepPositionWhileValuesUpdate() {
        val shown = listOf(D("a", -50), D("b", -60), D("c", -70))
        val latest = listOf(D("c", -40), D("a", -55), D("b", -90)) // c is now strongest
        val result = merge(shown, latest)
        assertEquals(listOf("a", "b", "c"), result.map { it.id })
        assertEquals(-40, result.last().rssi)
    }

    @Test fun newDevicesGoToTheBottomStrongestFirst() {
        val result = merge(listOf(D("a", -50)), listOf(D("a", -50), D("x", -80), D("y", -45)))
        assertEquals(listOf("a", "y", "x"), result.map { it.id })
    }

    @Test fun clearedListEmpties() {
        assertEquals(emptyList<D>(), merge(listOf(D("a", -50)), emptyList()))
    }

    @Test fun signalLevels() {
        val n = io.github.tonyispht.devicealert.core.NearbyOrder
        assertEquals(4, n.signalLevel(-45)); assertEquals(3, n.signalLevel(-65)); assertEquals(2, n.signalLevel(-75)); assertEquals(1, n.signalLevel(-95))
    }
}
