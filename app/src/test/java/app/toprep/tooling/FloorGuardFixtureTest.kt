package app.toprep.tooling

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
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
        if (!finished) process.destroyForcibly()
        val output = process.inputStream.bufferedReader().use { it.readText() }

        assertThat(finished).isTrue()
        assertThat(process.exitValue()).isEqualTo(0)
        assertThat(output).contains("floor-guard-fixture: rename preservation is 1:1 and symbol-paired")
    }
}
