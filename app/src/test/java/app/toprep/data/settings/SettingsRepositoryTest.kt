package app.toprep.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.toprep.domain.model.RepStyle
import app.toprep.domain.sync.AggregateKind
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var job: Job
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        val file = File(tempFolder.root, "settings.preferences_pb")
        job = Job()
        dataStore = openDataStore(file, job)
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        job.cancel()
    }

    @Test
    fun defaultRepStyleIsHypertrophyBeforeSelection(): Unit = runBlocking {
        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(repository.settings.first().defaultRepStyle).isEqualTo(RepStyle.HYPERTROPHY)
    }

    @Test
    fun defaultRepStylePersistsAcrossProcessRestart(): Unit = runBlocking {
        val restartFile = File(tempFolder.root, "restart-rep-style.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        firstRepository.setDefaultRepStyle(RepStyle.ENDURANCE)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.defaultRepStyle()).isEqualTo(RepStyle.ENDURANCE)
        secondJob.cancelAndJoin()
    }

    @Test
    fun deviceIdIsStableUuidV4AcrossCallsAndRestart(): Unit = runBlocking {
        val restartFile = File(tempFolder.root, "restart-device-id.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        val firstId = firstRepository.deviceId()
        assertThat(firstRepository.deviceId()).isEqualTo(firstId)
        assertThat(UUID.fromString(firstId).version()).isEqualTo(4)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.deviceId()).isEqualTo(firstId)
        secondJob.cancelAndJoin()
    }

    @Test
    fun deviceIdIsGeneratedOnlyOnce(): Unit = runBlocking {
        var generated = 0
        val countingRepository =
            SettingsRepository(dataStore) {
                generated += 1
                "device-$generated"
            }

        assertThat(countingRepository.deviceId()).isEqualTo("device-1")
        assertThat(countingRepository.deviceId()).isEqualTo("device-1")
        assertThat(generated).isEqualTo(1)
    }

    @Test
    fun watermarksAreReadableAndWritableAsTypedPerKindValues(): Unit = runBlocking {
        val customExercisesWatermark = Instant.parse("2026-12-01T10:15:30.123Z")
        val routinesWatermark = Instant.parse("2026-12-02T08:00:00Z")

        repository.setWatermark(AggregateKind.CUSTOM_EXERCISES, customExercisesWatermark)
        repository.setWatermark(AggregateKind.ROUTINES, routinesWatermark)

        assertThat(repository.watermark(AggregateKind.CUSTOM_EXERCISES)).isEqualTo(customExercisesWatermark)
        assertThat(repository.watermark(AggregateKind.ROUTINES)).isEqualTo(routinesWatermark)
        assertThat(repository.watermark(AggregateKind.SESSIONS)).isNull()
        assertThat(repository.watermarks())
            .containsExactly(
                AggregateKind.CUSTOM_EXERCISES,
                customExercisesWatermark,
                AggregateKind.ROUTINES,
                routinesWatermark,
            )
    }

    @Test
    fun watermarkCanBeCleared(): Unit = runBlocking {
        repository.setWatermark(AggregateKind.SESSIONS, Instant.parse("2026-12-03T00:00:00Z"))

        repository.clearWatermark(AggregateKind.SESSIONS)

        assertThat(repository.watermark(AggregateKind.SESSIONS)).isNull()
    }

    @Test
    fun onboardingCompletedDefaultsToFalse(): Unit = runBlocking {
        assertThat(repository.onboardingCompleted()).isFalse()
        assertThat(repository.settings.first().onboardingCompleted).isFalse()
    }

    @Test
    fun onboardingCompletedCanBeSetAndRead(): Unit = runBlocking {
        repository.setOnboardingCompleted(true)

        assertThat(repository.onboardingCompleted()).isTrue()
        assertThat(repository.settings.first().onboardingCompleted).isTrue()

        repository.setOnboardingCompleted(false)

        assertThat(repository.onboardingCompleted()).isFalse()
    }

    @Test
    fun onboardingCompletedPersistsAcrossProcessRestart(): Unit = runBlocking {
        val restartFile = File(tempFolder.root, "restart-onboarding.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        firstRepository.setOnboardingCompleted(true)
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.onboardingCompleted()).isTrue()
        secondJob.cancelAndJoin()
    }

    @Test
    fun completeOnboardingPersistsChosenRepStyleAndFlagAcrossProcessRestart(): Unit = runBlocking {
        val restartFile = File(tempFolder.root, "restart-complete-onboarding.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        firstRepository.completeOnboarding(RepStyle.STRENGTH)

        assertThat(firstRepository.defaultRepStyle()).isEqualTo(RepStyle.STRENGTH)
        assertThat(firstRepository.onboardingCompleted()).isTrue()
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.defaultRepStyle()).isEqualTo(RepStyle.STRENGTH)
        assertThat(secondRepository.onboardingCompleted()).isTrue()
        secondJob.cancelAndJoin()
    }

    @Test
    fun resetUserSettingsKeepsDeviceIdAndRestoresDefaults(): Unit = runBlocking {
        val deviceId = repository.deviceId()
        repository.setDefaultRepStyle(RepStyle.STRENGTH)
        repository.setWatermark(AggregateKind.ROUTINES, Instant.parse("2026-12-04T00:00:00Z"))
        repository.setOnboardingCompleted(true)

        repository.resetUserSettings()

        assertThat(repository.deviceId()).isEqualTo(deviceId)
        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
        assertThat(repository.watermarks()).isEmpty()
        assertThat(repository.onboardingCompleted()).isFalse()
    }

    @Test
    fun pendingUserSettingsResetMarkerPersistsAcrossRestartAndClearsOnReset(): Unit = runBlocking {
        val restartFile = File(tempFolder.root, "restart-reset-pending.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        firstRepository.setOnboardingCompleted(true)
        firstRepository.markUserSettingsResetPending()
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.userSettingsResetPending()).isTrue()

        secondRepository.resetUserSettings()

        assertThat(secondRepository.userSettingsResetPending()).isFalse()
        assertThat(secondRepository.onboardingCompleted()).isFalse()
        secondJob.cancelAndJoin()
    }

    @Test
    fun lastSignedInUserIdDefaultsToNullAndPersistsAcrossRestartAndUserReset(): Unit = runBlocking {
        assertThat(repository.lastSignedInUserId()).isNull()

        val restartFile = File(tempFolder.root, "restart-last-user.preferences_pb")
        val firstJob = Job()
        val firstRepository = SettingsRepository(openDataStore(restartFile, firstJob))
        firstRepository.setLastSignedInUserId("user-a")
        firstRepository.resetUserSettings()
        assertThat(firstRepository.lastSignedInUserId()).isEqualTo("user-a")
        firstJob.cancelAndJoin()

        val secondJob = Job()
        val secondRepository = SettingsRepository(openDataStore(restartFile, secondJob))
        assertThat(secondRepository.lastSignedInUserId()).isEqualTo("user-a")
        secondJob.cancelAndJoin()
    }

    @Test
    fun unknownStoredRepStyleFallsBackToHypertrophy(): Unit = runBlocking {
        repository.setDefaultRepStyle(RepStyle.STRENGTH)
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("default_rep_style")] = "UNKNOWN"
        }

        assertThat(repository.defaultRepStyle()).isEqualTo(RepStyle.HYPERTROPHY)
    }

    private fun openDataStore(
        target: File,
        scopeJob: Job,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(scopeJob + Dispatchers.IO),
        produceFile = { target },
    )
}
