package com.example.badmintonbuddy

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch

@Composable
actual fun HealthConnectSection() {
    val sync = HealthExport.sync
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || sync == null) {
        UnavailableText()
    } else {
        HealthConnectControls(sync)
    }
}

@Composable
private fun UnavailableText() {
    Text("Health Connect isn't available on this phone. It needs Android 9 or newer.", style = MaterialTheme.typography.bodyMedium)
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun HealthConnectControls(sync: HealthSync) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by sync.state.collectAsState()
    var status by remember { mutableStateOf(HealthConnect.status(context)) }
    /** Null until checked. */
    var allowed by remember { mutableStateOf<Boolean?>(null) }
    var refused by rememberSaveable { mutableStateOf(false) }
    var installRequested by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    // The permission can be changed, and Health Connect installed or removed, while the app is in the background.
    LifecycleResumeEffect(Unit) {
        status = HealthConnect.status(context)
        if (status == HealthConnectStatus.AVAILABLE) {
            scope.launch {
                allowed = runCatching {
                    HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
                        .containsAll(HEALTH_PERMISSIONS)
                }.getOrNull()
                if (allowed == true) refused = false
            }
        }
        onPauseOrDispose { }
    }

    val permissionRequest = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        val ok = granted.containsAll(HEALTH_PERMISSIONS)
        allowed = ok
        refused = !ok
        if (ok) {
            sync.setEnabled(true)
            // Already on, with the permission given back: catch up on what was missed.
            scope.launch { sync.sync() }
        }
    }
    val requestPermission: () -> Unit = {
        runCatching { permissionRequest.launch(HEALTH_PERMISSIONS) }
            .onFailure { message = "Couldn't open Health Connect's permission screen." }
    }

    if (status == HealthConnectStatus.UNAVAILABLE) {
        UnavailableText()
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.switchRow(value = state.enabled) { on ->
                message = null
                when {
                    !on -> {
                        sync.setEnabled(false)
                        refused = false
                    }
                    status == HealthConnectStatus.NEEDS_INSTALL_OR_UPDATE -> installRequested = true
                    allowed == true -> sync.setEnabled(true)
                    else -> requestPermission()
                }
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Save workouts to Health Connect", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = state.enabled, onCheckedChange = null)
        }
        Text(
            "Adds each finished drill and match to Health Connect as a badminton workout, with its start and end " +
                "time. No names or scores are included, and the app can't read your health data.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (status == HealthConnectStatus.NEEDS_INSTALL_OR_UPDATE && (installRequested || state.enabled)) {
            Notice("Health Connect needs to be installed or updated first. Then come back and turn this on.")
            OutlinedButton(
                onClick = { if (!HealthConnect.openInstallPage(context)) message = "The Play Store isn't available on this phone." },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Get Health Connect") }
        } else if (refused || (state.enabled && allowed == false)) {
            Notice(
                if (state.enabled) "Health Connect no longer lets the app save workouts, so new ones aren't being added."
                else "Permission wasn't given, so nothing will be saved."
            )
            OutlinedButton(onClick = requestPermission, modifier = Modifier.fillMaxWidth()) { Text("Ask again") }
            // Android stops showing the request after it has been refused twice.
            OutlinedButton(
                onClick = { if (!HealthConnect.openSettings(context)) message = "Couldn't open Health Connect." },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Health Connect") }
        } else if (state.enabled && !state.backfilled) {
            OutlinedButton(
                enabled = !adding,
                onClick = {
                    scope.launch {
                        adding = true
                        message = when (val result = sync.backfill()) {
                            is HealthSyncResult.Done -> when (result.written) {
                                0 -> "No drills or matches in the last 30 days."
                                1 -> "1 workout from the last 30 days is in Health Connect."
                                else -> "${result.written} workouts from the last 30 days are in Health Connect."
                            }
                            HealthSyncResult.NotAllowed -> "Health Connect didn't allow it. Check the app's permission there."
                            is HealthSyncResult.Failed -> "Couldn't add them all. Try again."
                        }
                        adding = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (adding) "Adding…" else "Add my last 30 days") }
            Text(
                "Older sessions didn't record when they started, so those start times are estimated.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        message?.let { Notice(it) }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium
    )
}
