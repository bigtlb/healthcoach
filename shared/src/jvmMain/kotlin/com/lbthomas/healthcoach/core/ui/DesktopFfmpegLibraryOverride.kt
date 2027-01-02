package com.lbthomas.healthcoach.core.ui

import co.touchlab.kermit.Logger
import org.bytedeco.javacpp.Loader
import java.io.File

private val ffmpegOverrideLogger = Logger.withTag("DesktopNativeLibraries")

private val requiredFfmpegModules = setOf("avutil", "avcodec", "avformat", "avdevice", "swscale", "swresample")

internal fun desktopFfmpegOverrideDirectory(
    osName: String,
    platform: String,
    userHome: File,
    environment: Map<String, String>
): File {
    environment["HEALTHCOACH_FFMPEG_DIR"]
        ?.takeIf(String::isNotBlank)
        ?.let { return File(it).absoluteFile }

    val normalizedOsName = osName.lowercase()
    val dataDirectory = when {
        normalizedOsName.contains("windows") -> {
            val localAppData = environment["LOCALAPPDATA"]?.takeIf(String::isNotBlank)
                ?: File(userHome, "AppData/Local").path
            File(localAppData, "HealthCoach/ffmpeg")
        }

        normalizedOsName.contains("mac") || normalizedOsName.contains("darwin") ->
            File(userHome, "Library/Application Support/HealthCoach/ffmpeg")

        else -> {
            val xdgDataHome = environment["XDG_DATA_HOME"]
                ?.takeIf { it.isNotBlank() && File(it).isAbsolute }
                ?.let(::File)
                ?: File(userHome, ".local/share")
            File(xdgDataHome, "healthcoach/ffmpeg")
        }
    }

    return File(dataDirectory, platform)
}

internal fun desktopNativePlatform(osName: String, architecture: String): String? {
    val normalizedOsName = osName.lowercase()
    val normalizedArchitecture = architecture.lowercase()
    val is64BitX86 = normalizedArchitecture in setOf("amd64", "x86_64")
    val isArm64 = normalizedArchitecture in setOf("aarch64", "arm64")

    return when {
        normalizedOsName.contains("windows") && is64BitX86 -> "windows-x86_64"
        (normalizedOsName.contains("mac") || normalizedOsName.contains("darwin")) && isArm64 -> "macosx-arm64"
        (normalizedOsName.contains("mac") || normalizedOsName.contains("darwin")) && is64BitX86 -> "macosx-x86_64"
        normalizedOsName.contains("linux") && is64BitX86 -> "linux-x86_64"
        normalizedOsName.contains("linux") && isArm64 -> "linux-arm64"
        else -> null
    }
}

internal fun missingFfmpegModules(libraryFileNames: Iterable<String>): Set<String> {
    val presentModules = libraryFileNames
        .filter(::isFfmpegSharedLibrary)
        .flatMap { fileName -> requiredFfmpegModules.filter { module -> fileName.contains(module, ignoreCase = true) } }
        .toSet()
    return requiredFfmpegModules - presentModules
}

private fun isFfmpegSharedLibrary(fileName: String): Boolean {
    val lowerName = fileName.lowercase()
    if (lowerName.startsWith("libjni") || lowerName.startsWith("jni")) return false
    val isSharedLibrary = lowerName.endsWith(".dll") || lowerName.endsWith(".dylib") || ".so" in lowerName
    return isSharedLibrary && requiredFfmpegModules.any { module -> lowerName.contains(module) }
}

fun configureDesktopFfmpegLibraryOverride(
    osName: String = System.getProperty("os.name", ""),
    architecture: String = System.getProperty("os.arch", ""),
    userHome: File = File(System.getProperty("user.home", ".")),
    environment: Map<String, String> = System.getenv()
) {
    val platform = desktopNativePlatform(osName, architecture) ?: return
    val directory = desktopFfmpegOverrideDirectory(
        osName = osName,
        platform = platform,
        userHome = userHome,
        environment = environment
    )
    if (!directory.isDirectory) return

    val libraryFileNames = directory.listFiles()?.filter(File::isFile)?.map(File::getName).orEmpty()
    val missingModules = missingFfmpegModules(libraryFileNames)
    if (missingModules.isNotEmpty()) {
        ffmpegOverrideLogger.w(
            "Ignoring incomplete FFmpeg replacement directory $directory; missing shared libraries for " +
                missingModules.sorted().joinToString()
        )
        return
    }

    System.setProperty("org.bytedeco.javacpp.pathsFirst", "true")
    System.setProperty("org.bytedeco.javacpp.platform.library.path", directory.absolutePath)

    try {
        val ffmpegBindings = Class.forName(
            "org.bytedeco.ffmpeg.global.avdevice",
            false,
            Thread.currentThread().contextClassLoader
        )
        Loader.load(ffmpegBindings, Loader.loadProperties(), true)
        ffmpegOverrideLogger.i("Loaded FFmpeg native libraries from replacement directory $directory")
    } catch (failure: Exception) {
        ffmpegOverrideLogger.e("Could not load FFmpeg replacement libraries from $directory", failure)
        throw IllegalStateException(
            "HealthCoach could not load the FFmpeg replacement libraries in $directory. " +
                "Remove or correct the replacement files, then restart HealthCoach.",
            failure
        )
    } catch (failure: LinkageError) {
        ffmpegOverrideLogger.e("Could not load FFmpeg replacement libraries from $directory", failure)
        throw IllegalStateException(
            "HealthCoach could not load the FFmpeg replacement libraries in $directory. " +
                "Remove or correct the replacement files, then restart HealthCoach.",
            failure
        )
    }
}