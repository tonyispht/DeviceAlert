package io.github.tonyispht.devicealert.ui.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.data.DetectionEntity
import io.github.tonyispht.devicealert.data.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val repository: HistoryRepository,
) : ViewModel() {
    /** Null until the first load finishes. */
    val entries: StateFlow<List<DetectionEntity>?> =
        repository.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clear() {
        viewModelScope.launch { repository.clear() }
    }
}

class DetectionDetailsViewModel(private val repository: HistoryRepository, private val id: Long) : ViewModel() {
    var detection by mutableStateOf<DetectionEntity?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set

    /** What the last button did. */
    var message by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            detection = repository.get(id)
            loaded = true
        }
    }
}
