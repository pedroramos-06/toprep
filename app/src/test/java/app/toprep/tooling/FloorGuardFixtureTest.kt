package app.toprep.tooling

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class FloorGuardFixtureTest {
    @Test
    fun floorGuardFixtureValidatesRenamePreservationCases() {
        val repoRoot = RepoRoot.resolve()
        val fixture = File(repoRoot, "scripts/floor-guard-fixture.mjs")
        val process =
            ProcessBuilder("node", fixture.absolutePath)
                .directory(repoRoot)
                .redirectErrorStream(true)
                .start()

        val finished = process.waitFor(60, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            process.waitFor()
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }

        assertWithMessage("floor-guard fixture timed out with output:\n$output")
            .that(finished)
            .isTrue()
        assertWithMessage("floor-guard fixture failed with output:\n$output")
            .that(process.exitValue())
            .isEqualTo(0)
        assertThat(output).contains("floor-guard-fixture: rename preservation is 1:1 and symbol-paired")
        assertThat(output).contains("floor-guard-fixture: threshold direction rules are enforced")
    }
}
