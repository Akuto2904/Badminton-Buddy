package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

@Composable
actual fun EncryptedClipPlayer(clipId: String, modifier: Modifier) {
    var error by remember(clipId) { mutableStateOf<String?>(null) }
    var prepared by remember(clipId) { mutableStateOf(false) }
    var playing by remember(clipId) { mutableStateOf(false) }
    var durationMs by remember(clipId) { mutableIntStateOf(0) }
    var positionMs by remember(clipId) { mutableIntStateOf(0) }
    var aspect by remember(clipId) { mutableFloatStateOf(16f / 9f) }
    val player = remember(clipId) { MediaPlayer() }

    val openSource = remember(clipId) { arrayOfNulls<EncryptedClipDataSource>(1) }

    DisposableEffect(clipId) {
        onDispose {
            runCatching { player.release() }
            runCatching { openSource[0]?.close() }
            openSource[0] = null
        }
    }

    LaunchedEffect(clipId) {
        // Unwrapping the clip key touches the Keystore and disk, so keep it off the main thread.
        // clipFile() returns null for an id that isn't in the clip index, so arbitrary files can't be played.
        // NonCancellable: if the screen leaves mid-open, the result is still returned and closed below
        // instead of being dropped with its file handle still open.
        val source = withContext(Dispatchers.IO + NonCancellable) {
            runCatching { PracticeClipStore.clipFile(clipId)?.let(::EncryptedClipDataSource) }.getOrNull()
        }
        if (source == null) {
            error = "This clip can't be opened. It may be missing or damaged."
        } else if (!isActive) {
            source.close()
        } else {
            openSource[0] = source
            runCatching {
                player.setOnPreparedListener {
                    prepared = true
                    durationMs = it.duration.coerceAtLeast(0)
                    it.start()
                    playing = true
                }
                player.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) aspect = w.toFloat() / h }
                player.setOnCompletionListener { playing = false; positionMs = durationMs }
                player.setOnErrorListener { _, _, _ ->
                    error = "Playback failed. The clip may be damaged."
                    playing = false
                    true
                }
                player.setDataSource(source)
                player.prepareAsync()
            }.onFailure { error = "Playback couldn't start on this device." }
        }
    }

    LaunchedEffect(playing) {
        while (playing) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(positionMs)
            delay(250)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(0.4f, 2.5f)).background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(0.4f, 2.5f)),
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            private var surface: Surface? = null
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                surface = Surface(st).also { s -> runCatching { player.setSurface(s) } }
                            }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                runCatching { player.setSurface(null) }
                                surface?.release()
                                surface = null
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        }
                    }
                }
            )
            val message = error
            if (message != null) {
                Text(message, color = Color.White, modifier = Modifier.padding(16.dp))
            } else if (!prepared) {
                CircularProgressIndicator(color = Color.White)
            }
        }
        if (error == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = prepared,
                    onClick = {
                        runCatching {
                            if (player.isPlaying) {
                                player.pause(); playing = false
                            } else {
                                if (durationMs > 0 && positionMs >= durationMs) player.seekTo(0)
                                player.start(); playing = true
                            }
                        }
                    }
                ) { Text(if (playing) "Pause" else "Play") }
                Text(
                    "${formatDuration(positionMs / 1000)} / ${formatDuration(durationMs / 1000)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Slider(
                enabled = prepared && durationMs > 0,
                value = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
                onValueChange = { fraction ->
                    positionMs = (fraction * durationMs).toInt()
                    runCatching { player.seekTo(positionMs) }
                }
            )
        }
    }
}
