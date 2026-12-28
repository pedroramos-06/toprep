package app.toprep.testing

import java.io.File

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
