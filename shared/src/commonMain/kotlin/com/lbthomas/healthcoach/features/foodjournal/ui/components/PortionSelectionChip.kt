package com.lbthomas.healthcoach.features.foodjournal.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun portionChipAccessibilityLabel(
    label: String,
    portionId: String,
    defaultPortionId: String?
): String = if (portionId == defaultPortionId) "$label, default portion" else label

internal data class PortionSelectionOption(val id: String, val label: String)

internal fun disambiguatePortionSelectionOptions(
    options: List<PortionSelectionOption>
): List<PortionSelectionOption> = options.mapIndexed { index, option ->
    if (options.count { it.label == option.label } > 1) {
        option.copy(label = "${option.label} (${index + 1})")
    } else {
        option
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortionSelectionRow(
    options: List<PortionSelectionOption>,
    selectedPortionId: String?,
    defaultPortionId: String?,
    onSelected: (String) -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                PortionSelectionChip(
                    label = option.label,
                    portionId = option.id,
                    selected = option.id == selectedPortionId,
                    defaultPortionId = defaultPortionId,
                    onClick = { onSelected(option.id) }
                )
            }
        }
        trailingContent?.invoke()
    }
}

@Composable
internal fun PortionSelectionChip(
    label: String,
    portionId: String,
    selected: Boolean,
    defaultPortionId: String?,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shapes = FilterChipDefaults.shapes(),
        label = {
            Row(
                modifier = Modifier.widthIn(max = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (portionId == defaultPortionId) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "Default",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null) }
        } else null,
        modifier = Modifier.widthIn(max = 300.dp).semantics {
            contentDescription = portionChipAccessibilityLabel(label, portionId, defaultPortionId)
        }
    )
}