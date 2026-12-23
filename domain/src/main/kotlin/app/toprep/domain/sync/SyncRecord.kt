package app.toprep.domain.sync

import java.time.Instant

enum class AggregateKind(
    val wireName: String,
) {
    CUSTOM_EXERCISES("custom_exercises"),
    ROUTINES("routines"),
    SESSIONS("sessions"),
    ;

    companion object {
        private val allowList: Map<String, AggregateKind> = entries.associateBy { it.wireName }

        fun fromWireName(value: String): AggregateKind? = allowList[value]

        fun isAllowed(value: String): Boolean = allowList.containsKey(value)
    }
}

data class SyncRecord(
    val id: String,
    val kind: AggregateKind,
    val data: String,
    val schemaVersion: Int,
    val version: RecordVersion,
    val deletedAt: Instant? = null,
) {
    val isTombstone: Boolean
        get() = deletedAt != null
}
