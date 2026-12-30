package com.example.badmintonbuddy

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
private fun SharePage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBackButton(onClick = onBack)
            Text(
                title,
                Modifier.padding(start = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        content()
    }
}

@Composable
private fun Message(text: String, isError: Boolean = false) = Text(
    text,
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium,
    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
)

/** Plain summary of a shared drill, for the share and import screens. */
@Composable
private fun SharedDrillSummary(drill: SharedDrill) {
    val naming = cornerNaming()
    Text(drill.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    when (drill) {
        is SharedDrill.Pattern -> {
            Text("Footwork pattern", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (drill.description.isNotEmpty()) Text(drill.description, style = MaterialTheme.typography.bodyMedium)
            Text(patternStepsText(drill.steps, naming), style = MaterialTheme.typography.bodyMedium)
        }
        is SharedDrill.Preset -> {
            Text("Drill preset", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(sharedPresetSummary(drill.config, naming), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun sharedPresetSummary(config: DrillConfig, naming: CornerNaming): String = drillPresetSummary(
    config.goalMode.name, config.targetReps.toLong(), config.targetDurationSeconds.toLong(), config.totalSets.toLong(),
    config.intervalSeconds.toDouble(), config.selectedDirections.joinToString(",") { it.name }, naming
) + (if (config.fakeCuesEnabled) " • fake cues" else "") + (if (config.movementVarianceEnabled) " • varied timing" else "")

/** Shows a drill's QR code and sends its code to other apps. */
@Suppress("DEPRECATION") // LocalClipboard has no common way to make a text entry yet.
@Composable
internal fun ShareDrillScreen(code: String, onBack: () -> Unit) {
    val drill = remember(code) { (DrillShareCode.decode(code) as? ShareCodeResult.Valid)?.drill }
    val clipboard = LocalClipboardManager.current
    var note by remember { mutableStateOf<String?>(null) }
    SharePage("Share drill", onBack) {
        if (drill == null) {
            Message("This drill can't be shared.", isError = true)
            return@SharePage
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { SharedDrillSummary(drill) }
        }
        if (TextSharing.supported) {
            Button(
                onClick = {
                    note = if (TextSharing.share(DrillShareCode.shareText(drill), "Share drill")) null
                    else "Sharing isn't available right now. Copy the code instead."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Send to another app") }
        }
        OutlinedButton(
            onClick = {
                clipboard.setText(AnnotatedString(DrillShareCode.shareText(drill)))
                note = "Copied."
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Copy code") }
        note?.let { Message(it) }
        Text("QR code", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "On the other phone, open Footwork › Import drill › Scan QR code.",
            style = MaterialTheme.typography.bodyMedium
        )
        // Always black on white with a clear margin: scanners need it, whatever the app's theme.
        Box(
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f)
                .background(Color.White).padding(24.dp)
        ) {
            Image(
                painter = rememberQrCodePainter(code),
                contentDescription = "QR code for ${drill.name}",
                modifier = Modifier.fillMaxSize()
            )
        }
        SelectionContainer { Text(code, style = MaterialTheme.typography.bodySmall) }
    }
}

/** Adds a drill from a pasted code, the clipboard or a QR code. Nothing is saved before the preview. */
@Suppress("DEPRECATION")
@Composable
internal fun ImportDrillScreen(
    onBack: () -> Unit,
    onUsePattern: (DrillPattern) -> Unit,
    onUsePreset: (DrillConfig) -> Unit
) {
    val repository = DatabaseProvider.repository
    val patterns by remember(repository) {
        repository?.patterns?.observeAll() ?: flowOf(emptyList())
    }.collectAsState(emptyList())
    val presets by remember(repository) {
        repository?.observeDrillPresets() ?: flowOf(emptyList())
    }.collectAsState(emptyList())
    val clipboard = LocalClipboardManager.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val scope = rememberCoroutineScope()

    var text by rememberSaveable { mutableStateOf("") }
    /** The checked code being previewed. */
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var offered by remember { mutableStateOf<ShareCodeResult.Valid?>(null) }
    var clipboardRead by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var savedName by rememberSaveable { mutableStateOf<String?>(null) }
    var useSaved by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Read once per visit, and only here, because Android tells the player when an app reads the clipboard.
    // Android only allows it once the window has focus.
    LaunchedEffect(focused) {
        if (!focused || clipboardRead) return@LaunchedEffect
        clipboardRead = true
        val copied = runCatching { clipboard.getText()?.text }.getOrNull() ?: return@LaunchedEffect
        if (DrillShareCode.looksLikeCode(copied)) offered = DrillShareCode.decode(copied) as? ShareCodeResult.Valid
    }

    fun check(input: String) {
        when (val result = DrillShareCode.decode(input)) {
            is ShareCodeResult.Valid -> { code = result.code; error = null }
            is ShareCodeResult.Invalid -> { code = null; error = result.message }
        }
    }

    val drill = remember(code) { code?.let { (DrillShareCode.decode(it) as? ShareCodeResult.Valid)?.drill } }

    fun save(drill: SharedDrill) {
        val store = repository ?: run { error = "App storage is not ready yet. Try again in a moment."; return }
        saving = true
        scope.launch {
            try {
                when (drill) {
                    is SharedDrill.Pattern -> {
                        val pattern = store.patterns.import(drill.name, drill.description, drill.steps)
                        savedName = pattern.name
                        useSaved = { onUsePattern(pattern) }
                    }
                    is SharedDrill.Preset -> {
                        savedName = store.importDrillPreset(drill.name, drill.config)
                        useSaved = { onUsePreset(drill.config) }
                    }
                }
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarning("ImportDrill", "Unable to save the drill: $e")
                error = "The drill couldn't be saved. Try again."
            } finally {
                saving = false
            }
        }
    }

    SharePage("Import drill", onBack) {
        val saved = savedName
        when {
            saved != null -> {
                Message("Saved “$saved”. You'll find it in Footwork, under ${if (drill is SharedDrill.Preset) "Saved drill presets" else "Drill patterns"}.")
                useSaved?.let { use -> Button(onClick = use, modifier = Modifier.fillMaxWidth()) { Text("Use it now") } }
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            }
            drill != null -> {
                Text("Check this drill before you save it.", style = MaterialTheme.typography.bodyLarge)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { SharedDrillSummary(drill) }
                }
                val taken = when (drill) {
                    is SharedDrill.Pattern -> (patterns + BuiltInPatterns.ALL).map { it.name }
                    is SharedDrill.Preset -> presets.map { it.name }
                }
                val finalName = PatternRules.uniqueName(drill.name, taken)
                if (finalName != drill.name) {
                    Text(
                        "You already have a drill called “${drill.name}”, so this one will be saved as “$finalName”.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                error?.let { Message(it, isError = true) }
                Button(onClick = { save(drill) }, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Save drill") }
                TextButton(onClick = { code = null; error = null }, enabled = !saving) { Text("Cancel") }
            }
            else -> {
                offered?.let { offer ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Message("You've copied a drill code: “${offer.drill.name}”.")
                            Button(onClick = { code = offer.code; error = null }) { Text("Preview it") }
                        }
                    }
                }
                Text(
                    "Paste the message you were sent, or just the code that starts with ${DrillShareCode.PREFIX}",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(DrillShareCode.MAX_INPUT + 1); error = null },
                    label = { Text("Drill code") },
                    minLines = 2,
                    maxLines = 6,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Message(it, isError = true) }
                Button(onClick = { check(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Preview drill") }
                if (QrScanner.supported) {
                    OutlinedButton(
                        onClick = {
                            error = null
                            QrScanner.scan { result ->
                                when (result) {
                                    is ScanResult.Text -> check(result.value)
                                    ScanResult.Cancelled -> Unit
                                    is ScanResult.Failed -> error = result.message
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Scan QR code") }
                }
            }
        }
    }
}
