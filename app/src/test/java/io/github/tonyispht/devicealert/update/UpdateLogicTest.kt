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

class GeigerAndSortTest {
    private data class D(val id: String, val rssi: Int, val first: Long, val name: String?)
    private val a = D("a", -80, 1, "Zed")
    private val b = D("b", -50, 3, null)
    private val c = D("c", -65, 2, "alpha")
    private fun sort(mode: io.github.tonyispht.devicealert.core.NearbySortMode) =
        io.github.tonyispht.devicealert.core.NearbyOrder.sort(listOf(a, b, c), mode, { it.rssi }, { it.first }, { it.name }, { it.id }).map { it.id }

    @Test fun sortModes() {
        assertEquals(listOf("b", "c", "a"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.SIGNAL))
        assertEquals(listOf("b", "c", "a"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.NEWEST))
        assertEquals(listOf("c", "a", "b"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.NAME)) // unnamed last
    }

    @Test fun strengthAndRate() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(0f, g.strength(-120.0)); assertEquals(1f, g.strength(-30.0)); assertEquals(0.5f, g.strength(-70.0), 0.001f)
        assertTrue(g.clicksPerSecond(1f) > g.clicksPerSecond(0.5f))
        assertTrue(g.clicksPerSecond(0f) in 0.5f..1.5f)
    }

    @Test fun intervalIsBoundedAndShorterWhenFaster() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(1_000.0, g.intervalMillis(1f, (1.0 / Math.E).toFloat()).toDouble(), 5.0)
        assertTrue(g.intervalMillis(24f, 0.0001f) <= 2_500L)
        assertTrue(g.intervalMillis(24f, 0.99f) >= 15L)
        assertTrue(g.intervalMillis(24f, 0.5f) < g.intervalMillis(1f, 0.5f))
    }

    @Test fun smoothingAndTrend() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(-60.0, g.smooth(null, -60), 0.0001)
        assertEquals(-60.0 + 0.35 * -20.0, g.smooth(-60.0, -80), 0.0001)
        assertEquals(0f, g.trend(listOf(0.5f, 0.6f)))
        assertTrue(g.trend(List(6) { 0.2f } + List(6) { 0.6f }) > 0.3f)
        assertTrue(g.trend(List(6) { 0.6f } + List(6) { 0.2f }) < -0.3f)
        assertEquals(4, g.heat(0.9f)); assertEquals(0, g.heat(0.1f))
    }

    @Test fun clickWavIsValid() {
        val bytes = io.github.tonyispht.devicealert.core.ClickWav.bytes()
        assertEquals("RIFF", String(bytes, 0, 4)); assertEquals("WAVE", String(bytes, 8, 4)); assertEquals("data", String(bytes, 36, 4))
        assertEquals(44 + 280 * 2, bytes.size)
    }
}
