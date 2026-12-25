package app.toprep.di

import android.content.Context
import app.toprep.data.remote.SupabaseClientProvider
import app.toprep.data.remote.auth.AuthRepository
import app.toprep.data.remote.auth.AuthSessionBackend
import app.toprep.data.remote.auth.CredentialManagerGoogleTokenGateway
import app.toprep.data.remote.auth.GoogleTokenGateway
import app.toprep.data.remote.auth.IdentityConfig
import app.toprep.data.remote.auth.SupabaseAuthRepository
import app.toprep.data.remote.auth.SupabaseAuthSessionBackend
import app.toprep.data.settings.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {
    @Provides
    @Singleton
    fun provideGoogleTokenGateway(
        @ApplicationContext context: Context,
    ): GoogleTokenGateway = CredentialManagerGoogleTokenGateway(context)

    @Provides
    @Singleton
    fun provideIdentityConfig(): IdentityConfig = IdentityConfig.fromBuildConfig()

    @Provides
    @Singleton
    fun provideAuthSessionBackend(clientProvider: SupabaseClientProvider): AuthSessionBackend =
        SupabaseAuthSessionBackend(clientProvider)

    @Provides
    @Singleton
    fun provideAuthRepository(
        googleTokenGateway: GoogleTokenGateway,
        authSessionBackend: AuthSessionBackend,
        settingsRepository: SettingsRepository,
        identityConfig: IdentityConfig,
    ): AuthRepository = SupabaseAuthRepository(
        googleTokenGateway = googleTokenGateway,
        authSessionBackend = authSessionBackend,
        settingsRepository = settingsRepository,
        identityConfig = identityConfig,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
}
