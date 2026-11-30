package io.github.tonyispht.devicealert.ui.watchlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.DEFAULT_COOLDOWN_SECONDS
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.ValidationError
import io.github.tonyispht.devicealert.core.WatchEntryDraft
import io.github.tonyispht.devicealert.core.WatchEntryValidator
import io.github.tonyispht.devicealert.data.WatchListRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class FormState(
    val label: String = "",
    val matchType: MatchType = MatchType.MAC,
    val matchValue: String = "",
    val nameContains: Boolean = false,
    val nameIgnoreCase: Boolean = false,
    val cooldownText: String = DEFAULT_COOLDOWN_SECONDS.toString(),
    val minRssiText: String = "",
    val enabled: Boolean = true,
    val errors: Set<ValidationError> = emptySet(),
)

/** Values from Scan nearby used to start a new entry. */
data class FormPrefill(val matchType: MatchType, val matchValue: String, val label: String)

/** Drives the add/edit form. [editId] is null when adding a new entry. */
class WatchEntryFormViewModel(
    private val repository: WatchListRepository,
    private val editId: Long?,
    prefill: FormPrefill? = null,
) : ViewModel() {

    var form by mutableStateOf(
        prefill?.let { FormState(label = it.label, matchType = it.matchType, matchValue = it.matchValue) } ?: FormState(),
    )
        private set
    var loading by mutableStateOf(editId != null)
        private set
    var notFound by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var saveFailed by mutableStateOf(false)
        private set
    /** True once the entry was stored; the screen then closes. */
    var saved by mutableStateOf(false)
        private set

    // Not editable yet (custom sounds arrive in a later phase), but kept so editing never drops it.
    private var soundUri: String? = null

    init {
        if (editId != null) {
            viewModelScope.launch {
                val entry = repository.get(editId)
                if (entry == null) {
                    notFound = true
                } else {
                    soundUri = entry.soundUri
                    form = FormState(
                        label = entry.label,
                        matchType = entry.matchType,
                        matchValue = entry.matchValue,
                        nameContains = entry.nameContains,
                        nameIgnoreCase = entry.nameIgnoreCase,
                        cooldownText = entry.cooldownSeconds.toString(),
                        minRssiText = entry.minRssi?.toString() ?: "",
                        enabled = entry.enabled,
                    )
                }
                loading = false
            }
        }
    }

    fun update(transform: (FormState) -> FormState) {
        form = transform(form).copy(errors = emptySet())
        saveFailed = false
    }

    fun save() {
        if (saving || loading) return
        saving = true
        saveFailed = false
        viewModelScope.launch {
            try {
                val draft = WatchEntryDraft(
                    id = editId ?: 0L,
                    label = form.label,
                    matchType = form.matchType,
                    matchValue = form.matchValue,
                    nameContains = form.nameContains,
                    nameIgnoreCase = form.nameIgnoreCase,
                    cooldownText = form.cooldownText,
                    minRssiText = form.minRssiText,
                    soundUri = soundUri,
                    enabled = form.enabled,
                )
                val result = WatchEntryValidator.validate(draft, repository.entries.first())
                val entry = result.entry
                if (entry == null) {
                    form = form.copy(errors = result.errors)
                } else {
                    repository.save(entry)
                    saved = true
                }
            } catch (e: Exception) {
                saveFailed = true
            } finally {
                saving = false
            }
        }
    }
}
