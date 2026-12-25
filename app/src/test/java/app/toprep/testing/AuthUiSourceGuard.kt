package app.toprep.testing

import java.io.File

/**
 * Collects sanitized auth UI sources for the no-hard-coded-copy/no-raw-token tripwire.
 *
 * Removes comments, imports, test-tag declarations, testTag("...") arguments, and known
 * non-copy technical literals so any remaining string literal is user-facing copy.
 */
object AuthUiSourceGuard {
    private val COMMENT = Regex("""//[^\n]*|/\*[\s\S]*?\*/""")
    private val TEST_TAG_DECLARATION =
        Regex("""(?m)^\s*(?:internal|private|public)?\s*const\s+val\s+\w*TEST_TAG\w*\s*=\s*"[^"]*"\s*$""")
    private val TEST_TAG_CALL = Regex("""\btestTag\s*\(\s*"[^"]*"\s*\)""")
    private val NON_COPY_LITERALS = setOf("\"https\"")

    fun sanitizedAuthUiSource(): String {
        val files = sourceFiles()
        check(files.isNotEmpty()) { "no auth UI source files found" }
        return files.joinToString("\n") { file -> sanitize(file.readText()) }
    }

    private fun sourceFiles(): List<File> = listOf(
        RepoRoot.file("app/src/main/java/app/toprep/feature/auth"),
        RepoRoot.file("app/src/main/java/app/toprep/core/ui/RepStyleResources.kt"),
    ).flatMap { path ->
        if (path.isDirectory) {
            path
                .walkTopDown()
                .filter { file -> file.isFile && file.extension == "kt" }
                .toList()
        } else {
            listOf(path)
        }
    }.sortedBy { file -> file.path }

    private fun sanitize(source: String): String {
        val withoutComments = COMMENT.replace(source, "")
        val withoutImports =
            withoutComments
                .lineSequence()
                .filterNot { line ->
                    val trimmed = line.trimStart()
                    trimmed.startsWith("import ") || trimmed.startsWith("package ")
                }.joinToString("\n")
        val withoutTestTags =
            TEST_TAG_DECLARATION.replace(
                TEST_TAG_CALL.replace(withoutImports, ""),
                "",
            )
        return NON_COPY_LITERALS.fold(withoutTestTags) { text, literal ->
            text.replace(literal, "")
        }
    }
}
