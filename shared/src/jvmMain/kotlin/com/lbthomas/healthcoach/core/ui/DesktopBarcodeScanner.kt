package com.lbthomas.healthcoach.core.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import co.touchlab.kermit.Logger
import com.google.zxing.BinaryBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result as ZxingResult
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.bytedeco.ffmpeg.avdevice.AVDeviceInfoList
import org.bytedeco.ffmpeg.avformat.AVInputFormat
import org.bytedeco.ffmpeg.global.avdevice.avdevice_free_list_devices
import org.bytedeco.ffmpeg.global.avdevice.avdevice_list_input_sources
import org.bytedeco.ffmpeg.global.avdevice.avdevice_register_all
import org.bytedeco.ffmpeg.global.avformat.av_find_input_format
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.Java2DFrameConverter
import java.awt.image.BufferedImage

internal data class DesktopCameraDevice(
    val id: String,
    val description: String,
    val inputFormat: String
)

private val cameraLogger = Logger.withTag("BarcodeScanner")

internal object DesktopBarcodeScannerSession {
    var mirrorPreview: Boolean = true
}

internal fun desktopCameraInputFormat(osName: String): String? = when {
    osName.contains("win", ignoreCase = true) -> "dshow"
    osName.contains("mac", ignoreCase = true) || osName.contains("darwin", ignoreCase = true) -> "avfoundation"
    osName.contains("linux", ignoreCase = true) -> "video4linux2"
    else -> null
}

internal fun preferredCameraIndexes(deviceCount: Int, defaultDevice: Int): List<Int> {
    if (deviceCount <= 0) return emptyList()
    val defaultIndex = defaultDevice.takeIf { it in 0 until deviceCount } ?: 0
    return listOf(defaultIndex) + (0 until deviceCount).filterNot { it == defaultIndex }
}

internal fun shouldDecodeDesktopFrame(autoScanEnabled: Boolean, captureRequested: Boolean): Boolean =
    autoScanEnabled || captureRequested

internal fun enumerateDesktopCameraDevices(osName: String = System.getProperty("os.name")): List<DesktopCameraDevice> {
    val inputFormatName = desktopCameraInputFormat(osName)
        ?: throw UnsupportedOperationException("Desktop camera scanning is not supported on $osName.")

    avdevice_register_all()
    val inputFormat: AVInputFormat = av_find_input_format(inputFormatName)
        ?: throw IllegalStateException("FFmpeg does not provide the $inputFormatName camera input format.")
    val deviceList = AVDeviceInfoList()
    try {
        val result = avdevice_list_input_sources(inputFormat, null as String?, null, deviceList)
        if (result < 0) {
            throw IllegalStateException("FFmpeg could not enumerate camera devices using $inputFormatName.")
        }

        val count = deviceList.nb_devices().coerceAtLeast(0)
        return preferredCameraIndexes(count, deviceList.default_device()).mapNotNull { index ->
            val device = deviceList.devices(index)
            val id = device.device_name()?.getString()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val description = device.device_description()?.getString()?.takeIf(String::isNotBlank) ?: id
            DesktopCameraDevice(id, description, inputFormatName)
        }
    } finally {
        avdevice_free_list_devices(deviceList)
        deviceList.close()
    }
}

internal fun decodeBarcodeImage(
    image: BufferedImage,
    reader: MultiFormatReader = createBarcodeReader(),
    onDecodeFailure: (RuntimeException) -> Unit = {}
): String? {
    val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
    return decodeBarcodePixels(image.width, image.height, pixels, reader, onDecodeFailure)
}

internal fun decodeBarcodeImageWithContrastFallback(
    image: BufferedImage,
    reader: MultiFormatReader = createBarcodeReader(),
    onDecodeFailure: (RuntimeException) -> Unit = {},
    onContrastFallback: () -> Unit = {}
): String? {
    val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
    var decodeFailed = false
    val reportDecodeFailure: (RuntimeException) -> Unit = {
        decodeFailed = true
        onDecodeFailure(it)
    }
    decodeBarcodePixels(image.width, image.height, pixels, reader, reportDecodeFailure)?.let { return it }

    if (decodeFailed || !normalizeBarcodeContrast(pixels)) return null
    onContrastFallback()
    return decodeBarcodePixels(image.width, image.height, pixels, reader, reportDecodeFailure)
}

