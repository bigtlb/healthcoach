package com.lbthomas.healthcoach.core.logging

import java.io.File

/** Size above which the log file is rotated at startup. */
internal const val MAX_LOG_FILE_BYTES = 5L * 1024 * 1024

/**
 * Rotates [logFile] if it is larger than [maxBytes]: deletes the previous backup
 * (`<name>.1`), renames the current log to `<name>.1`, and leaves no current log, so the
 * next write starts a fresh file. At most two files are kept: the current log and one backup.
 *
 * Call this before any log writer opens the file. Returns true if the file was rotated.
 * Failures (for example a file locked by another process) are ignored and logging carries on
 * appending to the existing file.
 */
internal fun rotateLogIfTooLarge(logFile: File, maxBytes: Long = MAX_LOG_FILE_BYTES): Boolean {
    return try {
        if (!logFile.isFile || logFile.length() <= maxBytes) return false
        val backup = File(logFile.parentFile, "${logFile.name}.1")
        if (backup.exists() && !backup.delete()) return false
        logFile.renameTo(backup)
    } catch (_: Exception) {
        false
    }
}
