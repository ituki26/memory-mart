package jp.ac.memorymart.data.repository

import android.util.Log
import com.example.memorymart.MemoryApi
import com.example.memorymart.MemoryApiException
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import jp.ac.memorymart.data.api.ApiCategoryMap
import jp.ac.memorymart.data.api.ApiMemoryMapper
import jp.ac.memorymart.data.api.ApiPostIds
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PostAudio
import jp.ac.memorymart.data.model.Seller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.example.memorymart.Memory as ApiMemory

/**
 * The market, with the server's memories from MemoryApi on top of the in-memory samples.
 *
 * | Action            | MemoryApi                                                         |
 * |-------------------|-------------------------------------------------------------------|
 * | Feed, refresh     | listMemories, listCategories, getDownloadLinks                    |
 * | 出品 (photo+audio) | saveMemory (createMemory → requestUploadUrls → upload → verify)   |
 * | 出品 (otherwise)   | createMemory                                                      |
 * | 削除               | deleteMemory                                                      |
 * | さがす             | searchMemories                                                    |
 *
 * MemoryApi signs in anonymously when nobody is logged in. Likes and comments stay in memory
 * (the API has no endpoints for them). Logcat (tag MemoryApi) shows each step and the HTTP
 * status only: never the memory text or tokens.
 */