private fun decodeBarcodePixels(
    width: Int,
    height: Int,
    pixels: IntArray,
    reader: MultiFormatReader,
    onDecodeFailure: (RuntimeException) -> Unit
): String? {
    val luminance = RGBLuminanceSource(width, height, pixels)
    val bitmap = BinaryBitmap(HybridBinarizer(luminance))
    return decodeBarcodeResultSafely(
        decode = { reader.decodeWithState(bitmap) },
        reset = reader::reset,
        onDecodeFailure = onDecodeFailure
    )
}

internal fun decodeBarcodeResultSafely(
    decode: () -> ZxingResult,
    reset: () -> Unit,
    onDecodeFailure: (RuntimeException) -> Unit = {}
): String? = try {
    decode().text.trim().takeIf(String::isNotEmpty)
} catch (_: NotFoundException) {
    null
} catch (failure: RuntimeException) {
    onDecodeFailure(failure)
    null
} finally {
    reset()
}

private fun normalizeBarcodeContrast(pixels: IntArray): Boolean {
    val histogram = IntArray(256)
    pixels.forEach { pixel ->
        val luminance = pixelLuminance(pixel)
        histogram[luminance]++
    }

    val lowPercentile = (pixels.size * 0.02).toInt()
    val highPercentile = (pixels.size * 0.98).toInt()
    var accumulated = 0
    var low = 0
    for (intensity in histogram.indices) {
        accumulated += histogram[intensity]
        if (accumulated > lowPercentile) {
            low = intensity
            break
        }
    }

    accumulated = 0
    var high = 255
    for (intensity in histogram.indices) {
        accumulated += histogram[intensity]
        if (accumulated > highPercentile) {
            high = intensity
            break
        }
    }
    if (high - low >= 180 || high <= low) return false

    val range = high - low
    pixels.indices.forEach { index ->
        val normalized = ((pixelLuminance(pixels[index]) - low) * 255 / range).coerceIn(0, 255)
        pixels[index] = (normalized shl 16) or (normalized shl 8) or normalized
    }
    return true
}

private fun pixelLuminance(pixel: Int): Int {
    val red = pixel shr 16 and 0xFF
    val green = pixel shr 8 and 0xFF
    val blue = pixel and 0xFF
    return (red * 299 + green * 587 + blue * 114) / 1000
}

private fun createBarcodeReader(): MultiFormatReader = MultiFormatReader().apply {
    setHints(
        mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.EAN_8,
                BarcodeFormat.EAN_13,
                BarcodeFormat.CODE_128,
                BarcodeFormat.ITF
            ),
            DecodeHintType.TRY_HARDER to true
        )
    )
}

