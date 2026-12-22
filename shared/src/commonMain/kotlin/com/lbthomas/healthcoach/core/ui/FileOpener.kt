package com.lbthomas.healthcoach.core.ui

/**
 * Opens a text file in the system's default text editor.
 * Returns a failure when the platform cannot open files this way or the file is missing.
 */
expect fun openInDefaultEditor(filePath: String): Result<Unit>
