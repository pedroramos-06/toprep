package app.toprep.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.toprep.R
import app.toprep.core.design.TopRepSpacing
import app.toprep.core.design.TopRepStroke

@Composable
fun TopRepFormRow(
    title: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface),
    ) {
        val rowModifier =
            if (onClick != null) {
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
            } else {
                Modifier.fillMaxWidth()
            }
        Row(
            modifier =
                rowModifier
                    .heightIn(min = TopRepSpacing.xxxl + TopRepSpacing.sm)
                    .padding(TopRepSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TopRepSpacing.md),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TopRepSpacing.xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
            }
            if (onClick != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_caret_right),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(TopRepSpacing.xl),
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = TopRepSpacing.lg),
            thickness = TopRepStroke.hairline,
            color = colors.outlineVariant,
        )
    }
}

@Composable
fun TopRepSelector(
    title: String,
    selectedOption: String,
    options: List<String>,
    onOptionSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        TopRepFormRow(
            title = title,
            supportingText = supportingText,
            value = selectedOption,
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option == selectedOption
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                        )
                    },
                    trailingIcon =
                        if (isSelected) {
                            {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = stringResource(R.string.status_selected),
                                    tint = colors.onPrimaryContainer,
                                )
                            }
                        } else {
                            null
                        },
                    modifier =
                        Modifier.background(
                            if (isSelected) colors.primaryContainer else colors.surfaceContainer,
                        ),
                    onClick = {
                        expanded = false
                        onOptionSelected(index)
                    },
                )
            }
        }
    }
}
