package app.toprep.testing

import java.io.File

/**
 * Resolves the repository root for tests that read files outside the test working directory.
 *
 * The Gradle test tasks pass the root via the `toprep.repoRoot` system property; if a runner omits
 * it, this walks up from `user.dir` looking for the repository markers and fails clearly otherwise.
 */
object RepoRoot {
    fun resolve(): File {
        val configured = System.getProperty("toprep.repoRoot")?.takeIf { it.isNotBlank() }
        if (configured != null) {
            val root = File(configured).absoluteFile
            check(root.isDirectory) { "toprep.repoRoot=$configured is not a directory" }
            return root
        }

        var candidate: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (candidate != null) {
            if (isRepoRoot(candidate)) return candidate
            candidate = candidate.parentFile
        }
        error("Could not resolve repository root from user.dir; pass -Dtoprep.repoRoot=<repo root>")
    }

    fun file(relativePath: String): File = File(resolve(), relativePath)

    private fun isRepoRoot(dir: File): Boolean =
        File(dir, "DESIGN.md").isFile && File(dir, "settings.gradle.kts").isFile
}
