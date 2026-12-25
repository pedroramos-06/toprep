package app.toprep.testing

import com.google.common.truth.Truth.assertWithMessage
import java.io.File

/**
 * Collects sanitized auth UI sources for the no-hard-coded-copy/no-raw-token tripwire.
 *
 * Removes comments, imports, test-tag declarations, testTag("...") arguments, and known
 * non-copy technical literals so any remaining string literal is user-facing copy.
 */
object AuthUiSourceGuard {
    private val TEST_TAG_DECLARATION =
        Regex("""(?m)^\s*(?:internal|private|public)?\s*const\s+val\s+\w*TEST_TAG\w*\s*=\s*"[^"]*"\s*$""")
    private val TEST_TAG_CALL = Regex("""\btestTag\s*\(\s*"[^"]*"\s*\)""")
    private val NON_COPY_LITERALS = setOf("\"https\"")
    private val RAW_TOKEN_LITERAL = Regex("""Color\(0x|\b\d+(\.\d+)?\.(dp|sp)\b""")
    private val HARD_CODED_TEXT_LITERAL = Regex("\"(?:\\\\.|[^\"\\\\])*\"")

    fun assertNoHardCodedCopyOrTokens() {
        val source = sanitizedAuthUiSource()

        assertWithMessage("raw color or dimension literals")
            .that(RAW_TOKEN_LITERAL.findAll(source).map { match -> match.value }.toList())
            .isEmpty()
        assertWithMessage("hard-coded text arguments")
            .that(hardCodedTextLiterals(source))
            .isEmpty()
    }

    internal fun hardCodedTextLiterals(source: String): List<String> =
        HARD_CODED_TEXT_LITERAL.findAll(source).map { match -> match.value }.toList()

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

    internal fun sanitize(source: String): String {
        val withoutComments = stripComments(source)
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

    private fun stripComments(source: String): String {
        val result = StringBuilder(source.length)
        var index = 0
        while (index < source.length) {
            when {
                source.startsWith("//", index) -> {
                    val newline = source.indexOf('\n', index)
                    index = if (newline == -1) source.length else newline
                }

                source.startsWith("/*", index) -> {
                    index = skipBlockComment(source, index)
                }

                source.startsWith("\"\"\"", index) -> {
                    val end = source.indexOf("\"\"\"", index + 3)
                    val next = if (end == -1) source.length else end + 3
                    result.append(source, index, next)
                    index = next
                }

                source[index] == '"' -> {
                    val next = skipQuoted(source, index, '"')
                    result.append(source, index, next)
                    index = next
                }

                source[index] == '\'' -> {
                    val next = skipQuoted(source, index, '\'')
                    result.append(source, index, next)
                    index = next
                }

                else -> {
                    result.append(source[index])
                    index += 1
                }
            }
        }
        return result.toString()
    }

    private fun skipBlockComment(
        source: String,
        start: Int,
    ): Int {
        var depth = 1
        var index = start + 2
        while (index < source.length && depth > 0) {
            when {
                source.startsWith("/*", index) -> {
                    depth += 1
                    index += 2
                }

                source.startsWith("*/", index) -> {
                    depth -= 1
                    index += 2
                }

                else -> {
                    index += 1
                }
            }
        }
        return index
    }

    private fun skipQuoted(
        source: String,
        start: Int,
        quote: Char,
    ): Int {
        var index = start + 1
        while (index < source.length) {
            val char = source[index]
            when {
                char == '\\' -> {
                    index = minOf(index + 2, source.length)
                }

                char == quote -> {
                    return index + 1
                }

                char == '\n' && quote == '"' -> {
                    return index
                }

                else -> {
                    index += 1
                }
            }
        }
        return index
    }
}
