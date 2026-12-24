package app.toprep.di

import android.content.Context
import app.toprep.data.remote.auth.CredentialManagerGoogleTokenGateway
import app.toprep.data.remote.auth.GoogleTokenGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {
    @Provides
    @Singleton
    fun provideGoogleTokenGateway(
        @ApplicationContext context: Context,
    ): GoogleTokenGateway = CredentialManagerGoogleTokenGateway(context)
}
