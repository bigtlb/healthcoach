package com.lbthomas.healthcoach.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
expect fun VerticalScrollbarBox(
    state: LazyListState,
    modifier: Modifier = Modifier,
    fadeColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit
)

@Composable
expect fun VerticalScrollbarBox(
    state: ScrollState,
    modifier: Modifier = Modifier,
    fadeColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit
)
