package com.example.badmintonbuddy

/** iOS stub: the code can be copied, and pasted on the other phone. */
internal actual object TextSharing {
    actual val supported: Boolean = false
    actual fun share(text: String, title: String): Boolean = false
}

/** iOS stub: codes are pasted. */
internal actual object QrScanner {
    actual val supported: Boolean = false
    actual fun scan(onResult: (ScanResult) -> Unit) = onResult(ScanResult.Cancelled)
}
