package app.toprep.tooling

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class CheckReviewBlockingFixtureTest {
    @Test
    fun checkReviewBlockingFixtureValidatesHarnessInvariants() {
        val repoRoot = RepoRoot.resolve()
        val fixture = File(repoRoot, "scripts/check-review-blocking-fixture.mjs")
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

        assertWithMessage("check-review-blocking fixture timed out with output:\n$output")
            .that(finished)
            .isTrue()
        assertWithMessage("check-review-blocking fixture failed with output:\n$output")
            .that(process.exitValue())
            .isEqualTo(0)
        assertThat(output)
            .contains("check-review-blocking-fixture: reference and harness invariants validated")
    }
}
