package com.lbthomas.healthcoach.core.ui

// Android writes no log file (it logs to Logcat), so there is nothing to open.
actual fun openInDefaultEditor(filePath: String): Result<Unit> =
    Result.failure(UnsupportedOperationException("Opening files in an editor is not supported on Android"))
