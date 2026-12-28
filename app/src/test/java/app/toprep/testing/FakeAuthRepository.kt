package app.toprep.testing

import android.app.Activity
import app.toprep.core.auth.AuthState
import app.toprep.data.remote.auth.AuthNotice
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.remote.auth.SignInResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeAuthRepository(
    noticeBufferSize: Int = 1,
) : AuthRepository {
    private val authStateFlow = MutableStateFlow<AuthState>(AuthState.SignedOut)
    override val authState: StateFlow<AuthState> = authStateFlow
    private val noticeFlow = MutableSharedFlow<AuthNotice>(extraBufferCapacity = noticeBufferSize)
    override val notices: Flow<AuthNotice> = noticeFlow
    val signInContexts = mutableListOf<Activity>()
    var signOutCalls = 0
    var onSignIn: suspend (Activity) -> SignInResult = { SignInResult.Success }
    var onSignOut: suspend () -> Unit = {}

    fun setAuthState(state: AuthState) {
        authStateFlow.value = state
    }

    fun emitNotice(notice: AuthNotice) {
        check(noticeFlow.tryEmit(notice)) { "notice collector was not ready" }
    }

    override suspend fun signInWithGoogle(activityContext: Activity): SignInResult {
        signInContexts += activityContext
        return onSignIn(activityContext)
    }

    override suspend fun signOut() {
        signOutCalls += 1
        onSignOut()
    }
}
