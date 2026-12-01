package io.github.tonyispht.devicealert.core

/** Raw form input for a watch entry. Numbers arrive as text so invalid input can be reported. */
data class WatchEntryDraft(
    val id: Long = 0,
    val label: String,
    val matchType: MatchType,
    val matchValue: String,
    val nameContains: Boolean = false,
    val nameIgnoreCase: Boolean = false,
    val cooldownText: String = DEFAULT_COOLDOWN_SECONDS.toString(),
    val minRssiText: String = "",
    val soundUri: String? = null,
    val enabled: Boolean = true,
)

enum class ValidationError {
    LABEL_EMPTY,
    VALUE_EMPTY,
    MAC_INVALID,
    MAC_DUPLICATE,
    PREFIX_INVALID,
    PREFIX_DUPLICATE,
    NAME_DUPLICATE,
    COOLDOWN_INVALID,
    RSSI_INVALID,
    RULE_INVALID,
    RULE_DUPLICATE,
}

/** [entry] is non-null exactly when [errors] is empty. */
data class ValidationResult(val entry: WatchEntry?, val errors: Set<ValidationError>) {
    val isValid: Boolean get() = errors.isEmpty()
}

object WatchEntryValidator {

    /** Validates [draft] against [existing] entries. An entry with the same id as the draft is ignored for duplicate checks. */
    fun validate(draft: WatchEntryDraft, existing: List<WatchEntry>): ValidationResult {
        val errors = linkedSetOf<ValidationError>()
        val label = draft.label.trim()
        if (label.isEmpty()) errors += ValidationError.LABEL_EMPTY

        val others = existing.filter { it.id != draft.id }
        var value = draft.matchValue
        var contains = false
        var ignoreCase = false

        when (draft.matchType) {
            MatchType.MAC -> {
                val normalized = MacAddress.normalize(draft.matchValue)
                when {
                    draft.matchValue.isBlank() -> errors += ValidationError.VALUE_EMPTY
                    normalized == null -> errors += ValidationError.MAC_INVALID
                    others.any {
                        it.matchType == MatchType.MAC && MacAddress.normalize(it.matchValue) == normalized
                    } -> errors += ValidationError.MAC_DUPLICATE
                }
                value = normalized ?: draft.matchValue
            }
            MatchType.MAC_PREFIX -> {
                val normalized = MacAddress.normalizePrefix(draft.matchValue)
                when {
                    draft.matchValue.isBlank() -> errors += ValidationError.VALUE_EMPTY
                    normalized == null -> errors += ValidationError.PREFIX_INVALID
                    others.any {
                        it.matchType == MatchType.MAC_PREFIX && MacAddress.normalizePrefix(it.matchValue) == normalized
                    } -> errors += ValidationError.PREFIX_DUPLICATE
                }
                value = normalized ?: draft.matchValue
            }
            MatchType.DEVICE_RULE -> {
                val rule = DeviceRule.parse(draft.matchValue)
                when {
                    draft.matchValue.isBlank() -> errors += ValidationError.VALUE_EMPTY
                    rule == null -> errors += ValidationError.RULE_INVALID
                    others.any {
                        it.matchType == MatchType.DEVICE_RULE && DeviceRule.parse(it.matchValue) == rule
                    } -> errors += ValidationError.RULE_DUPLICATE
                }
                value = rule?.encode() ?: draft.matchValue
            }
            MatchType.NAME -> {
                contains = draft.nameContains
                ignoreCase = draft.nameIgnoreCase
                if (draft.matchValue.isBlank()) {
                    errors += ValidationError.VALUE_EMPTY
                } else if (others.any {
                        it.matchType == MatchType.NAME &&
                            it.matchValue == draft.matchValue &&
                            it.nameContains == contains &&
                            it.nameIgnoreCase == ignoreCase
                    }
                ) {
                    errors += ValidationError.NAME_DUPLICATE
                }
            }
        }

        val cooldown = draft.cooldownText.trim().toIntOrNull()
        if (cooldown == null || cooldown !in 0..MAX_COOLDOWN_SECONDS) errors += ValidationError.COOLDOWN_INVALID

        val rssiText = draft.minRssiText.trim()
        var minRssi: Int? = null
        if (rssiText.isNotEmpty()) {
            minRssi = rssiText.toIntOrNull()
            if (minRssi == null || minRssi !in MIN_RSSI_LOWER_BOUND..MIN_RSSI_UPPER_BOUND) {
                errors += ValidationError.RSSI_INVALID
            }
        }

        if (errors.isNotEmpty()) return ValidationResult(null, errors)
        return ValidationResult(
            WatchEntry(
                id = draft.id,
                label = label,
                matchType = draft.matchType,
                matchValue = value,
                nameContains = contains,
                nameIgnoreCase = ignoreCase,
                cooldownSeconds = cooldown!!,
                soundUri = draft.soundUri,
                minRssi = minRssi,
                enabled = draft.enabled,
            ),
            emptySet(),
        )
    }
}
