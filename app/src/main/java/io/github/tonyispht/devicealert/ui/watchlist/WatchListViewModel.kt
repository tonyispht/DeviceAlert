package io.github.tonyispht.devicealert.ui.watchlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.ImportResult
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.WatchListImport
import io.github.tonyispht.devicealert.data.WatchListRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WatchListViewModel(private val repository: WatchListRepository) : ViewModel() {

    /** Null until the first load finishes. */
    val entries: StateFlow<List<WatchEntry>?> =
        repository.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(id, enabled) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    /** Summary of the last import, shown once. */
    var importSummary by mutableStateOf<ImportResult?>(null)
        private set

    fun import(text: String) {
        viewModelScope.launch {
            val result = WatchListImport.parse(text, repository.entries.first())
            result.entries.forEach { repository.save(it) }
            importSummary = result
        }
    }

    fun clearImportSummary() {
        importSummary = null
    }
}
