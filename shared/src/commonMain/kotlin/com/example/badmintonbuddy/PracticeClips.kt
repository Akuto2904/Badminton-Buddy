package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.serialization.Serializable

const val PRACTICE_CLIPS_DESTINATION = "My Form Videos"
const val PRACTICE_CLIP_DESTINATION_PREFIX = "practice-clip:"

fun practiceClipDestination(id: String) = PRACTICE_CLIP_DESTINATION_PREFIX + id

/**
 * Where system Back goes from [destination]: clip playback → clip list, a training session → Training
 * History, an equipment guide → the Equipment screen, everything else → the current tab root.
 */
fun backDestinationFor(destination: String?): String? = when {
    destination?.startsWith(PRACTICE_CLIP_DESTINATION_PREFIX) == true -> PRACTICE_CLIPS_DESTINATION
    destination?.startsWith(TRAINING_SESSION_DESTINATION_PREFIX) == true -> TRAINING_HISTORY_DESTINATION
    destination?.startsWith(MATCH_DESTINATION_PREFIX) == true -> MATCH_HISTORY_DESTINATION
    destination in equipmentSections -> EQUIPMENT_DESTINATION
    else -> null
}

/**
 * Metadata for one practice clip, kept in the encrypted clip index.
 *
 * @property ownerEmail Account that recorded the clip; "" = recorded before clips were per-account.
 */
@Serializable
data class PracticeClip(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val tag: String = "",
    val sizeBytes: Long = 0,
    val ownerEmail: String = ""
)

/**
 * Encrypted, app-private storage for self-recorded practice clips.
 * Android: Keystore-backed chunked AES-GCM files in Context.filesDir. iOS: unsupported stub.
 *
 * Clips are per account: every call acts only on the signed-in account's clips (see
 * [PracticeClipOwnership]); while signed out, nothing is listed, changed or played.
 */
expect object PracticeClipStore {
    val isSupported: Boolean
    suspend fun list(): List<PracticeClip>
    suspend fun update(clip: PracticeClip)
    /** Removes both the encrypted video file and its metadata entry. */
    suspend fun delete(id: String)
    /** Removes every clip [ownerEmail] recorded; used when that account is deleted. */
    suspend fun deleteAllFor(ownerEmail: String)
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

/** Plays an encrypted clip, decrypting on the fly in memory. */
@Composable
expect fun EncryptedClipPlayer(clipId: String, modifier: Modifier = Modifier)

/**
 * Pure per-account rules for the clip index, shared by every platform store.
 * Clips recorded before clips were per-account belong to the device's original account.
 */
object PracticeClipOwnership {
    /** Assigns unowned (pre-per-account) clips to [owner] when it is the device's original account. */
    fun claimLegacy(clips: List<PracticeClip>, owner: String, legacyOwner: String?): List<PracticeClip> =
        if (owner != legacyOwner) clips
        else clips.map { if (it.ownerEmail.isEmpty()) it.copy(ownerEmail = owner) else it }

    /** The clips [owner] may see; nothing while signed out. */
    fun visibleTo(clips: List<PracticeClip>, owner: String?): List<PracticeClip> =
        if (owner == null) emptyList() else clips.filter { it.ownerEmail == owner }

    fun canAccess(clips: List<PracticeClip>, id: String, owner: String?): Boolean =
        visibleTo(clips, owner).any { it.id == id }

    /**
     * Applies an edit from [owner]. Only that account's own clip changes, and only its title and
     * tag: the stored owner, size and timestamp can't be rewritten by the caller.
     */
    fun applyUpdate(clips: List<PracticeClip>, edit: PracticeClip, owner: String?): List<PracticeClip> =
        clips.map {
            if (owner != null && it.id == edit.id && it.ownerEmail == owner) it.copy(title = edit.title, tag = edit.tag)
            else it
        }

    /** Ids of [owner]'s clips, e.g. to erase them when the account is deleted. */
    fun idsOwnedBy(clips: List<PracticeClip>, owner: String): List<String> =
        clips.filter { it.ownerEmail == owner }.map { it.id }
}

/** Platform-agnostic clip rules (naming, ordering, encrypted chunk layout). */
object PracticeClipRules {
    const val MAX_TITLE_LENGTH = 60
    const val MAX_TAG_LENGTH = 30
    val suggestedTags = listOf("Smash", "Clear", "Drop", "Net shot", "Serve", "Footwork", "Defence")

    fun cleanTitle(input: String, fallback: String): String =
        input.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE_LENGTH).ifBlank { fallback }

    fun cleanTag(input: String): String = input.trim().replace(Regex("\\s+"), " ").take(MAX_TAG_LENGTH)

    fun defaultTitle(existingCount: Int): String = "Practice clip ${existingCount + 1}"

    fun sorted(clips: List<PracticeClip>): List<PracticeClip> =
        clips.sortedByDescending { it.createdAtMillis }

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

    fun chunkIndexFor(plainPosition: Long): Long = plainPosition / PLAIN_CHUNK

    fun chunkOffset(index: Long, headerSize: Int = MAGIC_SIZE): Long = headerSize + index * CIPHER_CHUNK

    /** Additional authenticated data binds each chunk to its position and marks the final chunk (stops truncation/reordering). */
    fun aad(index: Long, isLast: Boolean): ByteArray =
        ByteArray(9).also { bytes ->
            for (i in 0 until 8) bytes[i] = (index ushr (56 - 8 * i)).toByte()
            bytes[8] = if (isLast) 1 else 0
        }
}
