package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val PRACTICE_CLIPS_DESTINATION = "My Form Videos"
const val PRACTICE_CLIP_DESTINATION_PREFIX = "practice-clip:"

fun practiceClipDestination(id: String) = PRACTICE_CLIP_DESTINATION_PREFIX + id

/**
 * Where system Back goes from [destination]: clip playback → clip list, a training session → Training
 * History, an equipment guide → the Equipment screen, About → Settings, everything else → the current
 * tab root.
 */
fun backDestinationFor(destination: String?): String? = when {
    destination?.startsWith(PRACTICE_CLIP_DESTINATION_PREFIX) == true -> PRACTICE_CLIPS_DESTINATION
    destination?.startsWith(TRAINING_SESSION_DESTINATION_PREFIX) == true -> TRAINING_HISTORY_DESTINATION
    destination?.startsWith(MATCH_DESTINATION_PREFIX) == true -> MATCH_HISTORY_DESTINATION
    destination in equipmentSections -> EQUIPMENT_DESTINATION
    destination == ABOUT_DESTINATION -> SETTINGS_DESTINATION
    else -> null
}

/**
 * Metadata for one practice clip, kept in the encrypted clip index.
 *
 * Index entries written by older builds also carry the account that recorded them; that field is
 * ignored when reading, so every clip on the device is visible.
 */
@Serializable
data class PracticeClip(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val tag: String = "",
    val sizeBytes: Long = 0,
    /** Entries written before uploads existed have no source and were all recorded in-app. */
    val source: ClipSource = ClipSource.RECORDED,
    /** Drawings and notes, read and written by [ClipReviewCodec]; null when there are none. */
    val review: JsonElement? = null
)

/** How a clip got into the app; shown in the clip list subtitle. */
@Serializable
enum class ClipSource(val label: String) {
    RECORDED("Recorded"),
    UPLOADED("Uploaded")
}