internal suspend fun scanDesktopCamera(
    onPreview: (ImageBitmap) -> Unit,
    onScanProgress: (Int) -> Unit,
    onBarcode: (String) -> Unit,
    autoScanEnabled: StateFlow<Boolean>,
    captureRequests: ReceiveChannel<Unit>,
    onCaptureResult: (Boolean) -> Unit
) = withContext(Dispatchers.IO) {
    val devices = enumerateDesktopCameraDevices()
    cameraLogger.i("Found ${devices.size} desktop camera input(s); trying the default device first.")
    if (devices.isEmpty()) {
        throw IllegalStateException("No camera devices were found. Connect a webcam and check its privacy permissions.")
    }

    val (device, grabber) = openDesktopCamera(devices)
    val converter = Java2DFrameConverter()
    val reader = createBarcodeReader()
    var frameNumber = 0
    var decodeAttemptCount = 0
    var autoDecodeAttemptCount = 0
    var manualCaptureCount = 0
    var contrastFallbackCount = 0
    var decodeFailureCount = 0
    var terminationReason = "scan loop stopped"
    try {
        cameraLogger.i("Desktop camera opened: ${device.description} (${device.inputFormat}).")
        while (currentCoroutineContext().isActive) {
            val frame = grabber.grabImage() ?: continue
            val image = converter.convert(frame) ?: continue
            frameNumber++
            if (frameNumber % 2 != 0) continue

            val captureRequested = captureRequests.tryReceive().isSuccess
            val autoScan = autoScanEnabled.value
            val shouldDecode = shouldDecodeDesktopFrame(autoScan, captureRequested)
            var usedContrastFallback = false
            val barcode = if (shouldDecode) {
                decodeAttemptCount++
                if (autoScan) autoDecodeAttemptCount++
                decodeBarcodeImageWithContrastFallback(
                    image = image,
                    reader = reader,
                    onContrastFallback = {
                        contrastFallbackCount++
                        usedContrastFallback = true
                    },
                    onDecodeFailure = { failure ->
                        decodeFailureCount++
                        if (decodeFailureCount == 1) {
                            cameraLogger.e("Barcode decoder failed for a frame; continuing camera scan.", failure)
                        }
                    }
                )
            } else null

            if (captureRequested) {
                manualCaptureCount++
                cameraLogger.i(
                    "Manual capture processed frame=$frameNumber image=${image.width}x${image.height} " +
                        "barcodeFound=${barcode != null} usedContrastFallback=$usedContrastFallback" +
                        "${barcode?.let { " value=$it" }.orEmpty()}."
                )
            } else if (autoScan && barcode == null && autoDecodeAttemptCount > 0 && autoDecodeAttemptCount % 300 == 0) {
                cameraLogger.d(
                    "Auto scan checked $autoDecodeAttemptCount frames without a match; " +
                        "latest frame=$frameNumber image=${image.width}x${image.height} " +
                        "contrastFallbacks=$contrastFallbackCount."
                )
            }
            if (barcode != null) {
                terminationReason = "barcode detected"
                cameraLogger.i(
                    "Barcode detected mode=${if (autoScan) "auto" else "manual"} " +
                        "frame=$frameNumber image=${image.width}x${image.height} " +
                        "usedContrastFallback=$usedContrastFallback value=$barcode."
                )
            }
            val preview = image.toComposeImageBitmap()
            withContext(Dispatchers.Main.immediate) {
                onPreview(preview)
                if (shouldDecode) onScanProgress(decodeAttemptCount)
                if (captureRequested) onCaptureResult(barcode != null)
                barcode?.let(onBarcode)
            }
            if (barcode != null) break
        }
    } catch (cancelled: CancellationException) {
        if (terminationReason != "barcode detected") terminationReason = "cancelled"
        throw cancelled
    } catch (failure: Exception) {
        terminationReason = "failed"
        cameraLogger.e("Desktop camera capture failed.", failure)
        throw failure
    } finally {
        runCatching { grabber.stop() }
        runCatching { grabber.release() }
        runCatching { converter.close() }
        cameraLogger.i(
            "Desktop camera closed reason=$terminationReason frames=$frameNumber " +
                "decodeAttempts=$decodeAttemptCount manualCaptures=$manualCaptureCount " +
                "decodeFailures=$decodeFailureCount."
        )
    }
}

private fun openDesktopCamera(devices: List<DesktopCameraDevice>): Pair<DesktopCameraDevice, FFmpegFrameGrabber> {
    var lastFailure: Exception? = null
    devices.forEach { device ->
        val grabber = FFmpegFrameGrabber(device.id).apply {
            format = device.inputFormat
        }
        try {
            grabber.start()
            return device to grabber
        } catch (failure: Exception) {
            lastFailure = failure
            cameraLogger.d(
                "Could not open camera input ${device.description}; trying the next device. ${failure.message.orEmpty()}"
            )
            runCatching { grabber.stop() }
            runCatching { grabber.release() }
        }
    }

    throw IllegalStateException(
        "No camera device could be opened. Check desktop camera permissions and close other camera apps.",
        lastFailure
    )
}