package com.lbthomas.healthcoach.core.ui

import java.awt.Desktop
import java.io.File
import java.io.FileNotFoundException

actual fun openInDefaultEditor(filePath: String): Result<Unit> = runCatching {
    val file = File(filePath)
    if (!file.isFile) throw FileNotFoundException(filePath)
    val os = System.getProperty("os.name", "").lowercase()

    // macOS: "open -t" uses the default text editor. Desktop.open() would hand a .log file to
    // Console.app, and Desktop.edit() is not supported there.
    if (os.contains("mac")) {
        ProcessBuilder("open", "-t", file.absolutePath).start()
        return@runCatching
    }

    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    when {
        desktop?.isSupported(Desktop.Action.EDIT) == true -> desktop.edit(file)
        desktop?.isSupported(Desktop.Action.OPEN) == true -> desktop.open(file)
        // java.awt.Desktop is often unavailable on Linux (Wayland, Flatpak); use the desktop's opener
        os.contains("linux") || os.contains("unix") -> ProcessBuilder("xdg-open", file.absolutePath).start()
        else -> throw UnsupportedOperationException("Opening files is not supported on $os")
    }
}
