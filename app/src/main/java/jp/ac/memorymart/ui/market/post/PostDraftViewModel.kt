package jp.ac.memorymart.ui.market.post

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import jp.ac.memorymart.R
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PackageMotif
import jp.ac.memorymart.data.model.PostAudio
import jp.ac.memorymart.data.photo.PhotoStore
import jp.ac.memorymart.data.repository.PostRepository
import jp.ac.memorymart.domain.DraftField
import jp.ac.memorymart.domain.PostDraft
import jp.ac.memorymart.domain.PostPhotoTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class DraftNotice(val message: Int, val remaining: Int? = null)

internal class PostDraftViewModel(
    private val posts: PostRepository,
    private val photoStore: PhotoStore,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val draft = MutableStateFlow(PostDraft())
    val state = draft.asStateFlow()
    private val notices = Channel<DraftNotice>(Channel.BUFFERED)
    val messages = notices.receiveAsFlow()
    private var finished = false

    fun edit(field: DraftField, value: String) = draft.update { it.edit(field, value) }
    fun selectCategory(category: MemoryCategory) = draft.update { it.selectCategory(category) }
    fun selectMotif(motif: PackageMotif) = draft.update { it.copy(motif = motif) }
    fun setHandedOver(value: Boolean) = draft.update { it.copy(handedOver = value) }
    fun addKeyword() = draft.update { it.addKeyword() }
    fun removeKeyword(keyword: String) = draft.update { it.copy(keywords = it.keywords - keyword) }
    fun selectYear(year: Int) = draft.update { it.copy(recordedMonth = it.recordedMonth.withYear(year)) }
    fun selectMonth(month: Int) = draft.update { it.copy(recordedMonth = it.recordedMonth.withMonth(month)) }

    fun startCapture(target: PostPhotoTarget, launch: (Uri) -> Unit) {
        if (!canLaunch(target)) return
        try {
            val uri = photoStore.createCapture()
            savedState[PENDING_CAPTURE] = uri
            savedState[PENDING_TARGET] = target.name
            launch(uri)
        } catch (_: IOException) {
            photoLaunchFailed(R.string.post_camera_error)
        } catch (_: RuntimeException) {
            photoLaunchFailed(R.string.post_camera_error)
        }
    }

    fun startPicker(target: PostPhotoTarget, launch: (Int) -> Unit) {
        if (!canLaunch(target)) return
        savedState[PENDING_TARGET] = target.name
        try {
            launch(draft.value.remainingPhotos(target))
        } catch (_: RuntimeException) {
            photoLaunchFailed(R.string.post_photo_error)
        }
    }

    private fun canLaunch(target: PostPhotoTarget): Boolean =
        !finished && !draft.value.processing && draft.value.remainingPhotos(target) > 0 &&
            savedState.get<String>(PENDING_TARGET) == null && savedState.get<Uri>(PENDING_CAPTURE) == null

    private fun photoLaunchFailed(message: Int) {
        savedState.remove<String>(PENDING_TARGET)
        savedState.remove<Uri>(PENDING_CAPTURE)?.let(photoStore::deleteCapture)
        notices.trySend(DraftNotice(message))
    }

    fun onCaptureResult(success: Boolean, caption: String) {
        val uri = savedState.remove<Uri>(PENDING_CAPTURE) ?: return
        val target = takePendingTarget()
        if (success && target != null) importPhotos(target, listOf(uri), caption, capture = uri)
        else photoStore.deleteCapture(uri)
    }

    fun onPickerResult(uris: List<Uri>, caption: String) {
        val target = takePendingTarget() ?: return
        importPhotos(target, uris, caption)
    }

    private fun takePendingTarget(): PostPhotoTarget? {
        val name = savedState.remove<String>(PENDING_TARGET)
        return PostPhotoTarget.entries.firstOrNull { it.name == name }
    }

    private fun importPhotos(target: PostPhotoTarget, uris: List<Uri>, caption: String, capture: Uri? = null) {
        if (finished || draft.value.processing || uris.isEmpty()) {
            capture?.let(photoStore::deleteCapture)
            return
        }
        val remaining = draft.value.remainingPhotos(target)
        if (uris.size > remaining) notices.trySend(DraftNotice(R.string.post_photo_limit, remaining))
        if (remaining == 0) {
            capture?.let(photoStore::deleteCapture)
            return
        }
        draft.update { it.copy(processing = true) }
        viewModelScope.launch {
            val imported = mutableListOf<MemoryPhoto>()
            var accepted = false
            var replaced: MemoryPhoto? = null
            try {
                withContext(Dispatchers.IO) {
                    uris.take(remaining).forEach { uri ->
                        ensureActive()
                        try {
                            imported += photoStore.importPhoto(uri, caption)
                        } catch (_: IOException) {
                            notices.trySend(DraftNotice(R.string.post_photo_error))
                        } catch (_: RuntimeException) {
                            notices.trySend(DraftNotice(R.string.post_photo_error))
                        }
                    }
                }
                if (!finished && imported.isNotEmpty()) {
                    when (target) {
                        PostPhotoTarget.THUMBNAIL -> {
                            replaced = draft.value.thumbnail
                            draft.update { it.copy(thumbnail = imported.single()) }
                        }
                        PostPhotoTarget.OTHER_PHOTOS -> draft.update { it.copy(photos = it.photos + imported) }
                    }
                    accepted = true
                }
            } finally {
                withContext(Dispatchers.IO + NonCancellable) {
                    capture?.let(photoStore::deleteCapture)
                    replaced?.localFile?.delete()
                    if (!accepted) imported.forEach { it.localFile?.delete() }
                }
                draft.update { it.copy(processing = false) }
            }
        }
    }

    fun removePhoto(photo: MemoryPhoto) {
        if (finished || photo !in draft.value.photos) return
        draft.update { it.copy(photos = it.photos - photo) }
        photo.localFile?.delete()
    }

    fun removeThumbnail() {
        if (finished) return
        val thumbnail = draft.value.thumbnail ?: return
        draft.update { it.copy(thumbnail = null) }
        thumbnail.localFile?.delete()
    }

    fun submit(): MarketPost? {
        if (finished) return null
        val (post, record) = draft.value.toPost(posts.currentSeller) ?: return null
        if (!posts.addPostWithAudio(post, record, draft.value.audio)) return null
        finished = true
        return post
    }

    fun onAudioPicked(uri: Uri?) {
        if (uri == null || finished || draft.value.processing) return
        draft.update { it.copy(processing = true) }
        viewModelScope.launch {
            var imported: PostAudio? = null
            try {
                val audio = withContext(Dispatchers.IO) { photoStore.importAudio(uri) }
                imported = audio
                if (finished) {
                    audio.file.delete()
                } else {
                    val replaced = draft.value.audio
                    draft.update { it.copy(audio = audio) }
                    withContext(Dispatchers.IO) { replaced?.file?.delete() }
                }
            } catch (_: IOException) {
                notices.trySend(DraftNotice(R.string.post_audio_error))
            } catch (_: RuntimeException) {
                imported?.file?.delete()
                notices.trySend(DraftNotice(R.string.post_audio_error))
            } finally {
                draft.update { it.copy(processing = false) }
            }
        }
    }

    fun removeAudio() {
        if (finished) return
        val audio = draft.value.audio ?: return
        draft.update { it.copy(audio = null) }
        audio.file.delete()
    }

    fun discard() {
        if (finished) return
        finished = true
        draft.value.photos.forEach { it.localFile?.delete() }
        draft.value.thumbnail?.localFile?.delete()
        draft.value.audio?.file?.delete()
        savedState.remove<String>(PENDING_TARGET)
        savedState.remove<Uri>(PENDING_CAPTURE)?.let(photoStore::deleteCapture)
    }

    override fun onCleared() = discard()

    private companion object {
        const val PENDING_CAPTURE = "marketPendingCapture"
        const val PENDING_TARGET = "marketPendingPhotoTarget"
    }
}
