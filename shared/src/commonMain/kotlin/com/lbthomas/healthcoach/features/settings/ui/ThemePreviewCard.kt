package com.lbthomas.healthcoach.features.settings.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.theme.LocalThemeGraphTokens
import com.lbthomas.healthcoach.core.theme.ThemeDefinition
import com.lbthomas.healthcoach.core.theme.ThemeGraphTokens
import com.lbthomas.healthcoach.core.theme.extendedColors
import com.lbthomas.healthcoach.core.theme.themeGraphTokens

@Composable
internal fun ThemePreviewCard(
    theme: ThemeDefinition,
    isDark: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = if (isDark) theme.darkScheme else theme.lightScheme
    val graphTokens = if (isDark) theme.darkGraph else theme.lightGraph
    val typography = MaterialTheme.typography
    val selectedBorderColor = MaterialTheme.colorScheme.primary

    CompositionLocalProvider(LocalThemeGraphTokens provides graphTokens) {
        MaterialTheme(colorScheme = scheme, typography = typography) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) selectedBorderColor else scheme.outlineVariant
                ),
                colors = CardDefaults.cardColors(containerColor = scheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = theme.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ThemePreviewSample(theme.displayName)
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewSample(themeName: String) {
    val colors = MaterialTheme.colorScheme
    val graphTokens: ThemeGraphTokens = MaterialTheme.themeGraphTokens

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = colors.surface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(themeName, style = MaterialTheme.typography.titleSmall)
                    Text("HealthCoach", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Text(
                    text = "Today",
                    modifier = Modifier
                        .padding(4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Weight", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("158.4", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(4.dp))
                        Text("lb", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = colors.primary
                ) {
                    Text(
                        text = "+ Add",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onPrimary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeRoleSample(
                    label = "Secondary",
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                ThemeRoleSample(
                    label = "Tertiary",
                    containerColor = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GraphLegendItem("Weight", graphTokens.extendedColors.graphWeight.color)
                GraphLegendItem("Blood pressure", graphTokens.extendedColors.graphSystolic.color)
                GraphLegendItem("Pulse", graphTokens.extendedColors.graphPulse.color)
            }
            ThemeMiniGraph(graphTokens)
        }
    }
}

@Composable
private fun ThemeRoleSample(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            color = contentColor
        )
    }
}

@Composable
private fun GraphLegendItem(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.size(7.dp),
            shape = RoundedCornerShape(50),
            color = color
        ) {}
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ThemeMiniGraph(graphTokens: ThemeGraphTokens) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
    ) {
        val weightPath = Path().apply {
            moveTo(0f, size.height * 0.62f)
            lineTo(size.width * 0.18f, size.height * 0.45f)
            lineTo(size.width * 0.34f, size.height * 0.58f)
            lineTo(size.width * 0.52f, size.height * 0.24f)
            lineTo(size.width * 0.69f, size.height * 0.38f)
            lineTo(size.width * 0.84f, size.height * 0.2f)
            lineTo(size.width, size.height * 0.32f)
        }
        val bloodPressurePath = Path().apply {
            moveTo(0f, size.height * 0.78f)
            lineTo(size.width * 0.25f, size.height * 0.7f)
            lineTo(size.width * 0.48f, size.height * 0.76f)
            lineTo(size.width * 0.72f, size.height * 0.62f)
            lineTo(size.width, size.height * 0.68f)
        }
        drawPath(
            path = weightPath,
            color = graphTokens.extendedColors.graphWeight.color,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = bloodPressurePath,
            color = graphTokens.extendedColors.graphSystolic.color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        listOf(0.14f, 0.42f, 0.66f, 0.91f).forEach { x ->
            drawCircle(
                color = graphTokens.extendedColors.graphPulse.color,
                radius = 2.5.dp.toPx(),
                center = Offset(size.width * x, size.height * 0.9f)
            )
        }
    }
}