package com.lbthomas.healthcoach.core.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
actual fun BarcodeScanAction(
    onBarcodeScanned: (String) -> Unit,
    modifier: Modifier,
    contentDescription: String,
    label: String?,
    isSmallFab: Boolean,
    isFab: Boolean
) {
    val context = LocalContext.current
    val onBarcodeScannedState by rememberUpdatedState(onBarcodeScanned)
    val accessibleModifier = modifier.semantics { this.contentDescription = contentDescription }
    val startScan: () -> Unit = {
        runCatching {
            GmsBarcodeScanning.getClient(context)
                .startScan()
                .addOnSuccessListener { barcode ->
                    barcode.rawValue
                        ?.trim()
                        ?.takeIf(String::isNotEmpty)
                        ?.let(onBarcodeScannedState)
                }
                .addOnFailureListener { error ->
                    Logger.w("Barcode scanning failed", error)
                    Toast.makeText(context, "Unable to start barcode scanner. Check Google Play services.", Toast.LENGTH_LONG).show()
                }
        }.onFailure { error ->
            Logger.w("Unable to start barcode scanner", error)
            Toast.makeText(context, "Unable to start barcode scanner. Check Google Play services.", Toast.LENGTH_LONG).show()
        }
    }

    if (label != null) {
        Button(
            onClick = startScan,
            modifier = accessibleModifier
        ) {
            BarcodeGlyph()
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    } else if (isFab) {
        FloatingActionButton(
            onClick = startScan,
            modifier = accessibleModifier,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            BarcodeGlyph()
        }
    } else if (isSmallFab) {
        FloatingActionButton(
            onClick = startScan,
            modifier = accessibleModifier,
            shape = RoundedCornerShape(12.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            BarcodeGlyph(20.dp)
        }
    } else {
        IconButton(
            onClick = startScan,
            modifier = accessibleModifier
        ) {
            BarcodeGlyph()
        }
    }
}

@Composable
private fun BarcodeGlyph(size: Dp = 24.dp) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(size)) {
        drawBarcode(color)
    }
}

private fun DrawScope.drawBarcode(color: androidx.compose.ui.graphics.Color) {
    val widths = listOf(1, 2, 1, 1, 3, 1, 2, 1, 1, 2, 1, 1)
    val moduleWidth = size.width / (widths.sum() + widths.size + 2)
    val height = size.height * 0.72f
    var left = moduleWidth
    widths.forEachIndexed { index, width ->
        val barHeight = if (index == 0 || index == widths.lastIndex || index == widths.size / 2) {
            size.height * 0.92f
        } else {
            height
        }
        drawRect(
            color = color,
            topLeft = Offset(left, (size.height - barHeight) / 2f),
            size = Size(moduleWidth * width, barHeight)
        )
        left += moduleWidth * (width + 1)
    }
}