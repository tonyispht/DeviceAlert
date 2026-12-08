package io.github.tonyispht.devicealert.core.safety

import io.github.tonyispht.devicealert.core.follow.FollowLevel

/** One thing worth checking that a sweep heard. */
data class SweepItem(
    val address: String,
    val label: String,
    val rssi: Int,
    val tracker: Boolean,
    /** From follower memory, when it knows this device. */
    val level: FollowLevel = FollowLevel.LOW,
    val reasons: List<String> = emptyList(),
)

enum class SweepVerdict(val title: String, val advice: String) {
    COULD_NOT_SCAN("The sweep could not run", "Turn on Bluetooth and location, allow the permissions on Home, then sweep again."),
    HEARD_NOTHING("Nothing at all was heard", "That is unusual, so do not treat it as a clear result. Check Bluetooth and sweep again."),
    FOLLOWING("Something has been with you", "Check the items below. Locate or ring them, and note where you find anything."),
    CHECK("Tracker-type signals are nearby", "They may belong to you or a neighbor. Locate each one, then sweep again somewhere else."),
    TOO_SHORT("Stopped too early to say", "No tracker-type signal was heard, but some tags only transmit now and then. Run the whole sweep."),
    NONE_HEARD("No tracker-type signal heard", "This is not proof you are not tracked. GPS trackers that use the phone network, and tags that are off or near their owner, cannot be seen."),
}

object Sweep {
    const val SECONDS = 180
    /** Less listening than this, with nothing found, is no result. */
    const val MIN_SECONDS = 60

    /** [items] are the trackers and likely followers heard; [heardAny] counts devices of any kind; [seconds] is time actually scanning. */
    fun verdict(items: List<SweepItem>, heardAny: Int, seconds: Int): SweepVerdict = when {
        items.any { it.level == FollowLevel.STRONG } -> SweepVerdict.FOLLOWING
        items.isNotEmpty() -> SweepVerdict.CHECK
        seconds <= 0 -> SweepVerdict.COULD_NOT_SCAN
        heardAny == 0 -> SweepVerdict.HEARD_NOTHING
        seconds < MIN_SECONDS -> SweepVerdict.TOO_SHORT
        else -> SweepVerdict.NONE_HEARD
    }

    fun sort(items: Collection<SweepItem>): List<SweepItem> =
        items.sortedWith(compareByDescending<SweepItem> { it.level }.thenByDescending { it.tracker }.thenByDescending { it.rssi })
}
