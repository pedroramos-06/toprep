package app.toprep.data.remote.auth

import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.SupabaseClientState
import app.toprep.data.sync.ConnectivityMonitor
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * [AccountDeletionRepository] backed by supabase-kt `functions-kt`.
 *
 * Requires network connectivity and an active signed-in session before calling the deployed
 * `delete-account` Edge Function. `functions-kt` attaches the current user's JWT as the bearer
 * token; the publishable key is the only Supabase key in the app, and no service-role key is
 * referenced. Failures are mapped to token-free errors.
 */
class SupabaseAccountDeletionRepository(
    private val clientProvider: SupabaseClientProvider,
    private val connectivityMonitor: ConnectivityMonitor,
) : AccountDeletionRepository {
    override suspend fun deleteAccount(): AccountDeletionResult {
        if (!isOnline()) {
            return AccountDeletionResult.Failure(AccountDeletionError.Offline)
        }
        val client =
            when (val state = clientProvider.client()) {
                is SupabaseClientState.Ready -> {
                    state.client
                }

                is SupabaseClientState.NotConfigured -> {
                    return AccountDeletionResult.Failure(AccountDeletionError.NotConfigured)
                }
            }
        if (client.auth.currentAccessTokenOrNull().isNullOrBlank()) {
            return AccountDeletionResult.Failure(AccountDeletionError.NotSignedIn)
        }
        return try {
            client.functions.invoke(DELETE_ACCOUNT_FUNCTION)
            AccountDeletionResult.Success
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: RestException) {
            AccountDeletionResult.Failure(failure.statusCode.toAccountDeletionError())
        } catch (failure: HttpRequestTimeoutException) {
            AccountDeletionResult.Failure(AccountDeletionError.Network)
        } catch (failure: HttpRequestException) {
            AccountDeletionResult.Failure(AccountDeletionError.Network)
        } catch (failure: IOException) {
            AccountDeletionResult.Failure(AccountDeletionError.Network)
        } catch (failure: Exception) {
            AccountDeletionResult.Failure(AccountDeletionError.Unexpected)
        }
    }

    private suspend fun isOnline(): Boolean = try {
        connectivityMonitor.isOnline().first()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        false
    }

    private fun Int.toAccountDeletionError(): AccountDeletionError = when {
        this == 401 || this == 403 -> AccountDeletionError.Unauthorized
        this >= 500 -> AccountDeletionError.Server
        else -> AccountDeletionError.Unexpected
    }

    private companion object {
        const val DELETE_ACCOUNT_FUNCTION = "delete-account"
    }
}
