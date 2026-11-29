package com.example.badmintonbuddy

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** iOS fallback: practice-clip recording isn't implemented yet; the section explains this instead of failing. */
actual object PracticeClipStore {
    actual val isSupported: Boolean = false
    actual suspend fun list(): List<PracticeClip> = emptyList()
    actual suspend fun update(clip: PracticeClip) = Unit
    actual suspend fun delete(id: String) = Unit
    actual suspend fun deleteAll() = Unit
    actual fun formatDate(millis: Long): String = PracticeClipRules.formatUtcDate(millis)
}

@Composable
actual fun rememberClipRecorder(onResult: (ClipCaptureResult) -> Unit): ClipRecorder = remember {
    ClipRecorder(unavailableReason = "Recording practice clips is currently available on Android only.") {
        onResult(ClipCaptureResult.Failed("Recording practice clips is currently available on Android only."))
    }
}

@Composable
actual fun rememberClipUploader(onPicked: (suspend () -> PracticeClip) -> Unit): ClipRecorder = remember {
    ClipRecorder(unavailableReason = "Upload is available on Android") {
        onPicked { throw ClipImportException("Upload is available on Android") }
    }
}

@Composable
actual fun EncryptedClipPlayer(clipId: String, modifier: Modifier) {
    Text("Playback is currently available on Android only.", modifier = modifier.padding(16.dp))
}
