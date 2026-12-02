package io.github.tonyispht.devicealert.ui.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.CollectionFilter
import io.github.tonyispht.devicealert.core.CollectionRecord
import io.github.tonyispht.devicealert.core.CollectionSort
import io.github.tonyispht.devicealert.core.CollectionStats
import io.github.tonyispht.devicealert.core.CollectionStatsResult
import io.github.tonyispht.devicealert.core.CollectionView
import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.data.DeviceDayEntity
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.SeenDeviceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The rows to show, with the name to show for each, and how many there are in all. */
class CollectionListing(
    val items: List<CollectionRecord>,
    val display: Map<String, String>,
    val total: Int,
)

class CollectionOptions(
    val types: List<CollectionView.Option>,
    val vendors: List<CollectionView.Option>,
    val categories: List<Pair<DeviceCategory, Int>>,
)

class CollectionViewModel(
    private val repository: SeenDeviceRepository,
    deviceNames: DeviceNameRepository,
    private val identifier: DeviceIdentifier,
) : ViewModel() {
    val names: StateFlow<DeviceNames> =
        deviceNames.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeviceNames())

    private val records: StateFlow<List<CollectionRecord>?> =
        repository.collection.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The whole collection (not just the filtered list) as CSV text. Built off the main thread. */
    suspend fun csv(): String {
        val rs = repository.snapshot()
        val nm = names.value
        return withContext(Dispatchers.Default) {
            io.github.tonyispht.devicealert.core.CollectionCsv.format(rs, { r -> nm.find(r.address, r.name)?.name }, java.time.ZoneId.systemDefault())
        }
    }

    private val _filter = MutableStateFlow(CollectionFilter())
    val filter: StateFlow<CollectionFilter> = _filter

    private val _sort = MutableStateFlow(CollectionSort.LAST_SEEN)
    val sort: StateFlow<CollectionSort> = _sort

    /** Null until the collection has loaded. */
    val listing: StateFlow<CollectionListing?> =
        combine(records, names, _filter, _sort, identifier.revision) { rs, nm, f, s, _ ->
            if (rs == null) return@combine null
            val display = HashMap<String, String>(rs.size)
            for (r in rs) display[r.address] = CollectionView.displayName(r, nm.find(r.address, r.name)?.name)
            CollectionListing(CollectionView.apply(rs, f, s) { display.getValue(it.address) }, display, rs.size)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val options: StateFlow<CollectionOptions?> =
        records.map { rs ->
            rs?.let { CollectionOptions(CollectionView.typeOptions(it), CollectionView.vendorOptions(it), CollectionView.categoryOptions(it)) }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val stats: StateFlow<CollectionStatsResult?> =
        combine(records, identifier.revision) { rs, _ ->
            rs?.let { CollectionStats.compute(it, identifier.knownTypes(), System.currentTimeMillis()) }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setQuery(q: String) = _filter.update { it.copy(query = q) }
    fun setCategory(c: DeviceCategory?) = _filter.update { it.copy(category = c?.name) }
    fun setType(t: String?) = _filter.update { it.copy(type = t) }
    fun setVendor(v: String?) = _filter.update { it.copy(vendor = v) }
    fun setFavoritesOnly(on: Boolean) = _filter.update { it.copy(favoritesOnly = on) }
    fun setShowGroups(on: Boolean) = _filter.update { it.copy(showGroups = on) }
    fun clearFilters() = _filter.update { CollectionFilter(showGroups = it.showGroups) }
    fun setSort(s: CollectionSort) {
        _sort.value = s
    }

    fun toggleFavorite(r: CollectionRecord) {
        viewModelScope.launch { repository.setFavorite(r.address, !r.favorite) }
    }

    private inline fun <T> MutableStateFlow<T>.update(block: (T) -> T) {
        value = block(value)
    }
}

class CollectionDetailViewModel(
    private val repository: SeenDeviceRepository,
    private val deviceNames: DeviceNameRepository,
    val address: String,
) : ViewModel() {
    val record: StateFlow<CollectionRecord?> =
        repository.observe(address).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val days: StateFlow<List<DeviceDayEntity>> =
        repository.days(address).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val names: StateFlow<DeviceNames> =
        deviceNames.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeviceNames())

    fun setFavorite(on: Boolean) {
        viewModelScope.launch { repository.setFavorite(address, on) }
    }

    fun saveNotes(text: String) {
        viewModelScope.launch { repository.setNotes(address, text.take(MAX_NOTES)) }
    }

    /** Your own name for this device. Blank removes it. */
    fun saveName(text: String) {
        viewModelScope.launch { deviceNames.set(true, address, text) }
    }

    companion object {
        const val MAX_NOTES = 500
    }
}
