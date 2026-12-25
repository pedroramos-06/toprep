# Spec: Identity — TopRep V1

_Module id: `identity` · Depends on: `foundation` · Status: approved (2026-12-23)_

## Objective

Give each user a Google-only account through Supabase Auth, keep the session usable offline, clear local data on sign-out/account change, and let a user delete their account and data. The database enforces isolation between users.

Success means: on a device with Play services, a new user taps "Continue with Google", passes onboarding, uses the app offline after signing in once, signs out to a clean state, and can delete their account from Settings.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: Android Credential Manager (`androidx.credentials`, `credentials-play-services-auth`, `googleid`) to obtain a Google ID token; `supabase-kt` `auth-kt` for token exchange and session refresh; Supabase Edge Function `supabase/functions/delete-account/index.ts` (Deno) using a server-side service-role secret; `androidx.browser` Custom Tabs for policy links.

## Commands

```bash
./gradlew test                              # unit tests
./gradlew connectedDebugAndroidTest         # UI tests (emulator with Play services for real sign-in)
./gradlew lintDebug spotlessCheck
supabase functions deploy delete-account    # deploy the account-deletion function
supabase secrets set SERVICE_ROLE_KEY=...   # set server-side secret (never committed)
```

## Project Structure

```text
app/src/main/java/app/toprep/feature/auth/       # SignInScreen, OnboardingScreen, AuthViewModel
app/src/main/java/app/toprep/feature/settings/   # Settings screen entry points for sign-out/delete
app/src/main/java/app/toprep/data/remote/auth/   # GoogleTokenGateway, AuthRepository impl, session storage
app/src/main/java/app/toprep/core/navigation/    # AuthGate (signed-out vs signed-in shell)
app/src/androidTest/java/app/toprep/feature/auth/ # UI tests with a fake gateway
supabase/functions/delete-account/index.ts       # deletes user data + auth user with service role
supabase/migrations/                             # RLS policies used by all modules
```

## Behavior

- **Sign-in screen:** brand mark, one primary button "Continue with Google", short purpose line, links to Privacy Policy and Terms (Custom Tabs; URLs from config). No email/password fields, no guest mode. If Google Play services are missing or sign-in fails, show a clear message and a Retry action.
- **Google flow:** Credential Manager requests a Google ID token for the configured server client ID; the token is exchanged with `supabase.auth.signInWith(Google)` (Google provider, nonce handled per Supabase requirements). No tokens are logged.
- **Auth gate:** auth state is `Loading` → `SignedOut` → `SignedIn`. While `Loading`, show splash. `SignedOut` shows sign-in; `SignedIn` shows the shell. Data screens are unreachable when signed out.
- **First sign-in (onboarding):** pick default rep style (Strength 3×3–5 / Hypertrophy 3×8–12 / Endurance 3×12–20) → Continue. Stored in DataStore; shown once per user. Weight unit is fixed to kg.
- **Session lifetime:** sessions persist across restarts. Offline use with an existing session is allowed even if token refresh cannot reach the network; only an explicit server rejection of refresh signs the user out (with a message). Auto-refresh and background sync are paused while signed out.
- **User change / sign-out:** cancel sync WorkManager work, close the database, clear all Room tables, watermarks, onboarding flag, and user-scoped preferences (keep `deviceId`), clear in-memory caches (Coil disk cache may stay), return to sign-in. If a different user signs in, they start from an empty local database and pull their own rows.
- **Account deletion:** Settings → Delete account → destructive confirmation dialog that states data is removed permanently. Requires network. The client calls Edge Function `delete-account` with the user's JWT; the function verifies the JWT, deletes the caller's rows in `custom_exercises`, `routines`, `sessions` and any user-scoped Storage objects, then deletes the auth user via the Admin API. On success the client clears local data and returns to sign-in. On failure the account and data remain and an error is shown. The service-role key never leaves the function environment.
- **Sync trigger:** a successful sign-in enqueues the foundation sync job; sign-out cancels it.
- **Privacy/legal:** policy URLs live in config; both screens are reachable before sign-in.

## Code Style