internal class ApiPostRepository(
    private val local: InMemoryPostRepository,
    private val mediaCacheDir: File,
    private val communitySeller: Seller,
    private val enabled: () -> Boolean,
) : PostRepository by local {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Mutex()
    private var categories: ApiCategoryMap? = null
    private val downloads = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Local post id -> server memoryId, for memories posted from this app in this session. */
    private val uploaded = ConcurrentHashMap<String, String>()

    override fun addPost(post: MarketPost, record: UserMemory): Boolean = addPostWithAudio(post, record, null)

    override fun addPost(post: MarketPost, record: UserMemory, thumbnail: MemoryPhoto?): Boolean =
        addPostWithAudio(post.copy(thumbnail = thumbnail), record, null)

    override fun addPostWithAudio(post: MarketPost, record: UserMemory, audio: PostAudio?): Boolean {
        val shown = if (audio == null) post else post.copy(
            memory = post.memory.copy(audioCaption = "", audioUri = audio.file.path),
        )
        if (!local.addPost(shown, record)) return false
        if (enabled()) {
            scope.launch { upload(post, record, audio) }
        } else {
            Log.w(TAG, "出品: not sent, Firebase is not set up (app/google-services.json missing)")
        }
        return true
    }

    override suspend fun deletePost(id: String): Boolean {
        val memoryId = uploaded[id] ?: ApiPostIds.memoryIdOf(id)
        if (memoryId != null && enabled()) {
            val post = local.getPost(id) ?: return false
            if (post.seller.id != local.currentSeller.id) return false
            try {
                MemoryApi.deleteMemory(memoryId)
                Log.i(TAG, "deleteMemory: OK")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "deleteMemory: failed (${error.describe()})")
                return false
            }
            uploaded.remove(id)
        }
        val audio = local.getPost(id)?.memory?.audioUri
        return local.deletePost(id).also { deleted ->
            if (deleted) audio?.let { File(it).delete() }
        }
    }

    override suspend fun refresh() {
        if (!enabled()) return local.refresh()
        val started = System.currentTimeMillis()
        sync()
        // Keep the pull-to-refresh indicator visible for a moment, as before.
        val elapsed = System.currentTimeMillis() - started
        if (elapsed < MIN_REFRESH_MILLIS) delay(MIN_REFRESH_MILLIS - elapsed)
    }

    /** Loads the server's memories into the feed. Failures leave the feed as it is. */
    suspend fun sync() {
        if (!enabled()) {
            Log.w(TAG, "listMemories: skipped, Firebase is not set up (app/google-services.json missing)")
            return
        }
        syncLock.withLock {
            try {
                val memories = MemoryApi.listMemories()
                Log.i(TAG, "listMemories: OK, ${memories.size} memories")
                local.replaceRemotePosts(toPosts(memories)) { ApiPostIds.memoryIdOf(it) != null }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "listMemories: failed (${error.describe()})")
            }
        }
    }

    override suspend fun searchServer(query: String, category: MemoryCategory?): Set<String>? {
        if (!enabled() || query.isBlank()) return null
        return try {
            val categoryId = category?.let { categoryMap().idOf(it) }
            val memories = MemoryApi.searchMemories(query.trim(), categoryId)
            Log.i(TAG, "searchMemories: OK, ${memories.size} memories")
            val known = local.feed.value.posts.map { it.id }.toSet()
            val mine = uploaded.values.toSet()
            val results = memories.filterNot { it.memoryId in mine }
            // Results that the feed has not loaded yet are added, so they can be opened.
            val missing = results.filterNot { ApiPostIds.of(it.memoryId) in known }
            if (missing.isNotEmpty()) local.addRemotePosts(toPosts(missing))
            val localIds = uploaded.filterValues { id -> memories.any { it.memoryId == id } }.keys
            results.map { ApiPostIds.of(it.memoryId) }.toSet() + localIds
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "searchMemories: failed (${error.describe()})")
            null
        }
    }

    private suspend fun toPosts(memories: List<ApiMemory>): List<Pair<MarketPost, UserMemory>> {
        val map = categoryMap()
        val mine = uploaded.values.toSet()
        val now = System.currentTimeMillis()
        return memories.filterNot { it.memoryId in mine }.map { memory ->
            val (photo, audio) = cachedMedia(memory)
            ApiMemoryMapper.toPost(memory, map, local.currentSeller, communitySeller, photo, audio, now)
        }
    }

    override fun isServerPost(id: String) = ApiPostIds.memoryIdOf(id) != null || id in uploaded

    private suspend fun categoryMap(): ApiCategoryMap =
        categories ?: MemoryApi.listCategories().let { list ->
            Log.i(TAG, "listCategories: OK, ${list.size} categories")
            ApiCategoryMap(list).also { if (list.isNotEmpty()) categories = it }
        }

    /** Photo and audio files for one memory, downloaded once through getDownloadLinks. */
    private suspend fun cachedMedia(memory: ApiMemory): Pair<File?, File?> {
        val photo = File(mediaCacheDir, "${memory.memoryId}.jpg")
        val audio = File(mediaCacheDir, "${memory.memoryId}.audio")
        val needPhoto = memory.hasPhoto && !photo.isFile
        val needAudio = memory.hasAudio && !audio.isFile
        if (needPhoto || needAudio) {
            try {
                val links = MemoryApi.getDownloadLinks(memory.memoryId)
                if (needPhoto) links.photoUrl?.let { download(it, photo) }
                if (needAudio) links.audioUrl?.let { download(it, audio) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "getDownloadLinks: failed (${error.describe()})")
            }
        }
        return photo.takeIf { memory.hasPhoto && it.isFile } to audio.takeIf { memory.hasAudio && it.isFile }
    }

    /** The links from getDownloadLinks are plain short-lived URLs: no login token is sent. */
    private suspend fun download(url: String, dest: File) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).get().build()
            downloads.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw MemoryApiException(response.code, "download")
                val body = response.body ?: throw MemoryApiException(response.code, "download")
                dest.parentFile?.mkdirs()
                val partial = File(dest.path + ".part")
                partial.outputStream().use { out -> body.byteStream().copyTo(out) }
                if (!partial.renameTo(dest)) {
                    partial.delete()
                }
            }
        }
    }

    private suspend fun upload(post: MarketPost, record: UserMemory, audio: PostAudio?) {
        try {
            val categoryId = categoryMap().idOf(record.category)
            if (categoryId == null) {
                Log.w(TAG, "出品: not sent, listCategories returned no categories")
                return
            }
            val content = listOfNotNull(record.summary, record.background).joinToString("\n\n")
            val photo = (listOfNotNull(post.thumbnail) + post.memory.photos)
                .firstNotNullOfOrNull { it.localFile?.takeIf(File::isFile) }
            val audioFile = audio?.file?.takeIf(File::isFile)
            val audioType = audio?.contentType ?: "audio/mpeg"
            val memoryId = if (photo != null && audioFile != null) {
                MemoryApi.saveMemory(
                    title = record.title,
                    content = content,
                    categoryId = categoryId,
                    photo = photo,
                    audio = audioFile,
                    emotionContext = record.feeling.orEmpty(),
                    recordedYear = record.recordedYear,
                    visibility = "public",
                    photoContentType = "image/jpeg",
                    audioContentType = audioType,
                ).also { Log.i(TAG, "saveMemory: OK (photo and audio)") }
            } else {
                MemoryApi.createMemory(
                    title = record.title,
                    content = content,
                    categoryId = categoryId,
                    emotionContext = record.feeling.orEmpty(),
                    recordedYear = record.recordedYear,
                    visibility = "public",
                ).also { Log.i(TAG, "createMemory: OK (text only; saveMemory needs a photo and audio)") }
            }
            uploaded[post.id] = memoryId
            if (local.getPost(post.id) == null) {
                // Deleted while uploading.
                runCatching { MemoryApi.deleteMemory(memoryId) }
                uploaded.remove(post.id)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The post stays in the app for this session even if the server could not take it.
            Log.w(TAG, "出品: failed (${error.describe()})")
        }
    }

    /** Status code and error type only: server messages could echo what was posted. */
    private fun Exception.describe(): String =
        if (this is MemoryApiException) "HTTP $statusCode" else this::class.java.simpleName

    private companion object {
        const val TAG = "MemoryApi"
        const val MIN_REFRESH_MILLIS = 600L
    }
}
