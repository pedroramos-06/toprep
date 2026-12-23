package app.toprep.core.ui

import app.toprep.testing.RepoRoot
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

        val dpLiteral = Regex("""\b\d+(\.\d+)?\.dp\b""")
        val spLiteral = Regex("""\b\d+(\.\d+)?\.sp\b""")
        val namedColor = Regex("""\bColor\.[A-Z][A-Za-z]*\b""")

        val violations =
            ktFiles.flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    val hardCoded =
                        line.contains("Color(0x") ||
                            dpLiteral.containsMatchIn(line) ||
                            spLiteral.containsMatchIn(line) ||
                            namedColor.containsMatchIn(line)
                    if (hardCoded) "${file.relativeTo(sourceRoot).path}:${index + 1}: $line" else null
                }
            }

        assertWithMessage(violations.joinToString("\n")).that(violations).isEmpty()
    }
}
