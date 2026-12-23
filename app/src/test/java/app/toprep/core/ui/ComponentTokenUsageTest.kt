package app.toprep.core.ui

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

class ComponentTokenUsageTest {
    @Test
    fun sharedComponentsDoNotHardCodeColorsOrDimensions() {
        val sourceRoot = RepoRoot.file("app/src/main/java/app/toprep")
        assertWithMessage("source root ${sourceRoot.absolutePath}").that(sourceRoot.isDirectory).isTrue()
        val componentDirs =
            listOf(
                File(sourceRoot, "core/design/components"),
                File(sourceRoot, "core/ui"),
            )
        componentDirs.forEach { dir ->
            assertWithMessage("component directory ${dir.absolutePath}").that(dir.isDirectory).isTrue()
        }

        val ktFiles =
            componentDirs.flatMap { dir ->
                dir.walkTopDown().filter { file -> file.isFile && file.extension == "kt" }.toList()
            }
        assertWithMessage("Kotlin files scanned under $componentDirs").that(ktFiles).isNotEmpty()

        val violations =
            ktFiles.flatMap { file ->
                findTokenViolations(file.readText()).map { violation ->
                    "${file.relativeTo(sourceRoot).path}:$violation"
                }
            }

        assertWithMessage(violations.joinToString("\n")).that(violations).isEmpty()
    }

    @Test
    fun scannerIgnoresCommentsWithoutChangingLineCount() {
        val source =
            listOf(
                "// 12.dp Color(0xFF000000) Color.Red",
                "/* 16.sp Color.Blue */",
                "/* outer /* 8.dp Color.Green */ still 4.sp */",
                "val size = 12.dp",
            ).joinToString("\n")

        assertThat(findTokenViolations(source)).containsExactly("4: val size = 12.dp")
    }

    @Test
    fun scannerIgnoresStringsRawStringsAndCharLiterals() {
        val source =
            listOf(
                "val label = \"Use 12.dp and Color(0xFF000000) in copy\"",
                "val escaped = \"say \\\"12.sp\\\"\"",
                "val quote = '\"'",
                "val escapedQuote = '\\''",
                "val backslash = '\\\\'",
                "val raw = \"\"\"",
                "    Color.Green 8.sp",
                "\"\"\"",
                "val size = 12.dp",
            ).joinToString("\n")

        assertThat(findTokenViolations(source)).containsExactly("9: val size = 12.dp")
    }

    @Test
    fun scannerAllowsTransparentAndUnspecifiedColors() {
        val source =
            listOf(
                "val transparent = Color.Transparent",
                "val unspecified = Color.Unspecified",
            ).joinToString("\n")

        assertThat(findTokenViolations(source)).isEmpty()
    }

    @Test
    fun scannerFlagsHardCodedTokenLiterals() {
        val dirtySource =
            listOf(
                "val color = Color(0xFFC8102E)",
                "val size = 12.dp",
                "val text = 14.sp",
                "val named = Color.Red",
            ).joinToString("\n")

        assertThat(findTokenViolations(dirtySource))
            .containsExactly(
                "1: val color = Color(0xFFC8102E)",
                "2: val size = 12.dp",
                "3: val text = 14.sp",
                "4: val named = Color.Red",
            ).inOrder()
    }

    private fun findTokenViolations(source: String): List<String> {
        val originalLines = source.lines()
        val strippedLines = stripCommentsAndStrings(source).lines()
        check(originalLines.size == strippedLines.size) { "Stripping comments/strings changed the line count" }
        return originalLines.zip(strippedLines).mapIndexedNotNull { index, (original, stripped) ->
            if (hasHardCodedToken(stripped)) "${index + 1}: $original" else null
        }
    }

    private fun hasHardCodedToken(line: String): Boolean = line.contains("Color(0x") ||
        DP_LITERAL.containsMatchIn(line) ||
        SP_LITERAL.containsMatchIn(line) ||
        NAMED_COLOR.findAll(line).any { it.value !in ALLOWED_NAMED_COLORS }

    private fun stripCommentsAndStrings(source: String): String {
        val out = StringBuilder(source.length)
        var index = 0
        var blockCommentDepth = 0
        var inLineComment = false
        var inString = false
        var inRawString = false
        var inChar = false

        fun blank(count: Int) {
            repeat(count) { out.append(' ') }
        }

        fun appendReplaced(current: Char) {
            out.append(if (current == '\n') '\n' else ' ')
        }

        while (index < source.length) {
            val current = source[index]
            val next = source.getOrNull(index + 1)
            val nextNext = source.getOrNull(index + 2)
            when {
                inLineComment -> {
                    if (current == '\n') {
                        inLineComment = false
                        out.append('\n')
                    } else {
                        out.append(' ')
                    }
                    index++
                }

                blockCommentDepth > 0 -> {
                    when {
                        current == '/' && next == '*' -> {
                            blockCommentDepth++
                            blank(2)
                            index += 2
                        }

                        current == '*' && next == '/' -> {
                            blockCommentDepth--
                            blank(2)
                            index += 2
                        }

                        else -> {
                            appendReplaced(current)
                            index++
                        }
                    }
                }

                inRawString -> {
                    if (current == '"' && next == '"' && nextNext == '"') {
                        blank(3)
                        inRawString = false
                        index += 3
                    } else {
                        appendReplaced(current)
                        index++
                    }
                }

                inString -> {
                    when {
                        current == '\\' && next != null -> {
                            blank(2)
                            index += 2
                        }

                        current == '"' -> {
                            blank(1)
                            inString = false
                            index++
                        }

                        else -> {
                            appendReplaced(current)
                            index++
                        }
                    }
                }

                inChar -> {
                    when {
                        current == '\\' && next != null -> {
                            blank(2)
                            index += 2
                        }

                        current == '\'' -> {
                            blank(1)
                            inChar = false
                            index++
                        }

                        else -> {
                            appendReplaced(current)
                            index++
                        }
                    }
                }

                current == '/' && next == '/' -> {
                    inLineComment = true
                    blank(2)
                    index += 2
                }

                current == '/' && next == '*' -> {
                    blockCommentDepth = 1
                    blank(2)
                    index += 2
                }

                current == '"' && next == '"' && nextNext == '"' -> {
                    blank(3)
                    inRawString = true
                    index += 3
                }

                current == '"' -> {
                    blank(1)
                    inString = true
                    index++
                }

                current == '\'' -> {
                    blank(1)
                    inChar = true
                    index++
                }

                else -> {
                    out.append(current)
                    index++
                }
            }
        }
        return out.toString()
    }

    private companion object {
        val DP_LITERAL = Regex("""\b\d+(\.\d+)?\.dp\b""")
        val SP_LITERAL = Regex("""\b\d+(\.\d+)?\.sp\b""")
        val NAMED_COLOR = Regex("""\bColor\.[A-Z][A-Za-z]*\b""")
        val ALLOWED_NAMED_COLORS = setOf("Color.Transparent", "Color.Unspecified")
    }
}
