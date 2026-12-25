package app.toprep.testing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AuthUiSourceGuardTest {
    @Test
    fun hardCodedCopyContainingCommentSyntaxIsStillReported() {
        val source =
            """
            val url = "Open https://toprep.example"
            val mixed = "a /* b */ c"
            // val commented = "not copy"
            """.trimIndent()

        val literals = AuthUiSourceGuard.hardCodedTextLiterals(AuthUiSourceGuard.sanitize(source))

        assertThat(literals)
            .containsExactly(
                "\"Open https://toprep.example\"",
                "\"a /* b */ c\"",
            ).inOrder()
    }
}
