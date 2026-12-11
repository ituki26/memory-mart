package jp.ac.memorymart.data.repository

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import jp.ac.memorymart.data.api.ApiCategoryMap
import jp.ac.memorymart.data.api.ApiMemoryMapper
import jp.ac.memorymart.data.api.ApiPostIds
import jp.ac.memorymart.data.api.MemoryApi
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.Seller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Market posts backed by [MemoryApi], on top of the in-memory market.
 *
 * - Feed / pull to refresh: [MemoryApi.listMemories] (+ [MemoryApi.listCategories], [MemoryApi.getDownloadLinks]).
 * - 出品: shown at once, then [MemoryApi.createMemory] and the photo upload in the background.
 * - 削除: [MemoryApi.deleteMemory] for posts that are on the server.
 * - Likes and comments stay in memory (the API has no endpoints for them).
 *
 * Only used while someone is signed in; guests see the sample market as before.
 * Nothing about the memories or tokens is logged.
 */
internal class ApiPostRepository(
    private val local: InMemoryPostRepository,
    private val photoCacheDir: File,
    private val communitySeller: Seller,
    private val enabled: () -> Boolean,
) : PostRepository by local {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Mutex()
    private var categories: ApiCategoryMap? = null

    /** Local post id -> server memoryId, for memories posted from this app. */
    private val uploaded = ConcurrentHashMap<String, String>()

    override fun addPost(post: MarketPost, record: UserMemory): Boolean {
        if (!local.addPost(post, record)) return false
        if (enabled()) scope.launch { upload(post, record) }
        return true
    }

    override fun addPost(post: MarketPost, record: UserMemory, thumbnail: MemoryPhoto?): Boolean =
        addPost(post.copy(thumbnail = thumbnail), record)

    override suspend fun deletePost(id: String): Boolean {
        val memoryId = uploaded[id] ?: ApiPostIds.memoryIdOf(id)
        if (memoryId != null && enabled()) {
            val post = local.getPost(id) ?: return false
            if (post.seller.id != local.currentSeller.id) return false
            try {
                MemoryApi.deleteMemory(memoryId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return false
            }
            uploaded.remove(id)
        }
        return local.deletePost(id)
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
            local.replaceRemotePosts(emptyList(), ::isServerPost)
            return
        }
        syncLock.withLock {
            try {
                val map = categoryMap()
                val mine = uploaded.values.toSet()
                val now = System.currentTimeMillis()
                val items = MemoryApi.listMemories()
                    .filterNot { it.memoryId in mine }
                    .map { memory ->
                        val photo = if (memory.hasPhoto) cachedPhoto(memory.memoryId) else null
                        ApiMemoryMapper.toPost(memory, map, local.currentSeller, communitySeller, photo, now)
                    }
                local.replaceRemotePosts(items, ::isServerPost)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Offline, signed out or server error: keep showing what we have.
            }
        }
    }

    private fun isServerPost(id: String) = ApiPostIds.memoryIdOf(id) != null

    private suspend fun categoryMap(): ApiCategoryMap =
        categories ?: ApiCategoryMap(MemoryApi.listCategories()).also { categories = it }

    private suspend fun cachedPhoto(memoryId: String): File? {
        val file = File(photoCacheDir, "$memoryId.jpg")
        if (file.isFile) return file
        return try {
            val url = MemoryApi.getDownloadLinks(memoryId).photoUrl ?: return null
            MemoryApi.download(url, file)
            file
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun upload(post: MarketPost, record: UserMemory) {
        try {
            val categoryId = categoryMap().idOf(record.category) ?: return
            val content = listOfNotNull(record.summary, record.background).joinToString("\n\n")
            val memoryId = MemoryApi.createMemory(
                title = record.title,
                content = content,
                categoryId = categoryId,
                emotionContext = record.feeling.orEmpty(),
                recordedYear = record.recordedYear,
                visibility = "public",
            )
            uploaded[post.id] = memoryId
            if (local.getPost(post.id) == null) {
                // Deleted while uploading.
                runCatching { MemoryApi.deleteMemory(memoryId) }
                uploaded.remove(post.id)
                return
            }
            val photo = (listOfNotNull(post.thumbnail) + post.memory.photos)
                .firstNotNullOfOrNull { it.localFile?.takeIf(File::isFile) }
            if (photo != null) {
                val (photoUrl, _) = MemoryApi.requestUploadUrls(memoryId)
                MemoryApi.uploadFile(photoUrl, photo, "image/jpeg")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The post stays in the app for this session even if the server could not take it.
        }
    }

    private companion object {
        const val MIN_REFRESH_MILLIS = 600L
    }
}
