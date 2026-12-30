package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The clip list, and the recording, upload and edits in progress. */
class PracticeClipsViewModel : ViewModel() {
    var clips by mutableStateOf<List<PracticeClip>>(emptyList())
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set

    init {
        refresh()
    }

    fun clip(id: String): PracticeClip? = clips.firstOrNull { it.id == id }

    fun refresh() = viewModelScope.launch {
        clips = runCatching { PracticeClipStore.list() }.getOrElse {
            message = "Couldn't load your clips."
            emptyList()
        }
        loaded = true
    }

    fun onRecordingStarted() {
        busy = true
        message = null
    }

    fun onCaptureResult(result: ClipCaptureResult) {
        busy = false
        message = when (result) {
            is ClipCaptureResult.Saved -> "Saved “${result.clip.title}” securely."
            ClipCaptureResult.Cancelled -> "Recording cancelled."
            is ClipCaptureResult.Failed -> result.message
        }
        refresh()
    }

    /** True while a picked video is being encrypted into the app; drives the "Saving…" state. */
    var uploading by mutableStateOf(false)
        private set

    /** Runs a picked-video import. In viewModelScope so leaving the screen doesn't abandon it half-way. */
    fun importUpload(import: suspend () -> PracticeClip) {
        if (busy) return
        busy = true
        uploading = true
        message = null
        viewModelScope.launch {
            try {
                message = "Imported “${import().title}” securely."
            } catch (e: CancellationException) {
                throw e
            } catch (e: ClipImportException) {
                message = e.message
            } catch (e: Exception) {
                message = "Couldn't import the video securely: ${e.message ?: "unknown error"}"
            } finally {
                busy = false
                uploading = false
            }
            refresh()
        }
    }

    fun save(id: String, title: String, tag: String) = viewModelScope.launch {
        val existing = clip(id) ?: return@launch
        val updated = existing.copy(
            title = PracticeClipRules.cleanTitle(title, existing.title),
            tag = PracticeClipRules.cleanTag(tag)
        )
        runCatching { PracticeClipStore.update(updated) }
            .onFailure { message = "Couldn't save changes." }
        refresh()
    }

    /** Why the last drawing or note wasn't saved; shown on the clip itself. */
    var reviewMessage by mutableStateOf<String?>(null)
        private set

    /** Saves drawings and notes as they change. The store writes them in the order they were made. */
    fun saveReview(id: String, review: ClipReview) {
        // Kept up to date here, so reopening the clip (or coming back from a comparison) shows them.
        clips = PracticeClipRules.applyReview(clips, id, review)
        viewModelScope.launch {
            reviewMessage = runCatching { PracticeClipStore.saveReview(id, review) }
                .fold(onSuccess = { null }, onFailure = { "Couldn't save your drawings and notes. ${it.message.orEmpty()}".trim() })
        }
    }

    fun delete(id: String, onDeleted: () -> Unit) = viewModelScope.launch {
        runCatching { PracticeClipStore.delete(id) }
            .onSuccess {
                message = "Clip deleted."
                onDeleted()
            }
            .onFailure { message = "Couldn't delete the clip." }
        refresh()
    }

    fun dismissMessage() {
        message = null
    }
}
