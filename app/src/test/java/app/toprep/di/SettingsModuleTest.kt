package app.toprep.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.toprep.domain.model.RepStyle
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsModuleTest {
    @Test
    fun providesDataStoreBackedSettingsRepository() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = SettingsModule.provideSettingsDataStore(context)
        val repository = SettingsModule.provideSettingsRepository(dataStore)

        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.HYPERTROPHY)
    }
}
