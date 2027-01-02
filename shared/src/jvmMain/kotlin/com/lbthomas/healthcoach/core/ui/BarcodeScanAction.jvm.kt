package com.lbthomas.healthcoach.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

private val cameraLogger = Logger.withTag("BarcodeScanner")

private fun Throwable.rootCauseDescription(): String {
    var current = this
    var describedCause = this
    while (current.cause != null && current.cause !== current) {
        current = current.cause!!
        if (!current.message.isNullOrBlank()) describedCause = current
    }
    return listOfNotNull(
        describedCause::class.simpleName,
        describedCause.message?.takeIf(String::isNotBlank)
    ).joinToString(": ").ifBlank { "No camera backend details were provided." }
}

@Composable
actual fun BarcodeScanAction(
    onBarcodeScanned: (String) -> Unit,
    modifier: Modifier,
    contentDescription: String,
    label: String?,
    isSmallFab: Boolean,
    isFab: Boolean
) {
    val onBarcodeScannedState by rememberUpdatedState(onBarcodeScanned)
    var showScanner by remember { mutableStateOf(false) }
    var mirrorPreview by remember { mutableStateOf(DesktopBarcodeScannerSession.mirrorPreview) }
    val accessibleModifier = modifier.semantics { this.contentDescription = contentDescription }
    val startScan: () -> Unit = {
        cameraLogger.i("Desktop barcode scanner opened.")
        showScanner = true
    }

    if (label != null) {
        Button(onClick = startScan, modifier = accessibleModifier.testTag("scan_food_code")) {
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
        IconButton(onClick = startScan, modifier = accessibleModifier) {
            BarcodeGlyph()
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            mirrorPreview = mirrorPreview,
            onMirrorPreviewChange = { enabled ->
                mirrorPreview = enabled
                DesktopBarcodeScannerSession.mirrorPreview = enabled
                cameraLogger.i("Desktop barcode preview mirroring changed enabled=$enabled.")
            },
            onBarcodeScanned = { code ->
                cameraLogger.i("Desktop barcode result delivered; closing scanner dialog.")
                onBarcodeScannedState(code)
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }
}

@Composable
private fun BarcodeScannerDialog(
    mirrorPreview: Boolean,
    onMirrorPreviewChange: (Boolean) -> Unit,
    onBarcodeScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val onBarcodeScannedState by rememberUpdatedState(onBarcodeScanned)
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var isOpening by remember { mutableStateOf(true) }
    var retryCount by remember { mutableStateOf(0) }
    var autoScan by remember { mutableStateOf(true) }
    var scanAttempts by remember { mutableStateOf(0) }
    var capturePending by remember { mutableStateOf(false) }
    var captureMessage by remember { mutableStateOf<String?>(null) }
    val autoScanEnabled = remember { MutableStateFlow(true) }
    val captureRequests = remember { Channel<Unit>(Channel.CONFLATED) }

    DisposableEffect(captureRequests) {
        onDispose { captureRequests.close() }
    }

    LaunchedEffect(retryCount) {
        preview = null
        cameraError = null
        isOpening = true
        scanAttempts = 0
        capturePending = false
        captureMessage = null
        cameraLogger.i("Starting desktop barcode scan autoScan=${autoScanEnabled.value} retry=$retryCount.")
        try {
            scanDesktopCamera(
                onPreview = {
                    preview = it
                    isOpening = false
                },
                onScanProgress = { scanAttempts = it },
                onBarcode = onBarcodeScannedState,
                autoScanEnabled = autoScanEnabled,
                captureRequests = captureRequests,
                onCaptureResult = { barcodeFound ->
                    capturePending = false
                    captureMessage = if (barcodeFound) {
                        null
                    } else {
                        "No barcode found. Adjust the position and capture again."
                    }
                }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val details = failure.rootCauseDescription()
            cameraLogger.e("Desktop camera scan failed: $details", failure)
            cameraError = details
            capturePending = false
        } finally {
            isOpening = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Scan food barcode",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    preview?.let { image ->
                        Image(
                            bitmap = image,
                            contentDescription = "Desktop camera preview",
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = if (mirrorPreview) -1f else 1f },
                            contentScale = ContentScale.Fit
                        )
                    }

                    if (preview != null && cameraError == null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth(0.72f)
                                .height(104.dp)
                                .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                        )
                        Text(
                            text = "Aim guide only — the full frame is scanned",
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(12.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    when {
                        cameraError != null -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Unable to open the camera.",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = cameraError.orEmpty(),
                                modifier = Modifier.padding(top = 8.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            OutlinedButton(
                                onClick = { retryCount++ },
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text("Try again")
                            }
                        }
                        isOpening && preview == null -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Opening camera…", color = Color.White)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Auto scan", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = autoScan,
                            onCheckedChange = { enabled ->
                                autoScan = enabled
                                autoScanEnabled.value = enabled
                                captureMessage = null
                                cameraLogger.i("Desktop barcode auto scan changed enabled=$enabled.")
                                if (enabled) {
                                    val discardedCapture = captureRequests.tryReceive().isSuccess
                                    capturePending = false
                                    if (discardedCapture) {
                                        cameraLogger.d("Discarded a queued manual capture after enabling auto scan.")
                                    }
                                }
                            }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Mirror preview", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = mirrorPreview,
                            onCheckedChange = onMirrorPreviewChange
                        )
                    }

                    if (!autoScan) {
                        Button(
                            onClick = {
                                cameraLogger.i("Manual barcode capture requested.")
                                if (captureRequests.trySend(Unit).isSuccess) {
                                    capturePending = true
                                    captureMessage = "Capturing frame…"
                                } else {
                                    cameraLogger.w("Manual barcode capture request could not be queued.")
                                }
                            },
                            enabled = preview != null && cameraError == null && !capturePending
                        ) {
                            Text(if (capturePending) "Capturing…" else "Capture")
                        }
                    }
                }

                if (autoScan && cameraError == null && !isOpening) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Scanning… $scanAttempts frames checked. Keep the full barcode visible.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else if (!autoScan) {
                    Text(
                        text = captureMessage ?: "Position the full barcode in view, then capture a frame.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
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