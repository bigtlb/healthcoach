package com.lbthomas.healthcoach.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun BarcodeScanAction(
    onBarcodeScanned: (String) -> Unit,
    modifier: Modifier,
    contentDescription: String,
    label: String?,
    isSmallFab: Boolean,
    isFab: Boolean
) = Unit