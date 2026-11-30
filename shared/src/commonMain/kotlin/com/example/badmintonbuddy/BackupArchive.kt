package com.example.badmintonbuddy

import dev.whyoleg.cryptography.algorithms.AES
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** Supplies decrypted form-video bytes while a backup is written. */
interface BackupClipSource {
    /** Exact size of the clip's video in bytes. */
    fun plainSize(id: String): Long
    /** Writes exactly [plainSize] bytes of video to [out], a chunk at a time. */
    fun copyTo(id: String, out: BackupOutput)
}

/** Receives form-video bytes while a backup is read (Android: re-encrypts them into a staging folder). */
interface BackupClipSink {
    /** Consumes exactly [size] bytes from [input]. Throwing aborts the restore. */
    fun store(clip: BackupClip, size: Long, input: BackupInput)
}

/** Reading and writing the decrypted ZIP inside a `.bbbackup` file. */
object BackupArchive {
    private const val MAX_JSON_BYTES = 64 * 1024 * 1024

    /**
     * Writes a complete encrypted backup to [output] (which is closed at the end). [clips] are only
     * written when [clipSource] is given. [onStep] receives a short description of each stage.
     */
    fun write(
        output: BackupOutput,
        header: BackupCrypto.Header,
        key: AES.GCM.Key,
        manifest: BackupManifest,
        settings: BackupSettings,
        data: BackupData,
        clips: List<BackupClip>,
        clipSource: BackupClipSource?,
        onStep: (String) -> Unit = {}
    ) {
        val json = BackupFormat.json
        val entries = buildList {
            add(BackupFormat.MANIFEST to json.encodeToString(BackupManifest.serializer(), manifest).encodeToByteArray())
            add(BackupFormat.SETTINGS to json.encodeToString(BackupSettings.serializer(), settings).encodeToByteArray())
            add(BackupFormat.DATA to json.encodeToString(BackupData.serializer(), data).encodeToByteArray())
            if (clipSource != null) {
                add(BackupFormat.CLIP_INDEX to json.encodeToString(ListSerializer(BackupClip.serializer()), clips).encodeToByteArray())
            }
        }
        writeEntries(output, header, key, entries, if (clipSource != null) clips else emptyList(), clipSource, onStep)
    }

    /** Lower-level writer, also used by tests to build backups with hand-written JSON. */
    internal fun writeEntries(
        output: BackupOutput,
        header: BackupCrypto.Header,
        key: AES.GCM.Key,
        entries: List<Pair<String, ByteArray>>,
        clips: List<BackupClip>,
        clipSource: BackupClipSource?,
        onStep: (String) -> Unit = {}
    ) {
        val encrypted = EncryptingBackupOutput(output, header, key)
        val zip = ZipWriter(encrypted)
        onStep("Saving history and settings")
        entries.forEach { (name, bytes) -> zip.putEntry(name, bytes) }
        if (clipSource != null) {
            clips.forEachIndexed { i, clip ->
                onStep("Adding form videos (${i + 1} of ${clips.size})")
                val entry = zip.beginEntry(BackupFormat.clipEntryName(clip.id), clipSource.plainSize(clip.id))
                clipSource.copyTo(clip.id, entry)
                entry.finish()
            }
        }
        onStep("Finishing")
        zip.finish()
        encrypted.close()
    }

    /** Reads the plain header and derives the key; a newer container is refused before any password work. */
    fun openBlocking(raw: BackupInput, password: String): Pair<BackupCrypto.Header, AES.GCM.Key> {
        val header = BackupCrypto.Header.read(raw)
        return header to BackupCrypto.deriveKeyBlocking(password, header)
    }

    /**
     * Decrypts, authenticates and parses the whole backup, streaming each video to [clipSink] (or
     * just verifying it when null). Returns only after every chunk, including the last, has been
     * verified; otherwise throws [BackupException]. Nothing in the app is changed here.
     */
    fun read(
        raw: BackupInput,
        header: BackupCrypto.Header,
        key: AES.GCM.Key,
        clipSink: BackupClipSink?,
        onStep: (String) -> Unit = {}
    ): BackupContents {
        val decrypted = DecryptingBackupInput(raw, header, key)
        val zip = ZipReader(decrypted)
        val first = zip.nextEntry() ?: throw damaged()
        if (first.name != BackupFormat.MANIFEST) throw damaged()
        val manifest = parse(first.readBytes(MAX_JSON_BYTES), BackupManifest.serializer())
        if (manifest.formatVersion > BackupFormat.FORMAT_VERSION) throw BackupException(BackupMessages.NEWER_FORMAT)
        if (manifest.formatVersion < 1) throw damaged()

        var settings = BackupSettings()
        var data: BackupData? = null
        var index: Map<String, BackupClip>? = null
        val restoredClips = mutableListOf<BackupClip>()
        onStep("Checking history and settings")
        while (true) {
            val entry = zip.nextEntry() ?: break
            val name = entry.name
            when {
                name == BackupFormat.SETTINGS -> settings = parse(entry.readBytes(MAX_JSON_BYTES), BackupSettings.serializer())
                name == BackupFormat.DATA -> data = parse(entry.readBytes(MAX_JSON_BYTES), BackupData.serializer())
                name == BackupFormat.CLIP_INDEX -> {
                    val list = parse(entry.readBytes(MAX_JSON_BYTES), ListSerializer(BackupClip.serializer()))
                    if (list.any { !BackupFormat.isValidClipId(it.id) } || list.distinctBy { it.id }.size != list.size) throw damaged()
                    index = list.associateBy { it.id }
                }
                name.startsWith(BackupFormat.CLIP_PREFIX) && name.endsWith(BackupFormat.CLIP_SUFFIX) -> {
                    val id = name.removePrefix(BackupFormat.CLIP_PREFIX).removeSuffix(BackupFormat.CLIP_SUFFIX)
                    val clip = index?.get(id) ?: throw damaged()
                    if (restoredClips.any { it.id == id }) throw damaged()
                    onStep("Checking form videos (${restoredClips.size + 1} of ${index?.size ?: 0})")
                    clipSink?.store(clip, entry.size, entry)
                    restoredClips += clip.copy(sizeBytes = entry.size)
                }
                // Unknown entries from a compatible writer are skipped (but still authenticated).
                else -> Unit
            }
        }
        decrypted.drain()
        if (data == null) throw damaged()
        if (manifest.includesVideos && restoredClips.size != (index?.size ?: 0)) throw damaged()
        val ordered = index?.values?.mapNotNull { c -> restoredClips.firstOrNull { it.id == c.id } }.orEmpty()
        return BackupContents(manifest, settings, data, ordered)
    }

    private fun <T> parse(bytes: ByteArray, serializer: KSerializer<T>): T = try {
        BackupFormat.json.decodeFromString(serializer, bytes.decodeToString())
    } catch (e: Exception) {
        throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED, e)
    }

    private fun damaged() = BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
}
