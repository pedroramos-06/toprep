package app.toprep.domain.sync

import java.time.Instant

data class RecordVersion(
    val updatedAt: Instant,
    val deviceId: String,
) : Comparable<RecordVersion> {
    override fun compareTo(other: RecordVersion): Int =
        compareValuesBy(this, other, { it.updatedAt }, { it.deviceId }).coerceIn(-1, 1)
}
