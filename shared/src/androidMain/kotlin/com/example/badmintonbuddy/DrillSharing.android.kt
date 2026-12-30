package com.example.badmintonbuddy

import android.content.Intent
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

internal actual object TextSharing {
    actual val supported: Boolean = true

    actual fun share(text: String, title: String): Boolean {
        val activity = AndroidAppContext.activity ?: return false
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        return runCatching { activity.startActivity(Intent.createChooser(send, title)) }
            .onFailure { logWarning("TextSharing", "Unable to open the share sheet: $it") }
            .isSuccess
    }
}

/**
 * Google's code scanner: Play services shows the camera screen itself and returns only the text, so the
 * app needs no camera permission. Play services downloads the scanner once (see the manifest).
 */
internal actual object QrScanner {
    actual val supported: Boolean = true

    private const val UNAVAILABLE = "The QR scanner couldn't start. It needs Google Play services, and an internet " +
        "connection the first time. You can paste the code instead."

    actual fun scan(onResult: (ScanResult) -> Unit) {
        val activity = AndroidAppContext.activity ?: return onResult(ScanResult.Failed(UNAVAILABLE))
        try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(activity, options).startScan()
                .addOnSuccessListener { onResult(ScanResult.Text(it.rawValue.orEmpty())) }
                .addOnCanceledListener { onResult(ScanResult.Cancelled) }
                .addOnFailureListener { error ->
                    if ((error as? MlKitException)?.errorCode == MlKitException.CODE_SCANNER_CANCELLED) {
                        onResult(ScanResult.Cancelled)
                    } else {
                        logWarning("QrScanner", "Scan failed: $error")
                        onResult(ScanResult.Failed(UNAVAILABLE))
                    }
                }
        } catch (e: Exception) {
            logWarning("QrScanner", "Scanner unavailable: $e")
            onResult(ScanResult.Failed(UNAVAILABLE))
        }
    }
}
