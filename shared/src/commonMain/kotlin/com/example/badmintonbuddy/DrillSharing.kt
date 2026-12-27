package com.example.badmintonbuddy

/** Sends text to other apps through the system share sheet. */
internal expect object TextSharing {
    /** False where there is no share sheet yet (iOS), so the button is hidden. */
    val supported: Boolean
    /** False if the share sheet couldn't be opened. */
    fun share(text: String, title: String): Boolean
}

internal sealed interface ScanResult {
    data class Text(val value: String) : ScanResult
    data object Cancelled : ScanResult
    data class Failed(val message: String) : ScanResult
}

/** Scans one QR code. */
internal expect object QrScanner {
    val supported: Boolean
    fun scan(onResult: (ScanResult) -> Unit)
}
