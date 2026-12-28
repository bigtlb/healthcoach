package com.lbthomas.healthcoach.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun BarcodeScanAction(
    onBarcodeScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Scan barcode",
    label: String? = null,
    isSmallFab: Boolean = false,
    isFab: Boolean = false
)