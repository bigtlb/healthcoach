package com.lbthomas.healthcoach.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun BoxScope.VerticalScrollFadeOverlay(
    canScrollForward: Boolean,
    fadeColor: Color
) {
    if (canScrollForward) {
        val fadeBrush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, fadeColor.copy(alpha = 0.9f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(28.dp)
                .drawWithCache {
                    onDrawBehind { drawRect(fadeBrush) }
                }
        )
    }
}