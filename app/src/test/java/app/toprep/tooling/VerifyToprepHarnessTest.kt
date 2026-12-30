package app.toprep.tooling

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class VerifyToprepHarnessTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun launchRestoredWaitsForSignedInShell() {
        val stateDir = prepareFakeState(initialUiState = "shell")

        val result = runVerify(listOf("launch", "--restored"), stateDir)

        assertWithMessage("launch --restored output:\n${result.output}")
            .that(result.exitCode)
            .isEqualTo(0)
        assertThat(result.output).contains("ready: signed-in shell restored from the stored session")
        assertThat(result.output).doesNotContain("ready: signed-out entry")
    }

    @Test
    fun launchRestoredRejectsSignInScreen() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")

        val result = runVerify(listOf("launch", "--restored"), stateDir, waitTimeout = "1")

        assertWithMessage("launch --restored on sign-in output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).contains("timed out after")
        assertThat(result.output).contains("waiting for text: Routines are coming soon")
        assertThat(File(stateDir, "ui-state").readText()).isEqualTo("sign-in")
        assertThat(result.output).doesNotContain("ready: signed-in shell restored")
    }

    @Test
    fun plainLaunchWaitsForSignInScreen() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")

        val result = runVerify(listOf("launch"), stateDir)

        assertWithMessage("launch output:\n${result.output}").that(result.exitCode).isEqualTo(0)
        assertThat(result.output).contains("ready: signed-out entry showing the sign-in screen")
    }

    @Test
    fun plainLaunchDoesNotTreatSignedInShellAsSignedOutEntry() {
        val stateDir = prepareFakeState(initialUiState = "shell")

        val result = runVerify(listOf("launch"), stateDir, waitTimeout = "1")

        assertWithMessage("plain launch on shell output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).contains("timed out after")
        assertThat(result.output).contains("waiting for text: Continue with Google")
        assertThat(File(stateDir, "ui-state").readText()).isEqualTo("shell")
        assertThat(result.output).doesNotContain("ready: signed-out entry")
    }

    @Test
    fun journeySignInDefaultsToFreshRunDirectoryWithoutOverwritingHistoricalArtifacts() {
        val workspace = prepareHarnessWorkspace()
        val historicalPng = File(workspace, "verification/evidence/identity/sign-in-01-launch.png")
        ensureParentDirectory(historicalPng)
        historicalPng.writeText("historical-png-sentinel")
        val historicalXml = File(workspace, "verification/evidence/identity/sign-in-01-launch.xml")
        historicalXml.writeText("historical-xml-sentinel")
        val stateDir = prepareFakeState(initialUiState = "sign-in")

        val result =
            runVerify(
                args = listOf("journey", "sign-in"),
                stateDir = stateDir,
                root = workspace,
                script = File(workspace, ".agents/skills/verify-toprep/verify.sh"),
            )

        assertWithMessage("journey sign-in output:\n${result.output}")
            .that(result.exitCode)
            .isEqualTo(0)
        assertThat(historicalPng.readText()).isEqualTo("historical-png-sentinel")
        assertThat(historicalXml.readText()).isEqualTo("historical-xml-sentinel")
        val runDirs = identityRunDirectories(workspace, "sign-in-run-\\d{8}T\\d{6}Z")
        assertWithMessage("expected one fresh sign-in run directory").that(runDirs).hasSize(1)
        val runDir = runDirs.single()
        assertThat(File(runDir, "sign-in-01-launch.png").isFile).isTrue()
        assertThat(File(runDir, "sign-in-01-launch.xml").isFile).isTrue()
        assertThat(File(runDir, "sign-in-02-onboarding.png").isFile).isTrue()
        assertThat(File(runDir, "sign-in-03-shell.png").isFile).isTrue()
        assertThat(File(runDir, "sign-in-04-restored-session.png").isFile).isTrue()
        val sessionState = File(runDir, "sign-in-session-state.txt").readText()
        assertThat(sessionState).contains("supabase session present: true")
        assertThat(sessionState).contains("access_token: present (redacted)")
        assertThat(sessionState).contains("refresh_token: present (redacted)")
        assertThat(sessionState).doesNotContain("fake-access-value")
        assertThat(sessionState).doesNotContain("fake-refresh-value")
        assertThat(File(runDir, "sign-in-logcat-token-check.txt").readText())
            .contains("token matches: 0")
        assertThat(File(runDir, "journey-sign-in.txt").isFile).isTrue()
    }

    @Test
    fun journeySettingsDefaultsToFreshRunDirectoryWithoutOverwritingHistoricalArtifacts() {
        val workspace = prepareHarnessWorkspace()
        val historicalPng = File(workspace, "verification/evidence/foundation/signed-out-entry.png")
        ensureParentDirectory(historicalPng)
        historicalPng.writeText("historical-foundation-png-sentinel")
        val historicalSettings =
            File(
                workspace,
                "verification/evidence/foundation/settings-01-default-hypertrophy.png",
            )
        historicalSettings.writeText("historical-settings-png-sentinel")
        val stateDir = prepareFakeState(initialUiState = "sign-in")

        val result =
            runVerify(
                args = listOf("journey", "settings"),
                stateDir = stateDir,
                root = workspace,
                script = File(workspace, ".agents/skills/verify-toprep/verify.sh"),
            )

        assertWithMessage("journey settings output:\n${result.output}")
            .that(result.exitCode)
            .isEqualTo(0)
        assertThat(historicalPng.readText()).isEqualTo("historical-foundation-png-sentinel")
        assertThat(historicalSettings.readText()).isEqualTo("historical-settings-png-sentinel")
        val runDirs = foundationRunDirectories(workspace, "settings-run-\\d{8}T\\d{6}Z")
        assertWithMessage("expected one fresh settings run directory").that(runDirs).hasSize(1)
        val runDir = runDirs.single()
        assertThat(File(runDir, "settings-01-default-hypertrophy.png").isFile).isTrue()
        assertThat(File(runDir, "settings-02-selected-strength.png").isFile).isTrue()
        assertThat(File(runDir, "settings-03-after-restart-strength.png").isFile).isTrue()
        val sessionState = File(runDir, "settings-session-state.txt").readText()
        assertThat(sessionState).contains("supabase session present: true")
        assertThat(sessionState).contains("access_token: present (redacted)")
        assertThat(sessionState).contains("refresh_token: present (redacted)")
        assertThat(sessionState).doesNotContain("fake-access-value")
        assertThat(sessionState).doesNotContain("fake-refresh-value")
        assertThat(File(runDir, "journey.txt").isFile).isTrue()
    }

    @Test
    fun sharedJourneyHelpersAreDefinedOnceAndUsedByBothJourneys() {
        val script = File(RepoRoot.resolve(), ".agents/skills/verify-toprep/verify.sh").readText()
        val trimmedLines = script.lines().map { it.trim() }

        assertThat(trimmedLines.count { it == "sign_in_to_shell() {" }).isEqualTo(1)
        assertThat(trimmedLines.count { it == "force_stop_and_confirm_dead() {" }).isEqualTo(1)
        assertThat(trimmedLines.count { it == """tap_text_with_mode "Continue with Google" any""" })
            .isEqualTo(1)
        assertThat(trimmedLines.count { it.contains("wait_process_gone 10") }).isEqualTo(1)

        val signInBody = functionBlock(script, "run_sign_in_journey() {")
        val settingsBody = functionBlock(script, "run_settings_journey() {")
        assertThat(signInBody).contains("sign_in_to_shell")
        assertThat(signInBody).contains("force_stop_and_confirm_dead")
        assertThat(settingsBody).contains("sign_in_to_shell")
        assertThat(settingsBody).contains("force_stop_and_confirm_dead")
    }

    @Test
    fun assertNoTokenLogsFailsClosedOnLogcatCaptureFailure() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputFile = File(tempFolder.root, "logcat-failure.txt")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputFile.absolutePath),
                stateDir = stateDir,
                logcatMode = "fail",
            )

        assertWithMessage("token check failure output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).contains("could not capture logcat for token check")
        assertThat(outputFile.readText()).contains("logcat capture failed")
        assertThat(outputFile.readText()).doesNotContain("token matches: 0")
    }

    @Test
    fun assertNoTokenLogsFailsClosedOnEmptyCapture() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputFile = File(tempFolder.root, "logcat-empty.txt")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputFile.absolutePath),
                stateDir = stateDir,
                logcatMode = "empty",
            )

        assertWithMessage("empty capture output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).contains("logcat capture is missing or empty")
        assertThat(outputFile.readText()).contains("logcat capture empty")
    }

    @Test
    fun assertNoTokenLogsPassesOnlyOnScannedCleanBuffer() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputFile = File(tempFolder.root, "logcat-clean.txt")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputFile.absolutePath),
                stateDir = stateDir,
                logcatMode = "clean",
            )

        assertWithMessage("clean capture output:\n${result.output}")
            .that(result.exitCode)
            .isEqualTo(0)
        assertThat(outputFile.readText()).contains("logcat lines scanned: 1")
        assertThat(outputFile.readText()).contains("token matches: 0")
    }

    @Test
    fun assertNoTokenLogsFailsOnTokenMatchWithoutPrintingValues() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputFile = File(tempFolder.root, "logcat-match.txt")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputFile.absolutePath),
                stateDir = stateDir,
                logcatMode = "match",
            )

        assertWithMessage("token match output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).doesNotContain("fake-value")
        assertThat(outputFile.readText()).contains("token matches: 1")
        assertThat(outputFile.readText()).doesNotContain("fake-value")
    }

    @Test
    fun assertNoTokenLogsFailsOnJwtLikeTokenWithoutPrintingValues() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputFile = File(tempFolder.root, "logcat-jwt.txt")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputFile.absolutePath),
                stateDir = stateDir,
                logcatMode = "jwt",
            )

        assertWithMessage("jwt token output:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).doesNotContain("eyJhbGci")
        assertThat(outputFile.readText()).contains("token matches: 1")
        assertThat(outputFile.readText()).contains("jwt-like token")
        assertThat(outputFile.readText()).doesNotContain("eyJhbGci")
    }

    @Test
    fun assertNoTokenLogsFailsClosedWhenOutputFileCannotBeWritten() {
        val stateDir = prepareFakeState(initialUiState = "sign-in")
        val outputDirectory = tempFolder.newFolder("logcat-output-dir")

        val result =
            runVerify(
                args = listOf("assert-no-token-logs", outputDirectory.absolutePath),
                stateDir = stateDir,
                logcatMode = "clean",
            )

        assertWithMessage("output write failure:\n${result.output}")
            .that(result.exitCode)
            .isNotEqualTo(0)
        assertThat(result.output).contains("could not read captured logcat for token check")
    }

    private fun identityRunDirectories(
        workspace: File,
        pattern: String,
    ): List<File> = runDirectories(File(workspace, "verification/evidence/identity"), pattern)

    private fun foundationRunDirectories(
        workspace: File,
        pattern: String,
    ): List<File> = runDirectories(File(workspace, "verification/evidence/foundation"), pattern)

    private fun runDirectories(
        parent: File,
        pattern: String,
    ): List<File> {
        val regex = Regex(pattern)
        return parent.listFiles()?.filter { it.isDirectory && regex.matches(it.name) }.orEmpty()
    }

    private fun functionBlock(
        script: String,
        header: String,
    ): String {
        val start = script.indexOf(header)
        assertWithMessage("verify.sh is missing $header").that(start).isAtLeast(0)
        val rest = script.substring(start + header.length)
        val end = rest.indexOf("\n}\n")
        assertWithMessage("verify.sh function $header is not terminated").that(end).isAtLeast(0)
        return rest.substring(0, end)
    }

    private fun runVerify(
        args: List<String>,
        stateDir: File,
        root: File = RepoRoot.resolve(),
        script: File = File(root, ".agents/skills/verify-toprep/verify.sh"),
        logcatMode: String = "clean",
        waitTimeout: String = "2",
    ): HarnessResult {
        val processBuilder =
            ProcessBuilder(listOf(script.absolutePath) + args)
                .directory(root)
                .redirectErrorStream(true)
        processBuilder.environment().apply {
            put("ADB", File(stateDir, "fake-adb").absolutePath)
            put("ANDROID_SERIAL", "FAKE")
            put("FAKE_STATE_DIR", stateDir.absolutePath)
            put("FAKE_LOGCAT_MODE", logcatMode)
            put("VERIFY_WAIT_TIMEOUT", waitTimeout)
            put("VERIFY_SIGNIN_TIMEOUT", waitTimeout)
        }
        val process = processBuilder.start()
        val finished = process.waitFor(30, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            process.waitFor()
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertWithMessage("verify.sh timed out with output:\n$output").that(finished).isTrue()
        return HarnessResult(exitCode = process.exitValue(), output = output)
    }

    private fun prepareHarnessWorkspace(): File {
        val workspace = tempFolder.newFolder("workspace")
        val source = File(RepoRoot.resolve(), ".agents/skills/verify-toprep/verify.sh")
        val target = File(workspace, ".agents/skills/verify-toprep/verify.sh")
        ensureParentDirectory(target)
        source.copyTo(target, overwrite = true)
        makeExecutable(target)

        val apk = File(workspace, "app/build/outputs/apk/debug/app-debug.apk")
        ensureParentDirectory(apk)
        apk.writeText("fake-debug-apk")
        File(workspace, "app/build/outputs/apk/debug/output-metadata.json").writeText(
            """{"versionName": "0.1.0", "versionCode": 1}""",
        )
        return workspace
    }

    private fun prepareFakeState(initialUiState: String): File {
        val stateDir = tempFolder.newFolder("state")
        fakeAdbScript().let { script ->
            val adb = File(stateDir, "fake-adb")
            adb.writeText(script)
            makeExecutable(adb)
        }
        File(stateDir, "ui-state").writeText(initialUiState)
        File(stateDir, "ui-sign-in.xml").writeText(
            uiXml(
                texts =
                    listOf(
                        "TopRep",
                        "TopRep tells you what to lift next. Continue with Google to keep your lifts and progress in sync across devices.",
                        "Continue with Google",
                        "Privacy Policy",
                        "Terms",
                    ),
            ),
        )
        File(stateDir, "ui-onboarding.xml").writeText(
            uiXml(
                texts =
                    listOf(
                        "Choose your rep style",
                        "Strength",
                        "Hypertrophy",
                        "Endurance",
                        "Continue",
                    ),
            ),
        )
        File(stateDir, "ui-shell.xml").writeText(
            uiXml(
                texts = listOf("Routines are coming soon"),
                navTexts = listOf("Routines", "History", "Exercises", "Settings"),
            ),
        )
        File(stateDir, "ui-settings-hypertrophy.xml").writeText(
            uiXml(
                texts =
                    listOf(
                        "Default rep style",
                        "Hypertrophy",
                        "Weight unit",
                        "kg",
                        "Sign out",
                        "Delete account",
                    ),
            ),
        )
        File(stateDir, "ui-selector.xml").writeText(
            uiXml(texts = listOf("Strength", "Hypertrophy", "Endurance")),
        )
        File(stateDir, "ui-settings-strength.xml").writeText(
            uiXml(
                texts =
                    listOf(
                        "Default rep style",
                        "Strength",
                        "Weight unit",
                        "kg",
                        "Sign out",
                        "Delete account",
                    ),
            ),
        )
        File(stateDir, "session-prefs.xml").writeText(
            """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <string name="sb-https:--fake-session">{"access_token":"fake-access-value","refresh_token":"fake-refresh-value","expires_at":2000000000,"user":{"id":"user-1"}}</string>
            </map>
            """.trimIndent(),
        )
        File(stateDir, "datastore.pb").writeText("default_rep_style\nSTRENGTH\n")
        return stateDir
    }

    private fun ensureParentDirectory(file: File) {
        val parent = file.parentFile
        checkNotNull(parent) { "missing parent directory for ${file.path}" }
        parent.mkdirs()
    }

    private fun makeExecutable(file: File) {
        assertWithMessage("could not mark ${file.name} executable").that(file.setExecutable(true, false)).isTrue()
    }

    private fun uiXml(
        texts: List<String>,
        navTexts: List<String> = emptyList(),
    ): String = buildString {
        appendLine("""<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>""")
        appendLine("""<hierarchy rotation="0">""")
        appendLine(
            """  <node index="0" text="" class="android.widget.FrameLayout" package="app.toprep" bounds="[0,0][1080,2400]">""",
        )
        texts.forEachIndexed { index, text ->
            val top = 100 + index * 180
            appendLine(
                """    <node index="${index + 1}" text="$text" class="android.widget.TextView" package="app.toprep" bounds="[40,$top][1040,${top + 120}]" />""",
            )
        }
        navTexts.forEachIndexed { index, text ->
            val left = 20 + index * 260
            appendLine(
                """    <node index="${texts.size + index + 1}" text="$text" class="android.widget.TextView" package="app.toprep" bounds="[$left,2200][${left + 240},2400]" />""",
            )
        }
        appendLine("  </node>")
        appendLine("</hierarchy>")
    }

    private fun fakeAdbScript(): String =
        """
        #!/usr/bin/env bash
        set -euo pipefail
        if [[ "@{1:-}" == "-s" ]]; then
            shift 2
        fi
        state_dir="@{FAKE_STATE_DIR:?}"
        ui_state_file="@state_dir/ui-state"
        logcat_mode="@{FAKE_LOGCAT_MODE:-clean}"

        case "@{1:-}" in
            get-state)
                printf 'device\n'
                ;;
            logcat)
                shift
                case "@{1:-}" in
                    -c)
                        exit 0
                        ;;
                    -d)
                        case "@logcat_mode" in
                            fail)
                                printf 'simulated logcat failure\n' >&2
                                exit 1
                                ;;
                            empty)
                                exit 0
                                ;;
                            clean)
                                printf '12-26 00:00:00.000 1 1 I TopRep: clean line\n'
                                ;;
                            match)
                                printf '12-26 00:00:00.000 1 1 I TopRep: access_token=fake-value\n'
                                ;;
                            jwt)
                                printf '12-26 00:00:00.000 1 1 I TopRep: eyJ%s.%s.%s\n' 'hbGciOiJIUzI1NiJ9' 'eyJzdWIiOiJ1c2VyLTEifQ' 'c2lnbmF0dXJlLTEyMzQ1Ng'
                                ;;
                            *)
                                printf 'unknown logcat mode: %s\n' "@logcat_mode" >&2
                                exit 90
                                ;;
                        esac
                        ;;
                    *)
                        printf 'unexpected logcat args: %s\n' "@*" >&2
                        exit 91
                        ;;
                esac
                ;;
            shell)
                shift
                cmd="@*"
                case "@cmd" in
                    "getprop ro.product.model") printf 'Fake Phone\n' ;;
                    "getprop ro.build.version.release") printf '16\n' ;;
                    "getprop ro.build.version.sdk") printf '36\n' ;;
                    "dumpsys package app.toprep")
                        printf 'versionName=0.1.0\nversionCode=1 minSdk=26\npkgFlags=[ DEBUGGABLE ]\n'
                        ;;
                    "run-as app.toprep true")
                        exit 0
                        ;;
                    "cmd package resolve-activity"*)
                        printf 'app.toprep/.MainActivity\n'
                        ;;
                    "pm clear app.toprep")
                        printf 'Success\n'
                        ;;
                    "uiautomator dump"*)
                        exit 0
                        ;;
                    "rm -f "*)
                        exit 0
                        ;;
                    "am force-stop app.toprep")
                        touch "@state_dir/force-stopped"
                        exit 0
                        ;;
                    "am start "*)
                        if [[ -f "@state_dir/force-stopped" ]]; then
                            rm -f "@state_dir/force-stopped"
                            printf 'shell\n' > "@ui_state_file"
                        fi
                        exit 0
                        ;;
                    "input tap "*)
                        y="@(awk '{print @4}' <<< "@cmd")"
                        state="@(cat "@ui_state_file")"
                        case "@state" in
                            sign-in)
                                printf 'onboarding\n' > "@ui_state_file"
                                ;;
                            onboarding)
                                printf 'shell\n' > "@ui_state_file"
                                ;;
                            shell)
                                if (( y >= 1920 )); then
                                    if [[ -f "@state_dir/strength-saved" ]]; then
                                        printf 'settings-strength\n' > "@ui_state_file"
                                    else
                                        printf 'settings-hypertrophy\n' > "@ui_state_file"
                                    fi
                                fi
                                ;;
                            settings-hypertrophy)
                                printf 'selector\n' > "@ui_state_file"
                                ;;
                            selector)
                                printf 'settings-strength\n' > "@ui_state_file"
                                touch "@state_dir/strength-saved"
                                ;;
                            settings-strength)
                                ;;
                            *)
                                printf 'unknown tap state: %s\n' "@state" >&2
                                exit 92
                                ;;
                        esac
                        exit 0
                        ;;
                    "pidof app.toprep; echo pidof_rc="*)
                        printf 'pidof_rc=1\n'
                        ;;
                    "run-as app.toprep test -f "*)
                        exit 0
                        ;;
                    *)
                        printf 'unexpected shell command: %s\n' "@cmd" >&2
                        exit 93
                        ;;
                esac
                ;;
            exec-out)
                shift
                cmd="@*"
                case "@cmd" in
                    "cat /data/local/tmp/toprep-verify-ui.xml")
                        state="@(cat "@ui_state_file")"
                        case "@state" in
                            sign-in) cat "@state_dir/ui-sign-in.xml" ;;
                            onboarding) cat "@state_dir/ui-onboarding.xml" ;;
                            shell) cat "@state_dir/ui-shell.xml" ;;
                            settings-hypertrophy) cat "@state_dir/ui-settings-hypertrophy.xml" ;;
                            selector) cat "@state_dir/ui-selector.xml" ;;
                            settings-strength) cat "@state_dir/ui-settings-strength.xml" ;;
                            *)
                                printf 'unknown UI state: %s\n' "@state" >&2
                                exit 94
                                ;;
                        esac
                        ;;
                    "screencap -p")
                        printf 'fake-png-bytes'
                        ;;
                    "run-as app.toprep cat shared_prefs/app.toprep_preferences.xml")
                        cat "@state_dir/session-prefs.xml"
                        ;;
                    "run-as app.toprep cat files/datastore/toprep_settings.preferences_pb")
                        cat "@state_dir/datastore.pb"
                        ;;
                    *)
                        printf 'unexpected exec-out command: %s\n' "@cmd" >&2
                        exit 95
                        ;;
                esac
                ;;
            *)
                printf 'unexpected adb arguments: %s\n' "@*" >&2
                exit 96
                ;;
        esac
        """.trimIndent().replace("@", "$") + "\n"

    private data class HarnessResult(
        val exitCode: Int,
        val output: String,
    )
}
