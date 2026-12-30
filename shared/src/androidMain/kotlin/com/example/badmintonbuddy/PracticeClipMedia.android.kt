package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.launch

private const val CAPTURE_DIR = "clip_capture"

private fun captureDir(context: Context) = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }

/** The restored capture path, only if it still points inside our private capture folder. */
private fun captureFileOrNull(context: Context, path: String?): File? {
    val file = path?.let(::File) ?: return null
    val parent = file.canonicalFile.parentFile ?: return null
    return file.takeIf { parent == captureDir(context).canonicalFile }
}

@Composable
actual fun rememberClipRecorder(onResult: (ClipCaptureResult) -> Unit): ClipRecorder {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnResult by rememberUpdatedState(onResult)
    // Survives activity recreation while the camera app is in front.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { success ->
        val temp = captureFileOrNull(context, pendingPath)
        pendingPath = null
        when {
            temp == null -> latestOnResult(ClipCaptureResult.Failed("The recording could not be found."))
            // Some camera apps report failure even after writing the file, so trust the file contents.
            !temp.isFile || temp.length() == 0L -> {
                temp.delete()
                latestOnResult(ClipCaptureResult.Cancelled)
            }
            else -> scope.launch {
                val result = runCatching { PracticeClipStore.importCapture(temp) }
                temp.delete()
                latestOnResult(
                    result.fold(
                        onSuccess = { ClipCaptureResult.Saved(it) },
                        onFailure = { ClipCaptureResult.Failed("Couldn't save the clip securely: ${it.message ?: "unknown error"}") }
                    )
                )
            }
        }
    }

    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    return ClipRecorder(
        unavailableReason = if (hasCamera) null else "No camera was found on this device, so clips can't be recorded.",
        launch = launch@{
            if (!hasCamera) {
                latestOnResult(ClipCaptureResult.Failed("No camera was found on this device."))
                return@launch
            }
            val dir = captureDir(context)
            dir.listFiles()?.forEach { it.delete() } // clear leftovers from interrupted captures
            val temp = File(dir, "capture_${System.currentTimeMillis()}.mp4")
            try {
                temp.createNewFile()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.clipcapture", temp)
                pendingPath = temp.absolutePath
                launcher.launch(uri)
            } catch (e: ActivityNotFoundException) {
                temp.delete(); pendingPath = null
                latestOnResult(ClipCaptureResult.Failed("No camera app is available to record video."))
            } catch (e: SecurityException) {
                temp.delete(); pendingPath = null
                latestOnResult(ClipCaptureResult.Failed("Camera access was denied. Allow camera access in Settings to record clips."))
            } catch (e: Exception) {
                temp.delete(); pendingPath = null
                latestOnResult(ClipCaptureResult.Failed("Couldn't start recording: ${e.message ?: "unknown error"}"))
            }
        }
    )
}

/**
 * System Photo Picker, videos only. It needs no storage permission; where the system picker is missing,
 * the AndroidX contract falls back to the document picker, which is permission-free too. The picked Uri
 * is read by [PracticeClipStore.importUpload] on the IO dispatcher.
 */
@Composable
actual fun rememberClipUploader(onPicked: (suspend () -> PracticeClip) -> Unit): ClipRecorder {
    val latestOnPicked by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // Null means the user backed out of the picker: nothing to do.
        if (uri != null) latestOnPicked { PracticeClipStore.importUpload(uri) }
    }
    return remember(launcher) {
        ClipRecorder(unavailableReason = null) {
            try {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            } catch (e: ActivityNotFoundException) {
                latestOnPicked { throw ClipImportException("No app is available to choose a video.") }
            }
        }
    }
}
