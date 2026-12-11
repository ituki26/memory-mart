package jp.ac.memorymart.ui.market.post

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.memorymart.MemoryApi
import com.example.memorymart.MemoryApiException
import java.io.IOException
import jp.ac.memorymart.R
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PackageMotif
import jp.ac.memorymart.data.photo.PhotoStore
import jp.ac.memorymart.data.repository.PostRepository
import jp.ac.memorymart.domain.DraftField
import jp.ac.memorymart.domain.PostDraft
import jp.ac.memorymart.domain.PostPhotoTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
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
        if (!posts.addPost(post, record)) return null
        finished = true
        sendToMemoryApi(record)
        return post
    }

    /**
     * Sends the new memory to the server with [MemoryApi.listCategories] and [MemoryApi.createMemory].
     * Runs outside viewModelScope, because this screen closes right after 出品.
     * Logcat shows the step and status only, never the memory text.
     */
    private fun sendToMemoryApi(record: UserMemory) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val categories = MemoryApi.listCategories()
                val shelfName = ShelfNames.getValue(record.category)
                val categoryId = (categories.firstOrNull { it.name.contains(shelfName) }
                    ?: categories.getOrNull(record.category.ordinal)
                    ?: categories.firstOrNull())?.categoryId
                if (categoryId == null) {
                    Log.w(API_LOG_TAG, "createMemory skipped: listCategories returned no categories")
                    return@launch
                }
                MemoryApi.createMemory(
                    title = record.title,
                    content = listOfNotNull(record.summary, record.background).joinToString("\n\n"),
                    categoryId = categoryId,
                    emotionContext = record.feeling.orEmpty(),
                    recordedYear = record.recordedYear,
                    visibility = "public",
                )
                Log.i(API_LOG_TAG, "createMemory OK")
            } catch (error: MemoryApiException) {
                Log.w(API_LOG_TAG, "createMemory failed: HTTP ${error.statusCode}")
            } catch (error: Exception) {
                Log.w(API_LOG_TAG, "createMemory failed: ${error::class.java.simpleName}")
            }
        }
    }

    fun discard() {
        if (finished) return
        finished = true
        draft.value.photos.forEach { it.localFile?.delete() }
        draft.value.thumbnail?.localFile?.delete()
        savedState.remove<String>(PENDING_TARGET)
        savedState.remove<Uri>(PENDING_CAPTURE)?.let(photoStore::deleteCapture)
    }

    override fun onCleared() = discard()

    private companion object {
        const val API_LOG_TAG = "MemoryApi"
        val ShelfNames = mapOf(
            MemoryCategory.DRINK to "飲み物",
            MemoryCategory.SNACK to "スナック",
            MemoryCategory.CAN to "缶詰",
            MemoryCategory.DELIVERY to "お届け",
        )
        const val PENDING_CAPTURE = "marketPendingCapture"
        const val PENDING_TARGET = "marketPendingPhotoTarget"
    }
}
