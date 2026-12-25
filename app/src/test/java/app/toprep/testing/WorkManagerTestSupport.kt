package app.toprep.testing

import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.UUID

internal fun activeUniqueWork(
    workManager: WorkManager,
    uniqueWorkName: String,
): List<WorkInfo> = workManager
    .getWorkInfosForUniqueWork(uniqueWorkName)
    .get()
    .filter { info -> info.state == WorkInfo.State.ENQUEUED }

internal fun awaitWork(
    workManager: WorkManager,
    workId: UUID,
    predicate: (WorkInfo) -> Boolean,
): WorkInfo {
    val deadline = System.currentTimeMillis() + 5_000
    var last: WorkInfo? = null
    while (System.currentTimeMillis() < deadline) {
        last = workManager.getWorkInfoById(workId).get()
        if (last != null && predicate(last)) return last
        Thread.sleep(10)
    }
    error("Timed out waiting for work $workId; last state=$last")
}