/** A clip import that failed for a reason the user should see; [message] is shown as-is. */
class ClipImportException(override val message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Encrypted, app-private storage for self-recorded practice clips.
 * Android: Keystore-backed chunked AES-GCM files in Context.filesDir. iOS: unsupported stub.
 */
expect object PracticeClipStore {
    val isSupported: Boolean
    suspend fun list(): List<PracticeClip>
    suspend fun update(clip: PracticeClip)
    /** Replaces the clip's drawings and notes in the encrypted index. Throws if they couldn't be saved. */
    suspend fun saveReview(id: String, review: ClipReview)
    /** Removes both the encrypted video file and its metadata entry. */
    suspend fun delete(id: String)
    /** Removes every clip and the index; used by "Reset all app data". */
    suspend fun deleteAll()
    /** Local date/time label for a clip timestamp. */
    fun formatDate(millis: Long): String
}

sealed interface ClipCaptureResult {
    data class Saved(val clip: PracticeClip) : ClipCaptureResult
    data object Cancelled : ClipCaptureResult
    data class Failed(val message: String) : ClipCaptureResult
}

class ClipRecorder(
    /** Null when recording is possible; otherwise a user-facing reason it is not. */
    val unavailableReason: String?,
    val launch: () -> Unit
)

/** Remembers a launcher that records a clip with the system camera and imports it encrypted. */
@Composable
expect fun rememberClipRecorder(onResult: (ClipCaptureResult) -> Unit): ClipRecorder

/**
 * Remembers a launcher that lets the user pick an existing video (Android: the system Photo Picker, no
 * storage permission). When a video is chosen, [onPicked] receives a suspend import job that encrypts it
 * into private storage and throws [ClipImportException] with a user-facing message on failure.
 * Cancelling the picker calls nothing.
 */
@Composable
expect fun rememberClipUploader(onPicked: (suspend () -> PracticeClip) -> Unit): ClipRecorder

/** Platform-agnostic clip rules (naming, ordering, encrypted chunk layout). */
object PracticeClipRules {
    const val MAX_TITLE_LENGTH = 60
    const val MAX_TAG_LENGTH = 30
    val suggestedTags = listOf("Smash", "Clear", "Drop", "Net shot", "Serve", "Footwork", "Defence")

    fun cleanTitle(input: String, fallback: String): String =
        input.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE_LENGTH).ifBlank { fallback }

    fun cleanTag(input: String): String = input.trim().replace(Regex("\\s+"), " ").take(MAX_TAG_LENGTH)

    fun defaultTitle(existingCount: Int): String = "Practice clip ${existingCount + 1}"

    /** Largest video that can be uploaded. */
    const val MAX_UPLOAD_BYTES = 500L * 1024 * 1024

    /** Free space kept spare after an import so the device (and the clip index) never fills up. */
    const val STORAGE_MARGIN_BYTES = 20L * 1024 * 1024

    const val EMPTY_VIDEO_MESSAGE = "That video is empty (0 bytes), so it wasn't imported."
    const val UNREADABLE_VIDEO_MESSAGE = "That video couldn't be read. Try another video, or download it to your phone first."
    const val NO_STORAGE_MESSAGE = "Not enough free storage to import this video. Free up some space and try again."

    /** "IMG_2041.mp4" → "IMG_2041"; any path and the last extension are dropped. */
    fun titleFromFileName(fileName: String?, fallback: String): String {
        val base = fileName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
        val dot = base.lastIndexOf('.')
        return cleanTitle(if (dot > 0) base.substring(0, dot) else base, fallback)
    }

    fun tooLargeMessage(sizeBytes: Long?): String =
        (sizeBytes?.let { "That video is ${formatSize(it)}. " } ?: "That video is too large. ") +
            "Videos over ${formatSize(MAX_UPLOAD_BYTES)} can't be imported."

    /**
     * Why an upload of [sizeBytes] (null when the provider doesn't report one) can't go ahead with
     * [freeBytes] of app storage, or null when it can. Unknown sizes are still capped while copying.
     */
    fun uploadProblem(sizeBytes: Long?, freeBytes: Long): String? = when {
        sizeBytes == 0L -> EMPTY_VIDEO_MESSAGE
        sizeBytes != null && sizeBytes > MAX_UPLOAD_BYTES -> tooLargeMessage(sizeBytes)
        freeBytes < ClipChunkLayout.encryptedLength(sizeBytes ?: 0L) + STORAGE_MARGIN_BYTES -> NO_STORAGE_MESSAGE
        else -> null
    }

    fun sorted(clips: List<PracticeClip>): List<PracticeClip> =
        clips.sortedByDescending { it.createdAtMillis }

    /**
     * Applies an edit to the matching clip. Only its title and tag change: the stored size and
     * timestamp can't be rewritten by the caller.
     */
    fun applyEdit(clips: List<PracticeClip>, edit: PracticeClip): List<PracticeClip> =
        clips.map { if (it.id == edit.id) it.copy(title = edit.title, tag = edit.tag) else it }

    /** Replaces one clip's drawings and notes; nothing else about it changes. */
    fun applyReview(clips: List<PracticeClip>, id: String, review: ClipReview): List<PracticeClip> =
        clips.map { if (it.id == id) it.copy(review = ClipReviewCodec.encode(review)) else it }

    /** Decodes the clip index JSON, including entries from older builds that recorded an owner. */
    fun decodeIndex(text: String): List<PracticeClip> =
        runCatching { indexJson.decodeFromString(indexSerializer, text) }.getOrDefault(emptyList())

    fun encodeIndex(clips: List<PracticeClip>): String = indexJson.encodeToString(indexSerializer, clips)

    private val indexJson = Json { ignoreUnknownKeys = true }
    private val indexSerializer = ListSerializer(PracticeClip.serializer())

    /** UTC "d Mon yyyy" fallback for platforms without a local date formatter. */
    fun formatUtcDate(millis: Long): String {
        // Civil-from-days (Howard Hinnant), valid for all positive epoch days used here.
        val z = millis.floorDiv(86_400_000L) + 719_468
        val era = z.floorDiv(146_097)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = doy - (153 * mp + 2) / 5 + 1
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yoe + era * 400 + if (month <= 2) 1 else 0
        val names = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        return "$day ${names[(month - 1).toInt()]} $year"
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_048_576 -> "${(bytes * 10 / 1_048_576) / 10.0} MB"
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}

/**
 * Encrypted file layout: [header][chunk 0]...[chunk n], each chunk = IV(12) + ciphertext + tag(16).
 * Chunks are independently encrypted so playback can seek without decrypting the whole file.
 *
 * v1 header = MAGIC(4); chunks use the Keystore key directly (secure but slow on hardware-backed keystores).
 * v2 header = MAGIC(4) + wrapped per-clip key(60); chunks use a random software AES-256 key that is itself
 * encrypted by the Keystore key (envelope encryption), so bulk decryption runs at software AES speed.
 */
object ClipChunkLayout {
    const val MAGIC_SIZE = 4
    const val PLAIN_CHUNK = 256 * 1024
    const val IV_SIZE = 12
    const val TAG_SIZE = 16
    const val OVERHEAD = IV_SIZE + TAG_SIZE
    const val CIPHER_CHUNK = PLAIN_CHUNK + OVERHEAD
    const val DATA_KEY_SIZE = 32
    const val WRAPPED_KEY_SIZE = IV_SIZE + DATA_KEY_SIZE + TAG_SIZE
    const val V2_HEADER_SIZE = MAGIC_SIZE + WRAPPED_KEY_SIZE

    fun plainLength(encryptedLength: Long, headerSize: Int = MAGIC_SIZE): Long {
        val body = encryptedLength - headerSize
        if (body <= 0) return 0
        val full = body / CIPHER_CHUNK
        val rest = body % CIPHER_CHUNK
        return full * PLAIN_CHUNK + (rest - OVERHEAD).coerceAtLeast(0)
    }

    fun chunkCount(encryptedLength: Long, headerSize: Int = MAGIC_SIZE): Long {
        val body = encryptedLength - headerSize
        return if (body <= 0) 0 else (body + CIPHER_CHUNK - 1) / CIPHER_CHUNK
    }

    /** Size on disk of a v2 clip holding [plainLength] bytes of video. */
    fun encryptedLength(plainLength: Long): Long {
        val plain = plainLength.coerceAtLeast(0)
        return V2_HEADER_SIZE + (plain + PLAIN_CHUNK - 1) / PLAIN_CHUNK * OVERHEAD + plain
    }

    fun chunkIndexFor(plainPosition: Long): Long = plainPosition / PLAIN_CHUNK

    fun chunkOffset(index: Long, headerSize: Int = MAGIC_SIZE): Long = headerSize + index * CIPHER_CHUNK

    /** Additional authenticated data binds each chunk to its position and marks the final chunk (stops truncation/reordering). */
    fun aad(index: Long, isLast: Boolean): ByteArray =
        ByteArray(9).also { bytes ->
            for (i in 0 until 8) bytes[i] = (index ushr (56 - 8 * i)).toByte()
            bytes[8] = if (isLast) 1 else 0
        }
}
