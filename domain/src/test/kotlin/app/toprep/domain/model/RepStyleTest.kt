package app.toprep.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RepStyleTest {
    @Test
    fun exposesTheThreeSupportedRepStyles() {
        assertThat(RepStyle.entries)
            .containsExactly(RepStyle.STRENGTH, RepStyle.HYPERTROPHY, RepStyle.ENDURANCE)
            .inOrder()
    }
}
