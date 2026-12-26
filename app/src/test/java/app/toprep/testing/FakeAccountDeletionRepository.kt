package app.toprep.testing

import app.toprep.data.remote.auth.AccountDeletionError
import app.toprep.data.remote.auth.AccountDeletionRepository
import app.toprep.data.remote.auth.AccountDeletionResult
import java.io.IOException

class FakeAccountDeletionRepository : AccountDeletionRepository {
    var calls = 0
    var onDelete: suspend () -> AccountDeletionResult = { AccountDeletionResult.Success }

    fun succeed(): FakeAccountDeletionRepository = apply {
        onDelete = { AccountDeletionResult.Success }
    }

    fun fail(error: AccountDeletionError = AccountDeletionError.Unexpected): FakeAccountDeletionRepository = apply {
        onDelete = { AccountDeletionResult.Failure(error) }
    }

    fun throwError(): FakeAccountDeletionRepository = apply {
        onDelete = { throw IOException("deletion failed") }
    }

    override suspend fun deleteAccount(): AccountDeletionResult {
        calls += 1
        return onDelete()
    }
}