```kotlin
sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState

    data class SignedIn(
        val userId: String,
        val isNewUser: Boolean,
    ) : AuthState
}

interface GoogleTokenGateway {
    suspend fun getIdToken(
        serverClientId: String,
        activityContext: Context,
    ): GoogleTokenResult
}

data class GoogleIdToken(
    val idToken: String,
    val rawNonce: String,
)

sealed interface GoogleTokenResult {
    data class Success(
        val token: GoogleIdToken,
    ) : GoogleTokenResult

    data class Failure(
        val error: GoogleTokenError,
    ) : GoogleTokenResult
}

sealed interface GoogleTokenError {
    data object PlayServicesUnavailable : GoogleTokenError

    data object Cancelled : GoogleTokenError

    data object NoCredential : GoogleTokenError

    data object InvalidServerClientId : GoogleTokenError

    data object Unexpected : GoogleTokenError
}
```

The gateway generates a fresh raw nonce per attempt: Credential Manager receives its SHA-256 digest while the raw nonce travels with the ID token in `GoogleIdToken` for Supabase's Google provider exchange. `activityContext` must be Activity-backed so Credential Manager can launch its UI. Keep this snippet aligned with the frozen contract in `app/src/main/java/app/toprep/data/remote/auth/GoogleTokenGateway.kt`.

Use sealed auth states in the ViewModel; never expose the raw session/token to composables. Keep gateway/repository interfaces in `:app` so UI tests can substitute fakes.

## Testing Strategy

- **Unit/ViewModel tests:** state transitions for sign-in success, user cancel, Play services missing, network failure, token exchange rejection, first-sign-in onboarding, returning user, offline existing session, refresh rejected → signed out. Fake `GoogleTokenGateway` and fake `AuthRepository`.
- **Local clearing test (Robolectric):** populate Room + DataStore, run sign-out/user-change, assert all user tables, watermarks, and onboarding flag are empty while `deviceId` remains.
- **Edge Function test:** local invocation (or integration check against the hosted project) with a test user; verify rows are removed and the auth user no longer exists; verify a request without a valid JWT is rejected.
- **RLS verification:** SQL/manual check that user B cannot select or mutate user A's rows and cannot call `sync_apply` as user A; recorded in the verification notes.
- **UI tests:** sign-in screen renders and calls the gateway on tap; error state; onboarding selection persists; delete-account confirmation requires explicit confirm and is disabled offline.
- **Live-app verification:** `verify-toprep` journey "sign in and reach the app" with real Google account on an emulator with Play services (screenshots + session state evidence). Real sign-in is not covered by unit tests.

## Boundaries

- **Always:** clear all user-scoped local data on sign-out and before a different user's data is shown; keep OAuth secrets and service-role keys out of the app and repo; require an explicit confirmation for deletion; run deletion online only.
- **Ask first:** changes to OAuth client IDs, redirect/consent settings, auth providers, RLS policies, or the `delete-account` Edge Function contract.
- **Never:** implement email/password, add a second sign-in provider, log ID tokens/session tokens, ship `service_role` in the app, allow deletion while offline, or cache one user's local data for another user.

## Success Criteria

1. Signed-out launch shows the sign-in screen; no data destination is navigable.
2. Tapping "Continue with Google" on a device with Play services obtains an ID token and signs in; cancel/failure paths show clear messages; no token appears in logs.
3. First sign-in shows onboarding once, stores the chosen default rep style, and continues to the signed-in shell; returning users skip it.
4. Existing session works offline across restarts; only a server-rejected refresh signs the user out.
5. Sign-out clears all user data/watermarks locally, cancels sync work, and returns to sign-in.
6. Account deletion removes the caller's rows and auth user server-side, then clears local data; failures leave the account intact; requests without a valid JWT are rejected.
7. RLS check confirms no cross-user read or write path exists.
8. `verify-toprep` sign-in journey passes with evidence.

## Out of Scope (Deferred)

- Email/password or magic-link sign-in, account linking, multi-account switching, profile editing (name/avatar), biometric lock — not needed for a Google-only v1.
- Anonymous/guest use before sign-in — offline use requires having signed in once.
- Web account-deletion page and Play Store data-deletion URL — only required if publishing to Play (zero-budget v1 distributes via GitHub Releases).
- In-app privacy policy authoring — pages are hosted externally and linked.
- Sign-in with Apple/web — Android only.

## Open Questions

- None blocking. Setup tasks: create the Google Cloud OAuth client (free) and configure the Google provider in Supabase Auth; choose Privacy Policy/Terms URLs; deploy `delete-account`; add `SERVICE_ROLE_KEY` as a function secret.
