package app.toprep.core.ui

import androidx.annotation.StringRes
import app.toprep.R
import app.toprep.domain.model.RepStyle

@StringRes
fun RepStyle.labelRes(): Int = when (this) {
    RepStyle.STRENGTH -> R.string.rep_style_strength
    RepStyle.HYPERTROPHY -> R.string.rep_style_hypertrophy
    RepStyle.ENDURANCE -> R.string.rep_style_endurance
}

@StringRes
fun RepStyle.rangeRes(): Int = when (this) {
    RepStyle.STRENGTH -> R.string.onboarding_rep_style_strength_range
    RepStyle.HYPERTROPHY -> R.string.onboarding_rep_style_hypertrophy_range
    RepStyle.ENDURANCE -> R.string.onboarding_rep_style_endurance_range
}
