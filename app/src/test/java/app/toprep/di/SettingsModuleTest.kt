package app.toprep.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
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
    fun providesDataStoreBackedSettingsRepositoryThatRecoversFromCorruption() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settingsFile = context.preferencesDataStoreFile("toprep_settings")
        settingsFile.parentFile?.mkdirs()
        settingsFile.writeBytes(byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x00, 0x01))
        val dataStore = SettingsModule.provideSettingsDataStore(context)
        val repository = SettingsModule.provideSettingsRepository(dataStore)

        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.HYPERTROPHY)
        runBlocking { repository.setDefaultRepStyle(RepStyle.STRENGTH) }
        assertThat(runBlocking { repository.defaultRepStyle() }).isEqualTo(RepStyle.STRENGTH)
    }
}
