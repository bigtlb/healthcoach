package com.lbthomas.healthcoach.core.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopFfmpegLibraryOverrideTest {
    @Test
    fun `uses standard per-user replacement locations`() {
        val home = File("/home/sample")

        assertEquals(
            File("/home/sample/.local/share/healthcoach/ffmpeg/linux-x86_64"),
            desktopFfmpegOverrideDirectory("Linux", "linux-x86_64", home, emptyMap())
        )
        assertEquals(
            File("/home/sample/Library/Application Support/HealthCoach/ffmpeg/macosx-arm64"),
            desktopFfmpegOverrideDirectory("Mac OS X", "macosx-arm64", home, emptyMap())
        )
        assertEquals(
            File("/home/sample/AppData/Local/HealthCoach/ffmpeg/windows-x86_64"),
            desktopFfmpegOverrideDirectory("Windows 11", "windows-x86_64", home, emptyMap())
        )
        assertEquals(
            File("/home/sample/Library/Application Support/HealthCoach/ffmpeg/macosx-arm64"),
            desktopFfmpegOverrideDirectory("Darwin", "macosx-arm64", home, emptyMap())
        )
    }

    @Test
    fun `maps desktop operating systems to JavaCPP platform identifiers`() {
        assertEquals("windows-x86_64", desktopNativePlatform("Windows 11", "amd64"))
        assertEquals("macosx-arm64", desktopNativePlatform("Mac OS X", "aarch64"))
        assertEquals("linux-x86_64", desktopNativePlatform("Linux", "x86_64"))
        assertEquals("linux-arm64", desktopNativePlatform("Linux", "arm64"))
        assertEquals(null, desktopNativePlatform("FreeBSD", "amd64"))
    }

    @Test
    fun `honors an explicit replacement directory and XDG data home`() {
        val home = File("/home/sample")
        assertEquals(
            File("/opt/healthcoach-ffmpeg"),
            desktopFfmpegOverrideDirectory(
                "Linux",
                "linux-x86_64",
                home,
                mapOf("HEALTHCOACH_FFMPEG_DIR" to "/opt/healthcoach-ffmpeg")
            )
        )
        assertEquals(
            File("/data/user/healthcoach/ffmpeg/linux-x86_64"),
            desktopFfmpegOverrideDirectory(
                "Linux",
                "linux-x86_64",
                home,
                mapOf("XDG_DATA_HOME" to "/data/user")
            )
        )
    }

    @Test
    fun `requires the FFmpeg shared libraries used by the desktop scanner`() {
        val matchingLibraries = listOf(
            "libavutil.so.59",
            "libavcodec.so.61",
            "libavformat.so.61",
            "libavdevice.so.61",
            "libswscale.so.8",
            "libswresample.so.5"
        )

        assertTrue(missingFfmpegModules(matchingLibraries).isEmpty())
        assertEquals(
            setOf("avdevice", "swresample", "swscale"),
            missingFfmpegModules(matchingLibraries.take(3))
        )
    }
}