package app.toprep.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ComponentTokenUsageTest {
    @Test
    fun sharedComponentsDoNotHardCodeColorsOrDimensions() {
        val repoRoot = File("src/main/java/app/toprep")
        val sourceRoot = if (repoRoot.isDirectory) repoRoot else File("app/src/main/java/app/toprep")
        val componentDirs = listOf(File(sourceRoot, "core/design/components"), File(sourceRoot, "core/ui"))
        val dpLiteral = Regex("""\b\d+(\.\d+)?\.dp\b""")

        val violations =
            componentDirs
                .flatMap { dir ->
                    dir.walkTopDown().filter { file -> file.isFile && file.extension == "kt" }.toList()
                }.flatMap { file ->
                    file.readLines().mapIndexedNotNull { index, line ->
                        val hardCoded = line.contains("Color(0x") || dpLiteral.containsMatchIn(line)
                        if (hardCoded) "${file.relativeTo(sourceRoot).path}:${index + 1}: $line" else null
                    }
                }

        assertThat(violations).isEmpty()
    }
}
