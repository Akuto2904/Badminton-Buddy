package com.example.badmintonbuddy

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** RECORD_AUDIO, asked for only when the user turns voice scoring on (never at startup). */
@Composable
actual fun rememberMicPermission(): MicPermission {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val callback = pending[0]
        pending[0] = null
        callback?.invoke(granted)
    }
    return remember(context, launcher) {
        MicPermission(
            isGranted = {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            },
            request = { onResult ->
                pending[0] = onResult
                try {
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                } catch (e: Exception) {
                    pending[0] = null
                    onResult(false)
                }
            },
            openSettings = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )
    }
}
