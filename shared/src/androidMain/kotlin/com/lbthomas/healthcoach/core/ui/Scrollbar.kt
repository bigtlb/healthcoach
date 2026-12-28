package com.lbthomas.healthcoach.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color


@Composable
actual fun VerticalScrollbarBox(
    state: LazyListState,
    modifier: Modifier,
    fadeColor: Color,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier) {
        content()
        VerticalScrollFadeOverlay(state.canScrollForward, fadeColor)
    }
}

@Composable
actual fun VerticalScrollbarBox(
    state: ScrollState,
    modifier: Modifier,
    fadeColor: Color,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier) {
        content()
        VerticalScrollFadeOverlay(state.canScrollForward, fadeColor)
    }
}
