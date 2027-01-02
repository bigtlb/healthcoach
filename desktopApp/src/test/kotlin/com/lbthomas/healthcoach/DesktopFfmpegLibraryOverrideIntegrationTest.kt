package com.lbthomas.healthcoach

import com.lbthomas.healthcoach.core.ui.configureDesktopFfmpegLibraryOverride
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopFfmpegLibraryOverrideIntegrationTest {
    @Test
    fun `loads external FFmpeg libraries when an integration directory is supplied`() {
        val directory = System.getenv("HEALTHCOACH_FFMPEG_INTEGRATION_DIR") ?: return

        configureDesktopFfmpegLibraryOverride(
            osName = "Linux",
            architecture = "x86_64",
            userHome = File("/home/sample"),
            environment = mapOf("HEALTHCOACH_FFMPEG_DIR" to directory)
        )

        assertEquals(File(directory).absolutePath, System.getProperty("org.bytedeco.javacpp.platform.library.path"))
        assertEquals("true", System.getProperty("org.bytedeco.javacpp.pathsFirst"))
    }
}