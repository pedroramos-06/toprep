package app.toprep.data.local

import app.toprep.testing.RepoRoot
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

class AggregateMapperArchitectureTest {
    private val mainRoot: File = RepoRoot.file("app/src/main/java")
    private val mapperFile: File = File(mainRoot, "app/toprep/data/local/AggregateEntityMapper.kt")

    @Test
    fun perKindAggregateDispatchAndMappingStayInSharedMapper() {
        assertWithMessage("shared mapper ${mapperFile.absolutePath}").that(mapperFile.isFile).isTrue()
        val violatingFiles = mutableListOf<String>()
        val dataRoot = File(mainRoot, "app/toprep/data")
        dataRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            if (file.canonicalPath == mapperFile.canonicalPath) return@forEach
            val source = file.readText()
            val kinds = KIND_LITERAL.findAll(source).map { it.value }.toSet()
            val hasPerKindWhen = PER_KIND_WHEN.containsMatchIn(source)
            if (kinds.size >= 2 || hasPerKindWhen) {
                violatingFiles += file.relativeTo(mainRoot).path
            }
        }

        assertWithMessage("per-kind aggregate dispatch outside AggregateEntityMapper.kt: $violatingFiles")
            .that(violatingFiles)
            .isEmpty()
    }

    @Test
    fun noDuplicateSyncStateEnumExistsOutsideDomain() {
        val duplicates = mutableListOf<String>()
        mainRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val source = file.readText()
            ENUM_BLOCK.findAll(source).forEach { match ->
                val body = match.groupValues[1]
                if (body.contains("PENDING") && body.contains("SYNCED")) {
                    duplicates += file.relativeTo(mainRoot).path
                }
            }
        }

        assertWithMessage("duplicate PENDING/SYNCED enum definitions: $duplicates")
            .that(duplicates)
            .isEmpty()
    }

    @Test
    fun sharedMapperOwnsEntityToDocumentAndSyncRecordConversions() {
        val source = mapperFile.readText()

        assertThat(source).contains("AggregateEntityMapper")
        assertThat(source).contains("AggregateKind.CUSTOM_EXERCISES")
        assertThat(source).contains("AggregateKind.ROUTINES")
        assertThat(source).contains("AggregateKind.SESSIONS")
        assertThat(source).contains("toDocument(")
        assertThat(source).contains("toLocalRecord(")
        assertThat(source).contains("private fun AggregateDocument.toEntity")
    }

    private companion object {
        val KIND_LITERAL = Regex("""AggregateKind\.(?:CUSTOM_EXERCISES|ROUTINES|SESSIONS)\b""")
        val PER_KIND_WHEN = Regex("""when\s*\(\s*(?:kind|record\.kind|document\.kind)\s*\)\s*\{""")
        val ENUM_BLOCK = Regex("""enum\s+class\s+\w+[^{]*\{([^}]*)\}""", RegexOption.DOT_MATCHES_ALL)
    }
}
