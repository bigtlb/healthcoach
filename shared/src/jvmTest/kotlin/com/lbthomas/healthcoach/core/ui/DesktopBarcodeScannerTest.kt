package com.lbthomas.healthcoach.core.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.Result as ZxingResult
import com.google.zxing.ResultMetadataType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.awt.image.BufferedImage

class DesktopBarcodeScannerTest {
    @Test
    fun `mirror preview is enabled by default and remembered for the desktop session`() {
        assertTrue(DesktopBarcodeScannerSession.mirrorPreview)

        try {
            DesktopBarcodeScannerSession.mirrorPreview = false
            assertFalse(DesktopBarcodeScannerSession.mirrorPreview)
            DesktopBarcodeScannerSession.mirrorPreview = true
            assertTrue(DesktopBarcodeScannerSession.mirrorPreview)
        } finally {
            DesktopBarcodeScannerSession.mirrorPreview = true
        }
    }

    @Test
    fun `maps supported desktop systems to FFmpeg camera input formats`() {
        assertEquals("video4linux2", desktopCameraInputFormat("Linux"))
        assertEquals("dshow", desktopCameraInputFormat("Windows 11"))
        assertEquals("avfoundation", desktopCameraInputFormat("Mac OS X"))
        assertNull(desktopCameraInputFormat("FreeBSD"))
    }

    @Test
    fun `tries the system default camera before remaining devices`() {
        assertEquals(listOf(2, 0, 1), preferredCameraIndexes(deviceCount = 3, defaultDevice = 2))
        assertEquals(listOf(0, 1), preferredCameraIndexes(deviceCount = 2, defaultDevice = -1))
        assertTrue(preferredCameraIndexes(deviceCount = 0, defaultDevice = -1).isEmpty())
        assertFalse(preferredCameraIndexes(deviceCount = 2, defaultDevice = 9).isEmpty())
    }

    @Test
    fun `decodes frames automatically or only when a manual capture is requested`() {
        assertTrue(shouldDecodeDesktopFrame(autoScanEnabled = true, captureRequested = false))
        assertTrue(shouldDecodeDesktopFrame(autoScanEnabled = false, captureRequested = true))
        assertFalse(shouldDecodeDesktopFrame(autoScanEnabled = false, captureRequested = false))
    }

    @Test
    fun `decodes UPC-A barcode images`() {
        val code = "012345678905"
        val matrix = MultiFormatWriter().encode(code, BarcodeFormat.UPC_A, 400, 180)
        val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                image.setRGB(x, y, if (matrix.get(x, y)) 0x000000 else 0xFFFFFF)
            }
        }

        assertEquals(code, decodeBarcodeImage(image))
        var usedContrastFallback = false
        assertEquals(
            code,
            decodeBarcodeImageWithContrastFallback(image) { usedContrastFallback = true }
        )
        assertFalse(usedContrastFallback)
    }

    @Test
    fun `ZXing result metadata accepts enum keys`() {
        val result = ZxingResult("012345678905", null, null, BarcodeFormat.UPC_A)

        result.putMetadata(ResultMetadataType.UPC_EAN_EXTENSION, "12345")

        assertEquals("12345", result.resultMetadata[ResultMetadataType.UPC_EAN_EXTENSION])
    }

    @Test
    fun `decoder runtime exception is reported without failing the frame`() {
        var reportedFailure: RuntimeException? = null
        var reset = false

        assertNull(
            decodeBarcodeResultSafely(
                decode = { throw NullPointerException("ZXing metadata initialization failed") },
                reset = { reset = true },
                onDecodeFailure = { reportedFailure = it }
            )
        )
        assertEquals("ZXing metadata initialization failed", reportedFailure?.message)
        assertTrue(reset)
    }

    @Test
    fun `contrast fallback decodes a low contrast UPC-A image`() {
        val code = "012345678905"
        val matrix = MultiFormatWriter().encode(code, BarcodeFormat.UPC_A, 400, 180)
        val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                val intensity = if (matrix.get(x, y)) 120 else 132
                val pixel = (intensity shl 16) or (intensity shl 8) or intensity
                image.setRGB(x, y, pixel)
            }
        }

        assertNull(decodeBarcodeImage(image))
        var usedContrastFallback = false
        assertEquals(
            code,
            decodeBarcodeImageWithContrastFallback(image) { usedContrastFallback = true }
        )
        assertTrue(usedContrastFallback)
    }

    @Test
    fun `returns no result for a blank image`() {
        val image = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)
        assertNull(decodeBarcodeImage(image))
    }
}