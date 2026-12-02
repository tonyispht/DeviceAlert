package io.github.tonyispht.devicealert.core

enum class CollectionSort { NEWEST, LAST_SEEN, MOST_SEEN, STRONGEST, NAME }

/** What the Collection list is narrowed to. Null or blank means no limit. */
data class CollectionFilter(
    val query: String = "",
    /** [DeviceCategory] name. */
    val category: String? = null,
    val type: String? = null,
    val vendor: String? = null,
    val favoritesOnly: Boolean = false,
    /** Rows that stand for many rotating-address devices, such as "Apple device (rotating address)". */
    val showGroups: Boolean = true,
) {
    val active: Boolean get() = query.isNotBlank() || category != null || type != null || vendor != null || favoritesOnly || !showGroups
}

object CollectionView {
    /** The name shown for a device: your name, else the name read from it, else the one it advertises, else its identified title. */
    fun displayName(r: CollectionRecord, customName: String?): String =
        customName?.takeIf { it.isNotBlank() } ?: r.readName?.takeIf { it.isNotBlank() } ?: r.name?.takeIf { it.isNotBlank() }
            ?: r.title?.takeIf { it.isNotBlank() } ?: r.type.orEmpty()

    private fun same(a: String?, b: String?) = a != null && b != null && a.equals(b, ignoreCase = true)

    /** Whether every word of [query] appears in the device's name, type, vendor, model, notes or address. */
    fun matches(r: CollectionRecord, query: String, displayName: String): Boolean {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = buildString {
            append(displayName).append('\n')
            for (s in listOf(r.name, r.readName, r.model, r.title, r.type, r.vendor, r.notes, r.address)) if (!s.isNullOrBlank()) append(s).append('\n')
            append(r.address.replace(":", ""))
            DeviceCategory.entries.firstOrNull { it.name == r.category }?.let { append('\n').append(it.label) }
        }.lowercase()
        return words.all { hay.contains(it) }
    }

    fun apply(
        records: List<CollectionRecord>,
        filter: CollectionFilter,
        sort: CollectionSort,
        nameOf: (CollectionRecord) -> String,
    ): List<CollectionRecord> {
        val named = records.filter { r ->
            (filter.showGroups || !r.isGroup) &&
                (!filter.favoritesOnly || r.favorite) &&
                (filter.category == null || r.category == filter.category) &&
                (filter.type == null || same(r.type, filter.type)) &&
                (filter.vendor == null || same(r.vendor, filter.vendor))
        }.map { it to nameOf(it) }.filter { (r, n) -> matches(r, filter.query, n) }
        val byAddress = compareBy<Pair<CollectionRecord, String>> { it.first.address }
        val order: Comparator<Pair<CollectionRecord, String>> = when (sort) {
            CollectionSort.NEWEST -> compareByDescending<Pair<CollectionRecord, String>> { it.first.firstSeenMillis }
            CollectionSort.LAST_SEEN -> compareByDescending { it.first.lastSeenMillis }
            CollectionSort.MOST_SEEN -> compareByDescending<Pair<CollectionRecord, String>> { it.first.daysSeen }.thenByDescending { it.first.sightings }
            CollectionSort.STRONGEST -> compareByDescending { it.first.maxRssi }
            CollectionSort.NAME -> compareBy<Pair<CollectionRecord, String>> { it.second.isBlank() }.thenBy { it.second.lowercase() }
        }
        return named.sortedWith(order.then(byAddress)).map { it.first }
    }

    class Option(val value: String, val count: Int)

    /** Values to offer in the type and vendor filters, most common first. */
    fun typeOptions(records: List<CollectionRecord>): List<Option> = options(records.mapNotNull { it.type })

    fun vendorOptions(records: List<CollectionRecord>): List<Option> = options(records.mapNotNull { it.vendor })

    private fun options(values: List<String>): List<Option> =
        values.map { it.trim() }.filter { it.isNotEmpty() }
            .groupBy { it.lowercase() }
            .map { (_, v) -> Option(v.first(), v.size) }
            .sortedWith(compareByDescending<Option> { it.count }.thenBy { it.value.lowercase() })

    /** Categories that have at least one device, with counts, in the app's usual order. */
    fun categoryOptions(records: List<CollectionRecord>): List<Pair<DeviceCategory, Int>> {
        val counts = records.mapNotNull { r -> DeviceCategory.entries.firstOrNull { it.name == r.category } }.groupingBy { it }.eachCount()
        return DeviceCategory.entries.filter { it in counts }.map { it to counts.getValue(it) }
    }
}

class ChecklistItem(val type: String, val collected: Boolean)

class ChecklistGroup(val category: DeviceCategory, val items: List<ChecklistItem>) {
    val collected: Int get() = items.count { it.collected }
}

class CollectionStatsResult(
    /** Single devices (rotating-address group rows are counted separately). */
    val total: Int,
    val groups: Int,
    val newThisWeek: Int,
    /** Devices per category. A null category is "not recognised". */
    val byCategory: List<Pair<DeviceCategory?, Int>>,
    val typesCollected: Int,
    val typesKnown: Int,
    /** Collected types the device database does not list (for example ones you taught the app). */
    val otherTypes: Int,
    val checklist: List<ChecklistGroup>,
)

object CollectionStats {
    const val WEEK_MILLIS = 7L * 24 * 60 * 60 * 1000

    /** [knownTypes] are the types the device database can identify. A type counts as collected once any device (or group) has it. */
    fun compute(records: List<CollectionRecord>, knownTypes: Collection<String>, nowMillis: Long): CollectionStatsResult {
        val singles = records.filter { !it.isGroup }
        val byCategory = singles.groupBy { r -> DeviceCategory.entries.firstOrNull { it.name == r.category } }
            .map { (c, v) -> c to v.size }
            .sortedWith(compareByDescending<Pair<DeviceCategory?, Int>> { it.second }.thenBy { it.first?.ordinal ?: Int.MAX_VALUE })
        val have = records.mapNotNull { it.type?.trim()?.lowercase()?.takeIf { t -> t.isNotEmpty() } }.toSet()
        val known = LinkedHashMap<String, String>()
        for (t in knownTypes) {
            val clean = t.trim()
            if (clean.isNotEmpty() && clean != "-") known.putIfAbsent(clean.lowercase(), clean)
        }
        val checklist = known.entries
            .groupBy { DeviceCategory.of(it.value) ?: DeviceCategory.OTHER }
            .map { (cat, entries) ->
                ChecklistGroup(cat, entries.map { ChecklistItem(it.value, it.key in have) }.sortedWith(compareBy({ !it.collected }, { it.type.lowercase() })))
            }
            .sortedBy { it.category.ordinal }
        return CollectionStatsResult(
            total = singles.size,
            groups = records.size - singles.size,
            newThisWeek = singles.count { nowMillis - it.firstSeenMillis < WEEK_MILLIS },
            byCategory = byCategory,
            typesCollected = known.keys.count { it in have },
            typesKnown = known.size,
            otherTypes = have.count { it !in known },
            checklist = checklist,
        )
    }
}
