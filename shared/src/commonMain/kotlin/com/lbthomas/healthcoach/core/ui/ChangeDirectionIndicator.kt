package com.lbthomas.healthcoach.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

internal enum class ChangeDirection {
    DOWN,
    UP,
    NO_CHANGE
}

@Composable
internal fun ChangeDirectionIndicator(
    direction: ChangeDirection,
    tint: Color,
    description: String
) {
    Canvas(
        modifier = Modifier
            .size(24.dp)
            .semantics { contentDescription = description }
    ) {
        when (direction) {
            ChangeDirection.DOWN, ChangeDirection.UP -> {
                val points = if (direction == ChangeDirection.DOWN) {
                    listOf(
                        0.34f to 0.04f,
                        0.66f to 0.04f,
                        0.66f to 0.50f,
                        0.96f to 0.50f,
                        0.50f to 0.96f,
                        0.04f to 0.50f,
                        0.34f to 0.50f
                    )
                } else {
                    listOf(
                        0.34f to 0.96f,
                        0.66f to 0.96f,
                        0.66f to 0.50f,
                        0.96f to 0.50f,
                        0.50f to 0.04f,
                        0.04f to 0.50f,
                        0.34f to 0.50f
                    )
                }
                val arrow = Path().apply {
                    moveTo(points.first().first * size.width, points.first().second * size.height)
                    points.drop(1).forEach { (x, y) -> lineTo(x * size.width, y * size.height) }
                    close()
                }
                drawPath(path = arrow, color = tint, style = Fill)
            }

            ChangeDirection.NO_CHANGE -> {
                val barWidth = size.width * 0.21f
                val barHeight = size.height * 0.68f
                val top = size.height * 0.16f
                drawRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.185f, top),
                    size = Size(barWidth, barHeight)
                )
                drawRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.605f, top),
                    size = Size(barWidth, barHeight)
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F5, widthDp = 240, heightDp = 80)
@Composable
private fun ChangeDirectionIndicatorsPreview() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChangeDirectionIndicatorPreviewItem(
                direction = ChangeDirection.DOWN,
                tint = Color(0xFF2E7D32),
                label = "Down"
            )
            ChangeDirectionIndicatorPreviewItem(
                direction = ChangeDirection.UP,
                tint = Color(0xFFC62828),
                label = "Up"
            )
            ChangeDirectionIndicatorPreviewItem(
                direction = ChangeDirection.NO_CHANGE,
                tint = Color(0xFF1565C0),
                label = "No change"
            )
        }
    }
}

@Composable
private fun ChangeDirectionIndicatorPreviewItem(
    direction: ChangeDirection,
    tint: Color,
    label: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ChangeDirectionIndicator(direction, tint, label)
        Text(label)
    }
}