package app.toprep.testing

import app.toprep.data.local.UserDataCleaner

class FakeUserDataCleaner : UserDataCleaner {
    var calls = 0
    var failure: Exception? = null
    var onClear: suspend () -> Unit = {}

    override suspend fun clear() {
        calls += 1
        failure?.let { failure -> throw failure }
        onClear()
    }
}
